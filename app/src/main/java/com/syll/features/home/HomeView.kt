package com.syll.features.home

import android.icu.text.ListFormatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.core.os.ConfigurationCompat
import com.syll.R
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalLearningPlanStore
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.CollectionMarkDot
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.HomeSyllieScene
import com.syll.designsystem.components.HomeSyllieView
import com.syll.designsystem.components.IconBadge
import com.syll.designsystem.components.IconBadgeTone
import com.syll.designsystem.components.Illustration
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.ProgressTrack
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.SkeletonBlock
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.SpotTile
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.motion.MotionTokens
import com.syll.designsystem.tokens.Borders
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.Topic
import com.syll.domain.VocabCollection
import com.syll.features.plan.CatalogState
import com.syll.features.plan.CollectionMarkColor
import com.syll.features.plan.displayName
import com.syll.features.premium.PaywallReason
import com.syll.features.premium.PaywallView
import com.syll.features.ranking.LifetimeLPPill
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where Home's actions lead. Practice, Random practice and Focus arrive with later steps; the shell wires them. */
class HomeActions(
    val onStartDaily: () -> Unit = {},
    val onStartReviewOnly: () -> Unit = {},
    /** Weak Words at once, like "Practice now" on My Words. */
    val onStartWeakWords: () -> Unit = {},
    val onOpenRandomPractice: () -> Unit = {},
    /** Opens the Focus editor (topics and collection). */
    val onChooseTopics: () -> Unit = {},
    /** True while a session is on screen: the review-load choice never shows then. */
    val isPracticeActive: () -> Boolean = { false },
    /** Pushes the learning journey (history) onto Home. */
    val onOpenJourney: () -> Unit = {},
    /** Pushes the Puzzle Challenge onto Home. */
    val onOpenPuzzle: () -> Unit = {},
)

/** iOS `HomeView`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeView(actions: HomeActions, modifier: Modifier = Modifier) {
    val learner = LocalLearnerStore.current
    val plan = LocalLearningPlanStore.current
    val journey = com.syll.app.LocalLearningJourneyStore.current
    val puzzle = com.syll.app.LocalDailyChallengeStore.current
    val yearReview = com.syll.app.LocalYearReviewStore.current
    var isShowingYearReview by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var isChoosingReviewLoad by remember { mutableStateOf(false) }
    val home = learner.home
    val due = home?.dueCount ?: 0
    val status = DailyLessonStatus.of(home, plan.current.wordsPerDay)

    // Never mid-session (Home isn't on screen then), at most once per launch.
    LaunchedEffect(home?.reviewLoad?.promptChoice) {
        if (learner.shouldOfferReviewChoice && !actions.isPracticeActive()) isChoosingReviewLoad = true
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            scope.launch {
                isRefreshing = true
                kotlinx.coroutines.coroutineScope {
                    launch { learner.refresh() }
                    launch { journey.refreshSummary(force = true) }
                    launch { puzzle.refresh() }
                }
                isRefreshing = false
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = Spacing.screenGutter)
                .padding(bottom = Spacing.l),
        ) {
            Header()
            DailyLessonCard(status, due, actions, Modifier.padding(top = LessonMascot.BOTTOM_MARGIN))
            // In season only (1/12–31/1), and only when the year has a set; a failed load shows nothing.
            yearReview.seasonEntry?.let { entry ->
                com.syll.features.yearreview.YearReviewHomeCard(entry, yearReview.seasonReview, { isShowingYearReview = true }, Modifier.padding(top = Spacing.m))
            }
            // Learn first, play after. Hidden until the first session is saved, and whenever loading failed.
            if (puzzle.snapshot != null && puzzle.status != com.syll.features.dailychallenge.DailyChallengeStore.Status.Hidden) {
                com.syll.features.dailychallenge.PuzzleEntryCard(actions.onOpenPuzzle, Modifier.padding(top = Spacing.m))
            }
            CatalogState.collection(plan.current.collectionId)?.let { collection ->
                // A level collection reads by level, once the backend has described its levels.
                if (collection.isByLevel && collection.levels.isNotEmpty()) {
                    LevelLearningSection(
                        collection = collection,
                        level = learner.profile?.proficiencyLevel,
                        priorityTopics = plan.current.priorityTopics,
                        onChange = actions.onChooseTopics,
                        modifier = Modifier.padding(top = Spacing.xl),
                    )
                } else {
                    LearningSection(collection, actions.onChooseTopics, Modifier.padding(top = Spacing.xl))
                }
            }
            // History comes after what to learn today; a failure here never blocks the lesson above.
            com.syll.features.journey.LearningJourneyCard(actions.onOpenJourney, Modifier.padding(top = Spacing.xl))
        }
    }

    if (isShowingYearReview) {
        com.syll.features.yearreview.YearReviewDialog(onDismiss = { isShowingYearReview = false }) {
            com.syll.features.yearreview.YearReviewLiveView(yearReview.season) { isShowingYearReview = false }
        }
    }

    val load = home?.reviewLoad
    if (isChoosingReviewLoad && load != null) {
        ReviewLoadChoiceSheet(
            load = load,
            goal = learner.profile?.settings?.dailyNewWordGoal ?: plan.current.wordsPerDay,
            onDismiss = {
                isChoosingReviewLoad = false
                scope.launch { learner.acknowledgeReviewChoice() }
            },
            onExtraReview = actions.onStartReviewOnly,
            onLower = { value, mode -> learner.setNewWordOverride(value, mode) },
        )
    }
}

/**
 * One row, no wordmark and no greeting (docs/ui-mockup.html, 1.1): Syllie on the left, the learner's lifetime LP
 * on the right, centred on his body. LP is the only number at the top.
 */
@Composable
private fun Header() {
    val learner = LocalLearnerStore.current
    // The artboard keeps room above Syllie for his props; that room may run under the status bar.
    Row(Modifier.fillMaxWidth().overflowTop(LessonMascot.TOP_MARGIN - Spacing.xs), verticalAlignment = Alignment.Top) {
        LessonMascot()
        Spacer(Modifier.weight(1f))
        learner.profile?.tierSummary?.lifetimeLP?.let { lp ->
            LifetimeLPPill(lp, Modifier.padding(top = LessonMascot.BODY_CENTER_Y - (Spacing.l + Spacing.xs) / 2))
        }
    }
}

/** Lays the content out as if it were [amount] shorter at the top, drawing that part above its slot. */
private fun Modifier.overflowTop(amount: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val overflow = amount.roundToPx().coerceAtMost(placeable.height)
    layout(placeable.width, placeable.height - overflow) {
        placeable.place(0, -overflow)
    }
}

/**
 * iOS `LessonMascot`: Syllie at the top of Home on a loop: a short idle, one random play scene, a nap for
 * [SLEEP_BEAT], waking up, and round again. A tap wakes him early. With reduced motion he skips the play, dozes off
 * and stays asleep until tapped.
 */
private object LessonMascot {
    const val IDLE_BEAT = 2_000L
    const val SLEEP_BEAT = 6_000L
    /** The 520×560 artboard at a size where his body is about 104 dp wide. */
    val width = 128.dp
    val height = 138.dp
    /** Empty room above his body (for the letter and the plane) and below it. */
    val TOP_MARGIN = 52.dp
    /** Where his body's centre sits in the artboard (iOS `LessonMascot.bodyCenterY`). */
    val BODY_CENTER_Y = 87.dp
    val BOTTOM_MARGIN = 13.dp
}

@Composable
private fun LessonMascot() {
    val motion = LocalMotion.current
    var scene by remember { mutableStateOf(HomeSyllieScene.IDLE) }
    LaunchedEffect(scene) {
        when (scene) {
            HomeSyllieScene.IDLE -> {
                delay(LessonMascot.IDLE_BEAT)
                scene = if (motion.reduceMotion) HomeSyllieScene.SLEEPY else HomeSyllieScene.plays.random()
            }
            HomeSyllieScene.PLAY_LETTERS, HomeSyllieScene.PLANE_CHASE -> {
                delay(scene.durationMillis ?: 0)
                scene = HomeSyllieScene.SLEEPY
            }
            HomeSyllieScene.SLEEPY -> {
                if (motion.reduceMotion) return@LaunchedEffect
                delay(LessonMascot.SLEEP_BEAT)
                scene = HomeSyllieScene.WAKE_UP
            }
            HomeSyllieScene.WAKE_UP -> {
                delay(scene.durationMillis ?: 0)
                scene = HomeSyllieScene.IDLE
            }
        }
    }
    HomeSyllieView(scene, Modifier.size(LessonMascot.width, LessonMascot.height), onWake = { scene = HomeSyllieScene.IDLE })
}

// Daily lesson

/** What the next session holds, naming only the parts it has ("8 new", not "0 to review · 8 new"). For TalkBack. */
@Composable
private fun sessionCounts(status: DailyLessonStatus): String = listOfNotNull(
    if (status.sessionReviews > 0) stringResource(R.string.x_to_review, status.sessionReviews) else null,
    if (status.sessionNewWords > 0) stringResource(R.string.x_new, status.sessionNewWords) else null,
    if (status.sessionExpansions > 0) stringResource(R.string.x_new_meanings_2, status.sessionExpansions) else null,
).joinToString(" · ")

/**
 * One column per part of the session, in session order, each with its Spot (docs/ui-mockup.html, 1.1). The picture names
 * the kind of part, never the amount; a part with nothing in it has no column.
 */
@Composable
private fun SessionParts(status: DailyLessonStatus, modifier: Modifier = Modifier) {
    val parts = listOf(
        Triple(Illustration.REVIEW_CARDS, status.sessionReviews, R.string.to_review),
        Triple(Illustration.NEW_WORD_BOX, status.sessionNewWords, R.string.new_words_2),
        Triple(Illustration.NEW_MEANING, status.sessionExpansions, R.string.new_meanings_2),
    ).filter { it.second > 0 }
    if (parts.isEmpty()) return
    val label = sessionCounts(status)
    val numbers = NumberFormat.getIntegerInstance(appLocale())
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        parts.forEach { (art, count, caption) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                SpotTile(art)
                Text(
                    numbers.format(count),
                    style = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum"),
                    color = SyllColors.ink,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
                Text(
                    stringResource(caption),
                    style = Typography.micro,
                    color = SyllColors.mutedInk,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = Spacing.xxs),
                )
            }
        }
        // Three columns always share the width, so one or two parts keep their place from the start edge.
        repeat(SESSION_PART_COLUMNS - parts.size) { Spacer(Modifier.weight(1f)) }
    }
}

/** [SessionParts] before the server answers: no picture and no number, so nothing is shown that may turn out wrong. */
@Composable
private fun SessionPartsSkeleton(modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().skeletonSweep().skeletonAccessibility(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        repeat(SESSION_PART_COLUMNS) {
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                SkeletonBlock(72.dp, width = 72.dp, radius = Radii.card)
                SkeletonLine(Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold), 32.dp, Modifier.padding(top = Spacing.xs))
                SkeletonLine(Typography.micro, 64.dp, Modifier.padding(top = Spacing.xxs))
            }
        }
    }
}

private const val SESSION_PART_COLUMNS = 3

/** The footer offers reviews beyond this session's allocation. Out of new words, the card's own button already reviews. */
private fun showsExtraReview(status: DailyLessonStatus): Boolean =
    status.scope != DailyLessonStatus.Scope.ExhaustedNoCustom && status.freeWordsUsedUp == null &&
        status.backlog > status.sessionReviews

/** The screen's one main action: this session's counts and the Blue practice button. */
@Composable
private fun DailyLessonCard(status: DailyLessonStatus, due: Int, actions: HomeActions, modifier: Modifier = Modifier) {
    var paywallReason by remember { mutableStateOf<PaywallReason?>(null) }
    paywallReason?.let { PaywallView(it, onDismiss = { paywallReason = null }) }
    val plan = LocalLearningPlanStore.current
    val learner = LocalLearnerStore.current
    val isLoading = learner.isLoadingHome
    // Today is already a study day (ios_app docs/ui-mockup.html 1.1c): the card offers the next session as an extra.
    // Unknown while the journey hasn't loaded, and then the card stays as before.
    val hasStudiedToday = com.syll.app.LocalLearningJourneyStore.current.summary?.hasStudied(java.time.Instant.now()) == true
    // Words the learner keeps missing, offered in the footer once today is a study day: the day's first action is the lesson.
    val weakWords = learner.wordStats?.needPracticeWords?.takeIf { hasStudiedToday && !isLoading && it > 0 }
    val heroStyle = Typography.screenTitle.copy(fontWeight = FontWeight.ExtraBold)
    Column(modifier.cardSurface()) {
        Column(Modifier.fillMaxWidth().padding(Spacing.m)) {
            Row(Modifier.defaultMinSize(minHeight = Spacing.l), verticalAlignment = Alignment.CenterVertically) {
                // The title gives way to the minutes, not the other way round.
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    // Out of new words, the card says so itself and keeps its name.
                    val title = if (hasStudiedToday && !isLoading && status.scope != DailyLessonStatus.Scope.ExhaustedNoCustom) R.string.up_next else R.string.today_s_lesson
                    Eyebrow(stringResource(title), Modifier.weight(1f, fill = false).semantics { heading() })
                    if (status.scope != DailyLessonStatus.Scope.ExhaustedNoCustom && status.freeWordsUsedUp == null) {
                        LessonInfoButton(status, actions.onChooseTopics)
                    }
                }
                val minutes = status.estimatedMinutes
                if (isLoading) {
                    Box(Modifier.padding(start = Spacing.xs).width(80.dp).skeletonSweep().clearAndSetSemantics {}) { SkeletonLine(Typography.micro) }
                } else if (status.scope != DailyLessonStatus.Scope.ExhaustedNoCustom && minutes != null) {
                    Text(
                        stringResource(R.string.about_x_min, minutes),
                        style = Typography.micro.copy(fontFeatureSettings = "tnum"),
                        color = SyllColors.mutedInk,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }

            if (!isLoading) {
                completionNotice()?.let {
                    Text(
                        it,
                        style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.success,
                        modifier = Modifier.padding(top = Spacing.xs),
                    )
                }
            }

            val freeMax = status.freeWordsUsedUp
            when {
                isLoading -> SessionPartsSkeleton(Modifier.padding(top = Spacing.m))
                status.scope == DailyLessonStatus.Scope.ExhaustedNoCustom -> Row(
                    Modifier.padding(top = Spacing.s),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    SpotTile(Illustration.JAR)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(
                            if (plan.current.hasAllTopics) {
                                stringResource(R.string.you_ve_learned_all_of_x, plan.current.collection?.displayName().orEmpty())
                            } else {
                                stringResource(R.string.you_ve_learned_all_your_selected_topics)
                            },
                            style = heroStyle,
                            color = SyllColors.ink,
                        )
                        Text(
                            stringResource(R.string.your_learned_words_will_still_be_reviewed_choose),
                            style = Typography.secondary,
                            color = SyllColors.bodyInk,
                        )
                    }
                }
                freeMax != null -> Row(Modifier.padding(top = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    IconBadge(Icons.Outlined.WorkspacePremium, IconBadgeTone.PREMIUM)
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                        Text(stringResource(R.string.you_ve_learned_your_x_free_words, freeMax), style = heroStyle, color = SyllColors.ink)
                        // The free limit holds back new words only: reviews and new meanings of known words go on.
                        Text(
                            stringResource(R.string.you_still_review_and_learn_new_meanings_of_words, "Premium"),
                            style = Typography.secondary,
                            color = SyllColors.bodyInk,
                        )
                    }
                }
                else -> SessionParts(status, Modifier.padding(top = Spacing.m))
            }

            Column(Modifier.padding(top = Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                when {
                    isLoading -> PrimaryButton(stringResource(R.string.start), onClick = {}, enabled = false, kind = ActionButtonKind.PRACTICE)
                    status.scope == DailyLessonStatus.Scope.ExhaustedNoCustom || freeMax != null -> {
                        // Free words used up: Daily, not review-only, since it still brings new meanings of known words.
                        if (freeMax != null && status.scope != DailyLessonStatus.Scope.ExhaustedNoCustom &&
                            (due > 0 || status.estimatedMinutes != null)
                        ) {
                            PrimaryButton(
                                stringResource(if (hasStudiedToday) R.string.keep_learning_2 else R.string.start),
                                onClick = actions.onStartDaily,
                                kind = ActionButtonKind.PRACTICE,
                                shimmers = true,
                            )
                        } else if (due > 0) {
                            PrimaryButton(
                                stringResource(R.string.review_x_words, status.sessionReviews),
                                onClick = actions.onStartReviewOnly,
                                kind = ActionButtonKind.PRACTICE,
                                shimmers = true,
                            )
                        } else {
                            PrimaryButton(
                                stringResource(R.string.practise),
                                onClick = actions.onOpenRandomPractice,
                                kind = ActionButtonKind.PRACTICE,
                                shimmers = true,
                            )
                        }
                        if (status.scope == DailyLessonStatus.Scope.ExhaustedNoCustom || freeMax == null) {
                            // Every topic is already chosen: only another collection brings new words.
                            SecondaryButton(
                                stringResource(if (plan.current.hasAllTopics) R.string.choose_another_collection else R.string.choose_more_topics),
                                onClick = actions.onChooseTopics,
                            )
                        } else {
                            PrimaryButton(
                                stringResource(R.string.get_premium),
                                onClick = { paywallReason = PaywallReason.Words(freeMax) },
                                icon = Icons.Filled.WorkspacePremium,
                                kind = ActionButtonKind.PREMIUM,
                            )
                        }
                    }
                    else -> PrimaryButton(
                        stringResource(if (hasStudiedToday) R.string.keep_learning_2 else if (due > 0) R.string.start else R.string.start_flow),
                        onClick = actions.onStartDaily,
                        kind = ActionButtonKind.PRACTICE,
                        shimmers = true,
                    )
                }
            }
        }

        // At most one footer row: weak words once today is studied, otherwise the extra reviews.
        if (weakWords != null) {
            CardDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = actions.onStartWeakWords)
                    .padding(Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(Icons.Filled.GpsFixed, IconBadgeTone.ERROR)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(
                        pluralStringResource(R.plurals.x_words_need_practice, weakWords, weakWords),
                        style = Typography.secondary.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.ink,
                    )
                    Text(
                        stringResource(R.string.practise_just_the_words_you_often_miss),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SyllColors.ink400)
            }
        } else if (showsExtraReview(status)) {
            CardDivider()
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = actions.onStartReviewOnly)
                    .padding(Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(Icons.Outlined.Refresh, IconBadgeTone.SUCCESS)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    Text(
                        stringResource(R.string.x_more_words_waiting, maxOf(0, status.backlog - status.sessionReviews)),
                        style = Typography.secondary.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.ink,
                    )
                    Text(
                        stringResource(R.string.review_x_words_separately_without_new_words, status.sessionReviews),
                        style = Typography.micro,
                        color = SyllColors.mutedInk,
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = SyllColors.ink400)
            }
        }
    }
}

// Lesson info

@Composable
private fun appLocale(): Locale = ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()

/** "Finished Travel. New words now come from other topics." until the next Daily is planned (the server clears it). */
@Composable
private fun completionNotice(): String? {
    val scope = LocalLearnerStore.current.home?.scope ?: return null
    val names = scope.justCompletedTopicIds.orEmpty().mapNotNull { topicName(it) }
    if (names.isEmpty()) return null
    val list = ListFormatter.getInstance(appLocale()).format(names)
    val next = scope.sequence?.currentTopicId?.let { topicName(it) }
    return if (next != null) {
        stringResource(R.string.finished_x_now_on_to_x, list, next)
    } else {
        stringResource(R.string.finished_x_new_words_now_come_from_other_topics, list)
    }
}

@Composable
private fun topicName(id: String): String? {
    val collection = CatalogState.collections.firstOrNull { c -> c.topics.any { it.id == id } } ?: return null
    return collection.topics.first { it.id == id }.displayName(collection)
}

@Composable
private fun topicNames(): String {
    val plan = LocalLearningPlanStore.current
    // A level collection is learned whole: naming its dozen topics would say nothing.
    plan.current.collection?.takeIf { it.isByLevel }?.let { return it.displayName() }
    val names = CatalogState.collections.flatMap { c -> c.topics.map { c to it } }
        .filter { (_, topic) -> topic.id in plan.current.topicIds }
        .map { (c, topic) -> topic.displayName(c) }
    return ListFormatter.getInstance(appLocale()).format(names)
}

/** The card shows only this session's counts; why it looks this way (scope, lowered goal, backlog) sits behind ⓘ. */
@Composable
private fun LessonInfoButton(status: DailyLessonStatus, onChooseTopics: () -> Unit) {
    val plan = LocalLearningPlanStore.current
    val lines = noteLines(status)
    if (lines.isEmpty()) return
    var isShowing by remember { mutableStateOf(false) }
    val label = stringResource(R.string.about_today_s_session)
    Box {
        Box(
            Modifier
                .size(Spacing.minTouchTarget, Spacing.l)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { isShowing = true }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = SyllColors.mutedInk, modifier = Modifier.size(18.dp))
        }
        if (isShowing) {
            Popup(
                alignment = Alignment.TopStart,
                offset = IntOffset(0, 90),
                onDismissRequest = { isShowing = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier
                        .widthIn(max = 280.dp)
                        .background(SyllColors.surface, RoundedCornerShape(Radii.tile))
                        .border(Borders.hairline, SyllColors.stroke, RoundedCornerShape(Radii.tile))
                        .padding(Spacing.m),
                    verticalArrangement = Arrangement.spacedBy(Spacing.s),
                ) {
                    lines.forEach { Text(it, style = Typography.secondary, color = SyllColors.ink) }
                    if (status.scope is DailyLessonStatus.Scope.Low && !plan.current.hasAllTopics) {
                        Text(
                            stringResource(R.string.add_topics),
                            style = Typography.micro.copy(fontWeight = FontWeight.ExtraBold),
                            color = SyllColors.selectedInk,
                            modifier = Modifier
                                .defaultMinSize(minHeight = Spacing.minTouchTarget)
                                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                                    isShowing = false
                                    onChooseTopics()
                                }
                                .padding(vertical = Spacing.s),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun noteLines(status: DailyLessonStatus): List<String> {
    val plan = LocalLearningPlanStore.current
    val names = topicNames()
    val lines = mutableListOf<String>()
    when (val scope = status.scope) {
        DailyLessonStatus.Scope.ExhaustedNoCustom -> lines += stringResource(
            if (plan.current.hasAllTopics) R.string.you_ve_learned_every_new_word_in_x_you_can_still else R.string.you_ve_learned_every_new_word_in_x_you_can_still_2,
            names,
        )
        is DailyLessonStatus.Scope.ExhaustedWithCustom -> lines += stringResource(R.string.no_new_words_left_in_your_topics_x_words_you_add, scope.custom)
        is DailyLessonStatus.Scope.Low -> lines += stringResource(R.string.x_new_words_left_about_x_sessions, scope.remaining, scope.sessions)
        DailyLessonStatus.Scope.Ok -> Unit
    }
    when (val reason = status.reason) {
        is DailyLessonStatus.Reason.UserOverride -> lines += if (reason.until != null) {
            val day = DateTimeFormatter.ofPattern("EEEE", appLocale()).format(reason.until.atZone(ZoneId.systemDefault()))
            stringResource(R.string.x_new_words_today_lowered_until_x, status.newWords, day)
        } else {
            stringResource(R.string.x_new_words_today_lowered_until_fewer_words_are, status.newWords)
        }
        DailyLessonStatus.Reason.AutoBalanced -> lines += stringResource(R.string.x_new_words_today_balanced_with_your_reviews, status.newWords)
        DailyLessonStatus.Reason.ScopeLimited -> if (status.scope == DailyLessonStatus.Scope.Ok) {
            lines += stringResource(R.string.only_x_new_words_left_today_in_x, status.newWords, names)
        }
        is DailyLessonStatus.Reason.FreeLimit -> lines += stringResource(R.string.x_of_your_x_free_new_words_left, reason.remaining, reason.max)
        null -> Unit
    }
    if (status.backlog > status.sessionReviews) lines += stringResource(R.string.x_words_waiting_for_review, status.backlog)
    return lines
}

// Learning now

private const val COLLAPSED_TOPIC_LIMIT = 3

/**
 * The collection being learned and its chosen topics (the first five until expanded); bars use the collection's
 * mark colour, a finished collection's or topic's bar is green.
 */
@Composable
private fun LearningSection(collection: VocabCollection, onChooseTopics: () -> Unit, modifier: Modifier = Modifier) {
    val plan = LocalLearningPlanStore.current
    val learner = LocalLearnerStore.current
    var showsAllTopics by rememberSaveable { mutableStateOf(false) }
    val mark = CollectionMarkColor.color(collection)
    val preferences = plan.current
    // Learning one by one: the topics in their learning order, the current one and the next named under the name.
    val topics = if (preferences.sequentialTopics) {
        preferences.orderedTopicIds.mapNotNull { id -> collection.topics.firstOrNull { it.id == id } }
    } else {
        collection.topics.filter { it.id in preferences.topicIds }
    }
    // The server knows which topics still have words, so its sequence wins over this device's order.
    val sequence = learner.home?.scope?.sequence
    val open = run {
        val current = sequence?.currentTopicId?.let { id -> collection.topics.firstOrNull { it.id == id } }
        val next = sequence?.nextTopicId?.let { id -> collection.topics.firstOrNull { it.id == id } }
        if (current != null) listOfNotNull(current, next) else topics.filter { !it.isFinished }
    }

    Column(modifier) {
        Row(Modifier.padding(bottom = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.learning),
                style = Typography.sectionTitle.copy(letterSpacing = (Typography.tightTracking / 2).sp),
                color = SyllColors.ink,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextLink(stringResource(R.string.change), onClick = onChooseTopics)
        }

        Column(Modifier.cardSurface()) {
            Column(Modifier.padding(Spacing.m).semantics(mergeDescendants = true) {}) {
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    CollectionMarkDot(mark)
                    Text(
                        collection.displayName(),
                        style = Typography.wordClass.copy(fontWeight = FontWeight.Bold),
                        color = SyllColors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val current = open.firstOrNull()
                if (preferences.sequentialTopics && current != null) {
                    Text(
                        open.getOrNull(1)?.let { stringResource(R.string.learning_x_next_x, current.displayName(collection), it.displayName(collection)) }
                            ?: stringResource(R.string.learning_x, current.displayName(collection)),
                        style = Typography.secondary,
                        color = SyllColors.mutedInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xxs),
                    )
                }
                val total = collection.total
                if (total != null && total > 0) {
                    val learned = collection.learned ?: 0
                    ProgressTrack(
                        learned.toFloat() / total,
                        Modifier.padding(top = Spacing.s),
                        height = 10.dp,
                        color = if (learned >= total) SyllColors.success else mark,
                    )
                    Row(
                        Modifier.padding(top = Spacing.xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Under the bar: "128 / 600 words", or once finished the pill and the total.
                        if (learned >= total) {
                            CompletePill()
                            Text(stringResource(R.string.x_words, total), style = Typography.secondary, color = SyllColors.mutedInk)
                        } else {
                            Text(stringResource(R.string.x_x_words, learned, total), style = Typography.secondary, color = SyllColors.mutedInk)
                        }
                    }
                }
            }

            topics.take(COLLAPSED_TOPIC_LIMIT).forEach { topic ->
                CardDivider()
                TopicRow(topic, collection, mark)
            }
            // The rest opens and closes in place with the `transition` curve (iOS `motion.perform(transition)`).
            val motion = LocalMotion.current
            AnimatedVisibility(
                showsAllTopics,
                enter = expandVertically(motion.animation(MotionTokens.transition), expandFrom = Alignment.Top) +
                    fadeIn(motion.animation(MotionTokens.transition)),
                exit = shrinkVertically(motion.animation(MotionTokens.transition), shrinkTowards = Alignment.Top) +
                    fadeOut(motion.animation(MotionTokens.transition)),
            ) {
                Column {
                    topics.drop(COLLAPSED_TOPIC_LIMIT).forEach { topic ->
                        CardDivider()
                        TopicRow(topic, collection, mark)
                    }
                }
            }
            if (topics.size > COLLAPSED_TOPIC_LIMIT) {
                CardDivider()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = Spacing.minTouchTarget)
                        .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) {
                            showsAllTopics = !showsAllTopics
                        },
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        if (showsAllTopics) stringResource(R.string.show_less) else stringResource(R.string.show_all_x, topics.size),
                        style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.link,
                    )
                    Icon(
                        if (showsAllTopics) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = SyllColors.link,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/** iOS `StatusPill("Complete", tone: .success, systemImage: "checkmark")`. */
@Composable
private fun CompletePill() {
    Row(
        Modifier
            .background(SyllColors.green50, CircleShape)
            .height(24.dp)
            .padding(horizontal = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = SyllColors.green800, modifier = Modifier.size(12.dp))
        Text(stringResource(R.string.complete), style = Typography.caption.copy(fontWeight = FontWeight.Bold), color = SyllColors.green800)
    }
}

@Composable
private fun TopicRow(topic: Topic, collection: VocabCollection, mark: Color) {
    val total = topic.total
    val learned = topic.learned ?: 0
    val progressLabel = total?.let { stringResource(R.string.x_of_x_words_learned, learned, it) }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.m, vertical = Spacing.m)
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(SymbolIcons.icon(topic.icon), IconBadgeTone.NEUTRAL, size = Spacing.iconButton)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(
                topic.displayName(collection),
                style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                color = SyllColors.ink,
            )
            if (total != null && total > 0) {
                ProgressTrack(learned.toFloat() / total, height = 6.dp, color = if (topic.isFinished) SyllColors.success else mark)
            }
        }
        if (total != null) {
            Text(
                "$learned/$total",
                style = Typography.micro,
                color = SyllColors.mutedInk,
                modifier = Modifier
                    .widthIn(min = Spacing.xl + Spacing.m)
                    .semantics { contentDescription = progressLabel.orEmpty() },
            )
        }
    }
}
