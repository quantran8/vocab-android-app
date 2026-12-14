package com.syll.features.profile

import com.syll.features.premium.PaywallReason
import com.syll.features.premium.PaywallView
import com.syll.features.premium.PremiumPlanSheet
import com.syll.features.premium.ProfilePremiumCard
import com.syll.features.premium.ProfileUpgradeCard
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import androidx.compose.runtime.LaunchedEffect
import com.syll.app.LocalRankingStore
import com.syll.domain.ranking.NextTier
import com.syll.domain.ranking.TierDetail
import com.syll.domain.ranking.TierSummary
import com.syll.features.ranking.AvatarView
import com.syll.features.ranking.EditPublicProfileSheet
import com.syll.features.ranking.ProfileTierCard
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalLearningPlanStore
import com.syll.app.UserMessage
import com.syll.app.text
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.CardRow
import com.syll.designsystem.components.CollectionMarkDot
import com.syll.designsystem.components.InfoPopoverButton
import com.syll.designsystem.components.ScreenTitle
import com.syll.designsystem.components.SectionTitle
import com.syll.designsystem.components.SymbolIcons
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.chipSurface
import com.syll.designsystem.components.pressScaleClickable
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.tokens.Radii
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import com.syll.domain.VocabCollection
import com.syll.features.plan.CatalogState
import com.syll.features.plan.CollectionMarkColor
import com.syll.features.plan.SyllSwitch
import com.syll.features.plan.displayName
import com.syll.features.plan.learningDaysSummary
import com.syll.features.plan.reminderTimeText
import com.syll.features.plan.sessionSizeText
import com.syll.network.NewWordOverride
import com.syll.network.NewWordOverrideMode
import com.syll.network.asApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

/** Topics shown before collapsing the rest into "+N more". */
private const val VISIBLE_TOPIC_LIMIT = 3

/**
 * iOS `ProfileView`: identity, then the plan in four sections (level, focus, routine, review). The plan editors
 * open as sheets from the shell. The plan card (upgrade or Premium) sits under the account block.
 */
@Composable
fun ProfileView(
    onEditLevel: () -> Unit,
    onEditFocus: () -> Unit,
    onEditRoutine: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenYearAlbum: () -> Unit = {},
) {
    val plan = LocalLearningPlanStore.current
    val learner = LocalLearnerStore.current
    val ranking = LocalRankingStore.current
    val puzzle = com.syll.app.LocalDailyChallengeStore.current
    var isShowingPuzzleCollection by remember { mutableStateOf(false) }
    val yearReview = com.syll.app.LocalYearReviewStore.current
    var albumYear by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    var saveError by remember { mutableStateOf<UserMessage?>(null) }
    var isEditingPublicProfile by remember { mutableStateOf(false) }
    var paywallReason by remember { mutableStateOf<PaywallReason?>(null) }
    var isShowingPlan by remember { mutableStateOf(false) }
    val preferences = plan.current
    val profileSummary = learner.profile?.tierSummary

    // `GET /me` reloads after every session; the next Tier comes from `GET /me/tier`, so it reloads with it.
    LaunchedEffect(profileSummary) {
        if (profileSummary != null) ranking.refreshTier()
    }
    LaunchedEffect(Unit) { puzzle.refresh() }

    fun save(change: suspend () -> Unit) {
        scope.launch {
            try {
                change()
                saveError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                saveError = UserMessage.Api(e.asApiError)
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.screenGutter)
            .padding(top = Spacing.l, bottom = Spacing.l),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenTitle(stringResource(R.string.profile), Modifier.weight(1f))
            // A plain action icon, as in an Android app bar (iOS draws a round bar button).
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings), tint = SyllColors.ink700)
            }
        }

        Identity(
            learner.profile?.username,
            learner.profile?.avatarKey,
            onEdit = { isEditingPublicProfile = true },
            modifier = Modifier.padding(top = Spacing.l),
        )

        // Right under the account block (6.6 / 6.6a): Premium learners get their plan's status card, everyone else
        // the upgrade card while the server sells Premium. Premium isn't in Settings.
        if (learner.isPremium) {
            ProfilePremiumCard(learner.profile?.plan, onClick = { isShowingPlan = true }, Modifier.padding(top = Spacing.m))
        } else if (learner.offersPremium) {
            ProfileUpgradeCard(learner.freeLimits, onUpgrade = { paywallReason = PaywallReason.General }, Modifier.padding(top = Spacing.m))
        }

        tierCard(profileSummary, ranking.tier)?.let { (summary, next) ->
            ProfileTierCard(summary, next, Modifier.padding(top = Spacing.m))
        }

        // What the learner has won sits by the Tier; shown once a piece is placed, only to look at.
        puzzle.board?.takeIf { it.hasPlacedAny }?.let { board ->
            com.syll.features.dailychallenge.PuzzleShelf(board, onSeeAll = { isShowingPuzzleCollection = true }, Modifier.padding(top = Spacing.xl))
        }

        // Every year's stamp set, kept after the season (11.A1); only once a year has one.
        if (yearReview.years.isNotEmpty()) {
            com.syll.features.yearreview.YearAlbumShelf(onOpenYearAlbum, { albumYear = it }, Modifier.padding(top = Spacing.xl))
        }

        // Only a collection divided by level has a level; topic collections don't use one.
        if (preferences.isByLevel) {
            LevelSection(learner.profile?.proficiencyLevel?.name, onEditLevel, Modifier.padding(top = Spacing.xl))
        }
        FocusSection(preferences, onEditFocus, Modifier.padding(top = Spacing.xl))
        RoutineSection(
            preferences,
            onEditRoutine,
            autoBalance = learner.home?.reviewLoad?.autoBalance ?: learner.profile?.settings?.autoBalanceNewWords ?: false,
            override = learner.home?.reviewLoad?.override,
            onDailySpeaking = { save { learner.setDailySpeaking(it) } },
            onExpandKnownWords = { save { learner.setExpandKnownWords(it) } },
            onAutoBalance = { save { learner.setAutoBalance(it) } },
            onCancelOverride = { save { learner.clearNewWordOverride() } },
            modifier = Modifier.padding(top = Spacing.xl),
        )
        ReviewSection(
            preferences,
            isPaused = learner::isReviewPaused,
            onToggle = { collection, reviewed -> save { learner.setReviewPaused(!reviewed, collection.id) } },
            modifier = Modifier.padding(top = Spacing.xl),
        )
        saveError?.let {
            Text(it.text(), style = Typography.micro, color = SyllColors.errorInk, modifier = Modifier.padding(top = Spacing.s))
        }
    }
    if (isEditingPublicProfile) EditPublicProfileSheet(onDismiss = { isEditingPublicProfile = false })
    paywallReason?.let { PaywallView(it, onDismiss = { paywallReason = null }) }
    if (isShowingPlan) PremiumPlanSheet(onDismiss = { isShowingPlan = false })
    albumYear?.let { year -> com.syll.features.yearreview.YearAlbumYearView(year) { albumYear = null } }
    if (isShowingPuzzleCollection) {
        com.syll.features.dailychallenge.DailyChallengeFullScreen(
            startsAt = com.syll.features.dailychallenge.DailyChallengeStore.Screen.COLLECTION,
            onClose = { isShowingPuzzleCollection = false },
        )
    }
}

/**
 * LP and the next Tier from one answer. LP never goes down, so whichever answer has more is the newer one. Until
 * `refreshTier` catches up, the older answer's next Tier is kept only if it is still ahead.
 */
private fun tierCard(profileSummary: TierSummary?, detail: TierDetail?): Pair<TierSummary, NextTier?>? {
    if (detail != null && detail.lifetimeLP >= (profileSummary?.lifetimeLP ?: 0)) return detail.summary to detail.nextTier
    profileSummary ?: return null
    val next = detail?.nextTier?.takeIf { it.level > profileSummary.level }
    return profileSummary to next
}

/** 64 dp avatar with the public name, and "Edit name and avatar"; "Learner" before the account has a name. */
@Composable
private fun Identity(username: String?, avatarKey: String?, onEdit: () -> Unit, modifier: Modifier) {
    val name = username ?: stringResource(R.string.learner)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(Spacing.m), verticalAlignment = Alignment.CenterVertically) {
        AvatarView(
            avatarKey.orEmpty(),
            name = name,
            size = Spacing.xl * 2,
            cornerRadius = Radii.card,
            // Same action as "Edit name and avatar", which is what TalkBack reads.
            modifier = if (username != null) Modifier.pressScaleClickable(onClick = onEdit) else Modifier,
        )
        Text(
            name,
            style = Typography.sectionTitle.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = Typography.tightTracking.sp),
            color = SyllColors.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (username != null) TextLink(stringResource(R.string.edit_name_and_avatar), onClick = onEdit)
    }
}

/** "Edit" beside a section title; the spoken label names what it edits. */
@Composable
private fun EditLink(accessibilityName: String, onClick: () -> Unit) {
    TextLink(stringResource(R.string.edit), onClick = onClick, modifier = Modifier.semantics { contentDescription = accessibilityName })
}

@Composable
private fun DataRow(label: String, value: String) {
    CardRow(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = Typography.body, color = SyllColors.ink, modifier = Modifier.weight(1f))
        Text(value, style = Typography.body.copy(fontWeight = FontWeight.Bold), color = SyllColors.ink, textAlign = TextAlign.End)
    }
}

@Composable
private fun LevelSection(level: String?, onEdit: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.your_level)) { EditLink(stringResource(R.string.edit_level), onEdit) }
        Column(Modifier.fillMaxWidth().cardSurface()) {
            DataRow(stringResource(R.string.vocabulary_level), level ?: stringResource(R.string.not_set))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FocusSection(preferences: LearningPreferences, onEdit: () -> Unit, modifier: Modifier) {
    val collection = CatalogState.collection(preferences.collectionId)
    CatalogState.collections // re-read when the catalog updates
    val topics = TopicCatalog.topics(preferences.topicIds)
    val hidden = maxOf(0, topics.size - VISIBLE_TOPIC_LIMIT)
    Column(modifier) {
        SectionTitle(stringResource(R.string.your_focus)) { EditLink(stringResource(R.string.edit_focus), onEdit) }
        collection?.let {
            Row(Modifier.padding(bottom = Spacing.s), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                CollectionMarkDot(CollectionMarkColor.color(it), size = Spacing.xs)
                Text(it.displayName(), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.bodyInk)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            topics.take(VISIBLE_TOPIC_LIMIT).forEach { topic ->
                Row(
                    Modifier.chipSurface(isSelected = false),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SymbolIcons.icon(topic.icon)?.let { Icon(it, null, tint = SyllColors.ink, modifier = Modifier.size(14.dp)) }
                    Text(
                        collection?.let { topic.displayName(it) } ?: topic.name,
                        style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.ink,
                        maxLines = 1,
                    )
                }
            }
            if (hidden > 0) {
                val hint = stringResource(R.string.shows_all_topics)
                Box(
                    Modifier
                        .defaultMinSize(minHeight = Spacing.buttonSmallHeight)
                        .pressScaleClickable(onClick = onEdit)
                        .background(SyllColors.neutralSurface, CircleShape)
                        .padding(horizontal = Spacing.m)
                        .semantics { contentDescription = hint },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.x_more, hidden), style = Typography.secondary.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.ink)
                }
            }
        }
    }
}

@Composable
private fun RoutineSection(
    preferences: LearningPreferences,
    onEdit: () -> Unit,
    autoBalance: Boolean,
    override: NewWordOverride?,
    onDailySpeaking: (Boolean) -> Unit,
    onExpandKnownWords: (Boolean) -> Unit,
    onAutoBalance: (Boolean) -> Unit,
    onCancelOverride: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.your_routine)) { EditLink(stringResource(R.string.edit_routine), onEdit) }
        Column(Modifier.fillMaxWidth().cardSurface()) {
            DataRow(stringResource(R.string.each_session), sessionSizeText(preferences))
            CardDivider()
            // Auto mode sizes reviews by time, so the number only applies to a fixed goal.
            if (!preferences.isAutoSize) {
                DataRow(stringResource(R.string.reviews_session), stringResource(R.string.x_words, preferences.effectiveReviewsPerSession))
                CardDivider()
            }
            DataRow(
                stringResource(R.string.learning_days),
                if (preferences.isEveryDay) stringResource(R.string.every_day) else learningDaysSummary(preferences.learningDays),
            )
            CardDivider()
            DataRow(
                stringResource(R.string.reminder),
                if (preferences.reminderEnabled) reminderTimeText(LocalTime.of(preferences.reminderHour, preferences.reminderMinute)) else stringResource(R.string.off),
            )
            CardDivider()
            ToggleRow(
                stringResource(R.string.speaking_practice_2),
                stringResource(R.string.read_words_aloud_in_your_lessons_right_or_wrong),
                stringResource(R.string.about_speaking_practice),
                preferences.dailySpeaking,
                onDailySpeaking,
            )
            CardDivider()
            ToggleRow(
                stringResource(R.string.learn_more_meanings),
                stringResource(R.string.each_session_adds_up_to_3_more_meanings_of_words),
                stringResource(R.string.about_learning_more_meanings),
                preferences.expandKnownWords,
                onExpandKnownWords,
            )
            // Balancing and a temporary lower goal are fixed-mode only: auto mode balances by time.
            if (!preferences.isAutoSize) {
                CardDivider()
                ToggleRow(
                    stringResource(R.string.balance_reviews_and_new_words),
                    stringResource(R.string.fewer_new_words_while_many_words_wait_for_review),
                    stringResource(R.string.about_balancing_reviews_and_new_words),
                    autoBalance,
                    onAutoBalance,
                )
                override?.let {
                    CardDivider()
                    OverrideRow(it, onCancelOverride)
                }
            }
        }
    }
}

/** Label and ⓘ (the explanation is in its popover, not a subtitle), then the switch, saved at once. */
@Composable
private fun ToggleRow(label: String, info: String, infoLabel: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.rowMinHeight).padding(horizontal = Spacing.m, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = Typography.body, color = SyllColors.ink)
        InfoPopoverButton(info, infoLabel)
        Spacer(Modifier.weight(1f))
        SyllSwitch(isOn, onChange, label)
    }
}

@Composable
private fun OverrideRow(override: NewWordOverride, onCancel: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val until = override.until
    val untilText = if (override.mode == NewWordOverrideMode.UNTIL_DATE && until != null) {
        val local = until.atZone(ZoneId.systemDefault())
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(local)
        stringResource(R.string.until_x, "${local.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} $time")
    } else {
        stringResource(R.string.until_10_or_fewer_words_are_waiting)
    }
    val cancelLabel = stringResource(R.string.cancel_lowered_new_words)
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = Spacing.rowMinHeight).padding(horizontal = Spacing.m, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            Text(stringResource(R.string.lowered_to_x_new_words, override.value), style = Typography.body, color = SyllColors.ink)
            Text(untilText, style = Typography.micro, color = SyllColors.mutedInk)
        }
        TextLink(stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.semantics { contentDescription = cancelLabel })
    }
}

/** Collections the learner has learned from. The active one is always reviewed. */
@Composable
private fun ReviewSection(
    preferences: LearningPreferences,
    isPaused: (String) -> Boolean,
    onToggle: (VocabCollection, Boolean) -> Unit,
    modifier: Modifier,
) {
    val collections = CatalogState.collections.filter { (it.learned ?: 0) > 0 }
    Column(modifier) {
        SectionTitle(stringResource(R.string.review))
        if (collections.isEmpty()) {
            Text(stringResource(R.string.collections_you_learn_from_will_show_up_here), style = Typography.secondary, color = SyllColors.mutedInk)
        } else {
            Column(Modifier.fillMaxWidth().cardSurface()) {
                collections.forEachIndexed { index, collection ->
                    if (index > 0) CardDivider()
                    val isActive = collection.id == preferences.collectionId
                    val isReviewed = isActive || !isPaused(collection.id)
                    val hint = stringResource(R.string.review_this_collection_s_words)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = Spacing.rowMinHeight)
                            .padding(horizontal = Spacing.m, vertical = Spacing.s)
                            .semantics { contentDescription = hint },
                        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CollectionMarkDot(CollectionMarkColor.color(collection), size = Spacing.s - 2.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                            Text(collection.displayName(), style = Typography.body.copy(fontWeight = FontWeight.SemiBold), color = SyllColors.ink)
                            Text(
                                if (isActive) {
                                    stringResource(R.string.x_words_your_current_collection_is_always_review, collection.learned ?: 0)
                                } else {
                                    stringResource(R.string.x_words_learned, collection.learned ?: 0)
                                },
                                style = Typography.micro,
                                color = SyllColors.mutedInk,
                            )
                        }
                        // The active collection is always reviewed, so its switch is on and fixed.
                        SyllSwitch(isReviewed, { onToggle(collection, it) }, collection.displayName(), enabled = !isActive)
                    }
                }
            }
        }
    }
}
