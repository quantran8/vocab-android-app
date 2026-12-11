package com.syll.features.onboarding

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material.icons.outlined.Refresh
import com.syll.designsystem.components.SkeletonLine
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.components.skeletonAccessibility
import com.syll.designsystem.components.skeletonSweep
import com.syll.features.plan.topicSelectionTotal
import com.syll.features.plan.wordsText
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalAuthStore
import com.syll.app.LocalLearnerStore
import com.syll.app.LocalPracticeSessionStore
import com.syll.domain.practice.SessionMode
import com.syll.app.LocalOnboardingStore
import com.syll.app.LocalPlacementTestStore
import com.syll.app.UserMessage
import com.syll.app.text
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.BackButton
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.CardRow
import com.syll.designsystem.components.CollectionMarkDot
import com.syll.designsystem.components.Eyebrow
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PlanSectionTitle
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.ProgressTrack
import com.syll.designsystem.components.ScreenTitle
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.SyllieView
import com.syll.designsystem.components.cardSurface
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.features.auth.AuthFooterLink
import com.syll.features.auth.AuthStore
import com.syll.features.placement.PlacementTestView
import com.syll.features.plan.CollectionList
import com.syll.features.plan.CollectionMarkColor
import com.syll.features.plan.DailySpeakingToggle
import com.syll.features.plan.LearningDaysPicker
import com.syll.features.plan.LevelList
import com.syll.features.plan.PlacementTestCard
import com.syll.features.plan.ReminderPicker
import com.syll.features.plan.PlanCaption
import com.syll.features.plan.SessionMinutesPicker
import com.syll.features.plan.sessionSizeText
import com.syll.features.plan.TopicPicker
import com.syll.features.plan.displayName
import com.syll.features.plan.learningDaysSummary
import com.syll.features.plan.reminderTimeText
import com.syll.features.legal.LegalConsentNote
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * iOS `OnboardingView`: Welcome → Collection → Level (optionally through the placement test) or Topics → Routine →
 * Ready → Account (ios_app docs/scope-and-level-proposal.md 3.2, 3.3). A collection is divided by level or by topic,
 * so only one of the two follows it. It runs before sign-up: nothing is saved until the account step. Welcome, the
 * test, Ready and Account are whole screens; the questions share [SetupFlow]'s frame.
 */
@Composable
fun OnboardingView() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val placement = LocalPlacementTestStore.current
    val motion = LocalMotion.current
    // Signed in, the account step is sending the plan; there is nothing to go back to.
    val isSavingPlan = store.step == OnboardingStore.Step.ACCOUNT && auth.phase == AuthStore.Phase.SIGNED_IN

    BackHandler(enabled = store.step != OnboardingStore.Step.WELCOME && store.step != OnboardingStore.Step.READY && !isSavingPlan) {
        if (store.step == OnboardingStore.Step.PLACEMENT) placement.cancel()
        store.back()
    }

    AnimatedContent(
        targetState = screenOf(store.step),
        transitionSpec = { motion.stepTransition(isMovingBack = store.isMovingBack) },
        label = "onboardingScreen",
        modifier = Modifier.fillMaxSize().background(SyllColors.canvas),
    ) { screen ->
        when (screen) {
            Screen.WELCOME -> WelcomeScreen()
            Screen.SETUP -> SetupFlow()
            Screen.PLACEMENT -> PlacementScreen()
            Screen.READY -> ReadyScreen()
            Screen.ACCOUNT -> OnboardingAccountScreen()
        }
    }
}

private enum class Screen { WELCOME, SETUP, PLACEMENT, READY, ACCOUNT }

private fun screenOf(step: OnboardingStore.Step) = when (step) {
    OnboardingStore.Step.WELCOME -> Screen.WELCOME
    OnboardingStore.Step.PLACEMENT -> Screen.PLACEMENT
    OnboardingStore.Step.READY -> Screen.READY
    OnboardingStore.Step.ACCOUNT -> Screen.ACCOUNT
    else -> Screen.SETUP
}

// Welcome

@Composable
private fun WelcomeScreen() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.xl, vertical = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.weight(1f))
            // At this frame his body is about 160 dp wide.
            SyllieView(SyllieMood.HAPPY, Modifier.size(267.dp, 220.dp))
            ScreenTitle(stringResource(R.string.hi_i_m_syllie), Modifier.padding(top = Spacing.l))
            Text(
                stringResource(R.string.answer_a_few_quick_questions_and_i_ll_put_togeth),
                style = Typography.body,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.s),
            )
            auth.accountDeletedNotice?.let {
                Text(it.text(), style = Typography.secondary, color = SyllColors.ink, textAlign = TextAlign.Center, modifier = Modifier.padding(top = Spacing.l))
            }
            Spacer(Modifier.weight(1f))
        }
        PinnedActionBar {
            PrimaryButton(stringResource(R.string.get_started), onClick = {
                auth.clearError()
                store.begin()
            })
            LegalConsentNote(Modifier.fillMaxWidth())
        }
        // Signed in already (an account that hasn't finished onboarding), there is nothing to log in to.
        if (auth.phase == AuthStore.Phase.SIGNED_OUT) {
            AuthFooterLink(
                prompt = stringResource(R.string.already_have_an_account),
                link = stringResource(R.string.log_in),
                onClick = {
                    auth.clearError()
                    store.openSignIn()
                },
            )
        }
    }
}

/** iOS `OnboardingTitle`: a step's question (28 sp extrabold) and an optional line under it. */
@Composable
fun OnboardingTitle(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Text(title, style = Typography.stepTitle, color = SyllColors.ink, modifier = Modifier.semantics { heading() })
        if (subtitle != null) Text(subtitle, style = Typography.secondary, color = SyllColors.bodyInk)
    }
}

// Setup flow

/** Steps counted by the header: Collection, then Level or Topics (whichever the collection is divided by), Routine. */
private const val SETUP_STEP_COUNT = 3

/** One persistent frame for the questions. The header and pinned action stay; only the content slides. */
@Composable
private fun SetupFlow() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val motion = LocalMotion.current
    val scope = rememberCoroutineScope()
    val stepNumber = when (store.step) {
        OnboardingStore.Step.LEVEL, OnboardingStore.Step.TOPICS -> 2
        OnboardingStore.Step.ROUTINE -> 3
        else -> 1
    }
    val canAct = when (store.step) {
        OnboardingStore.Step.COLLECTION -> store.canContinueFromCollection
        OnboardingStore.Step.LEVEL -> store.canContinueFromLevel
        OnboardingStore.Step.TOPICS -> store.canContinueFromTopics
        OnboardingStore.Step.ROUTINE -> store.draft.isComplete && !store.isSaving
        else -> false
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        SetupHeader(stepNumber, onBack = store::back)

        AnimatedContent(
            targetState = store.step,
            transitionSpec = { motion.stepTransition(isMovingBack = store.isMovingBack) },
            label = "setupStep",
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            contentAlignment = Alignment.TopStart,
        ) { step ->
            when (step) {
                OnboardingStore.Step.LEVEL -> LevelStep()
                OnboardingStore.Step.TOPICS -> TopicsStep()
                OnboardingStore.Step.ROUTINE -> RoutineStep()
                else -> CollectionStep()
            }
        }

        PinnedActionBar {
            // The topics step says what the choice adds up to, and what's missing while nothing is chosen.
            if (store.step == OnboardingStore.Step.TOPICS) {
                topicSelectionTotal(store.draft, store.chosenWordCount)?.let {
                    Text(
                        it,
                        style = Typography.micro.copy(fontWeight = FontWeight.SemiBold),
                        color = SyllColors.mutedInk,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
            PrimaryButton(
                title = stringResource(if (store.step == OnboardingStore.Step.ROUTINE) R.string.create_my_study_plan else R.string.s_continue),
                requirement = if (store.step == OnboardingStore.Step.TOPICS) stringResource(R.string.choose_at_least_one_topic) else null,
                enabled = canAct,
                onClick = {
                    when (store.step) {
                        OnboardingStore.Step.COLLECTION -> store.continueFromCollection()
                        OnboardingStore.Step.LEVEL -> store.continueFromLevel()
                        OnboardingStore.Step.TOPICS -> store.continueToRoutine()
                        OnboardingStore.Step.ROUTINE -> scope.launch { store.createFlow(isSignedIn = auth.phase == AuthStore.Phase.SIGNED_IN) }
                        else -> Unit
                    }
                },
            )
        }
    }
}

/** A back button and one segment per question; the bar says which step this is, so there's no "Step 2 of 4". */
@Composable
private fun SetupHeader(step: Int, onBack: () -> Unit) {
    val label = stringResource(R.string.step_x_of_x, step, SETUP_STEP_COUNT)
    Row(
        Modifier
            .fillMaxWidth()
            // The back button's circle starts on the margin; its touch target overhangs.
            .padding(start = Spacing.screenGutter - (Spacing.minTouchTarget - Spacing.iconButton) / 2, end = Spacing.screenGutter)
            .padding(top = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton(onBack)
        Row(
            Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = label },
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            repeat(SETUP_STEP_COUNT) { index ->
                ProgressTrack(if (index < step) 1f else 0f, Modifier.weight(1f), height = 6.dp)
            }
        }
    }
}

/** A scrolling step body with the frame's margins. */
@Composable
private fun StepPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screenGutter).padding(bottom = Spacing.l),
        content = content,
    )
}

@Composable
private fun SaveErrorText(message: UserMessage?) {
    if (message == null) return
    Row(
        Modifier.fillMaxWidth().padding(top = Spacing.m),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Filled.Error, contentDescription = null, tint = SyllColors.destructiveInk, modifier = Modifier.size(18.dp))
        Text(message.text(), style = Typography.secondary.copy(fontWeight = FontWeight.Medium), color = SyllColors.destructiveInk)
    }
}

// Level

@Composable
private fun LevelStep() {
    val store = LocalOnboardingStore.current
    val placement = LocalPlacementTestStore.current
    StepPage {
        OnboardingTitle(
            stringResource(R.string.how_strong_is_your_vocabulary),
            stringResource(R.string.syll_brings_words_at_this_level_and_above_first),
        )
        Box(Modifier.padding(top = Spacing.l)) {
            PlacementTestCard(onClick = {
                placement.start(savesLevel = false)
                store.openPlacementTest()
            })
        }
        Eyebrow(stringResource(R.string.or_choose_it_yourself), Modifier.padding(top = Spacing.l, bottom = Spacing.xs))
        LevelList(store.level, store.draft.collection, onSelect = store::selectLevel)
        SaveErrorText(store.errorMessage)
    }
}

@Composable
private fun PlacementScreen() {
    val store = LocalOnboardingStore.current
    val scope = rememberCoroutineScope()
    PlacementTestView(
        doneTitle = stringResource(R.string.use_this_level),
        isDoneEnabled = !store.isSaving,
        doneError = store.errorMessage,
        onDone = { result -> scope.launch { store.acceptPlacement(result) } },
        onChooseLevel = store::chooseLevelByHand,
        onLeave = store::back,
    )
}

// Collection

@Composable
private fun CollectionStep() {
    val store = LocalOnboardingStore.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (!store.isCatalogReady) store.loadCatalog()
    }
    StepPage {
        OnboardingTitle(
            stringResource(R.string.which_collection_do_you_want_to_learn),
            stringResource(R.string.pick_one_you_can_change_it_any_time),
        )
        Box(Modifier.padding(top = Spacing.l)) {
            when {
                store.isCatalogReady -> CollectionList(store.draft.collectionId, onSelect = store::selectCollection)
                store.catalogFailed -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    SaveErrorText(store.errorMessage)
                    TextLink(stringResource(R.string.try_again_2), onClick = { scope.launch { store.loadCatalog() } }, icon = Icons.Outlined.Refresh)
                }
                else -> CollectionListSkeleton()
            }
        }
    }
}

/** Three rows the size of a collection row: name, one line of description, one of facts. */
@Composable
private fun CollectionListSkeleton() {
    Column(Modifier.fillMaxWidth().cardSurface().skeletonSweep().skeletonAccessibility()) {
        repeat(3) { index ->
            if (index > 0) CardDivider()
            Column(Modifier.fillMaxWidth().padding(Spacing.m), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                SkeletonLine(Typography.emphasis, width = 120.dp)
                SkeletonLine(Typography.micro)
                SkeletonLine(Typography.caption, width = 180.dp)
            }
        }
    }
}

// Topics

/** Only for a collection divided by topic: nothing is chosen yet, and every chip says how many words it holds. */
@Composable
private fun TopicsStep() {
    val store = LocalOnboardingStore.current
    LaunchedEffect(store.draft.topicIds) { store.refreshWordCount() }
    StepPage {
        OnboardingTitle(
            stringResource(R.string.which_topics_do_you_need_to_review),
            stringResource(R.string.choose_the_topics_you_need_to_review),
        )
        store.draft.collection?.let { collection ->
            Box(Modifier.padding(top = Spacing.l)) {
                TopicPicker(
                    collection = collection,
                    selectedIds = store.draft.topicIds,
                    onToggleTopic = store::toggleTopic,
                    onToggleAll = store::toggleAllTopics,
                    countsSelection = true,
                    showsProgress = false,
                    showsWordCounts = true,
                )
            }
        }
        SaveErrorText(store.errorMessage)
    }
}

// Routine

@Composable
private fun RoutineStep() {
    val store = LocalOnboardingStore.current
    StepPage {
        OnboardingTitle(stringResource(R.string.your_routine))
        Column(Modifier.padding(top = Spacing.l), verticalArrangement = Arrangement.spacedBy(Spacing.l)) {
            // Asks for time, never a word count: the server splits each session (backend auto mode).
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                PlanSectionTitle(stringResource(R.string.how_long_do_you_want_each_session_to_be))
                SessionMinutesPicker(store.draft.sessionMinutes, onSelect = store::selectSessionMinutes)
                PlanCaption(stringResource(R.string.syll_splits_the_time_between_reviews_and_new_wor))
            }
            DailySpeakingToggle(store.draft, onChange = { store.draft = it }, onSelectionChanged = store.haptics::selectionChanged)
            LearningDaysPicker(store.draft.learningDays, onToggleDay = store::toggleDay, onToggleEveryDay = store::toggleEveryDay)
            ReminderPicker(store.draft, onChange = { store.draft = it })
        }
        SaveErrorText(store.errorMessage)
    }
}

// Ready

/** The plan in one card, and the first lesson one tap away. */
@Composable
private fun ReadyScreen() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val practice = LocalPracticeSessionStore.current
    val appScope = LocalAppScope.current
    val draft = store.draft
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(top = Spacing.xl, bottom = Spacing.l),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SyllieView(SyllieMood.PROUD, Modifier.size(187.dp, 154.dp))
            ScreenTitle(stringResource(R.string.your_plan_is_ready), Modifier.padding(top = Spacing.l))
            Text(
                draft.sessionMinutes?.let { stringResource(R.string.your_first_lesson_takes_about_x_minutes, it) }
                    ?: stringResource(R.string.your_first_lesson_has_x_new_words, draft.wordsPerDay),
                style = Typography.secondary,
                color = SyllColors.bodyInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )

            Column(Modifier.padding(top = Spacing.xl).cardSurface()) {
                store.level?.takeIf { store.asksLevel }?.let {
                    SummaryRow(stringResource(R.string.vocabulary_level)) { Text(it.code) }
                    CardDivider()
                }
                draft.collection?.let { collection ->
                    SummaryRow(stringResource(R.string.collection)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                            CollectionMarkDot(CollectionMarkColor.color(collection))
                            Text(
                                if (collection.isByLevel) collection.displayName() else stringResource(R.string.x_x_topics, collection.displayName(), draft.topicIds.size),
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                    CardDivider()
                    learnableWords(draft)?.let { words ->
                        SummaryRow(stringResource(R.string.words_to_learn)) { Text(wordsText(words)) }
                        CardDivider()
                    }
                }
                SummaryRow(stringResource(R.string.each_session)) { Text(sessionSizeText(draft)) }
                CardDivider()
                SummaryRow(stringResource(R.string.learning_days)) { Text(learningDaysSummary(draft.learningDays)) }
                CardDivider()
                SummaryRow(stringResource(R.string.reminder)) {
                    Text(
                        if (draft.reminderEnabled) {
                            reminderTimeText(LocalTime.of(draft.reminderHour, draft.reminderMinute))
                        } else {
                            stringResource(R.string.off)
                        },
                    )
                }
            }

            Text(
                stringResource(R.string.you_can_change_this_in_profile),
                style = Typography.micro,
                color = SyllColors.mutedInk,
                modifier = Modifier.padding(top = Spacing.s),
            )
        }
        PinnedActionBar {
            // Both in one turn: the route leaves onboarding straight for the session, never showing Home.
            // Without an account the account step comes first, and starts the lesson once the plan is saved.
            PrimaryButton(
                stringResource(R.string.start_my_first_lesson),
                onClick = {
                    if (auth.phase != AuthStore.Phase.SIGNED_IN) {
                        store.continueToAccount()
                    } else {
                        store.finish()
                        appScope.launch { practice.start(SessionMode.DAILY) }
                    }
                },
                kind = ActionButtonKind.PRACTICE,
            )
        }
    }
}

/** The whole collection, or for a topic collection the chosen topics' words (null when a count is missing). */
private fun learnableWords(draft: com.syll.domain.LearningPreferences): Int? {
    val collection = draft.collection ?: return null
    if (collection.isByLevel || draft.hasAllTopics) return collection.totalWords
    val chosen = com.syll.domain.TopicCatalog.topics(draft.topicIds)
    if (chosen.isEmpty() || chosen.any { it.totalWords == null }) return null
    return chosen.sumOf { it.totalWords ?: 0 }
}

@Composable
private fun SummaryRow(label: String, value: @Composable () -> Unit) {
    CardRow(Modifier.semantics(mergeDescendants = true) {}) {
        Text(label, style = Typography.body, color = SyllColors.bodyInk)
        Spacer(Modifier.weight(1f))
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalTextStyle provides Typography.emphasis.copy(color = SyllColors.ink),
        ) { value() }
    }
}
