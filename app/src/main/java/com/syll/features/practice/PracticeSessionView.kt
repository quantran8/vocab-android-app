package com.syll.features.practice

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WorkspacePremium
import kotlinx.coroutines.CancellationException
import androidx.compose.animation.AnimatedVisibility
import com.syll.features.words.OtherMeaningsSheet
import com.syll.features.words.OtherMeaningsLink
import com.syll.app.LocalLearnerStore
import com.syll.network.WordDetail
import com.syll.app.LocalAppScope
import com.syll.features.practice.results.PracticeResultsView
import com.syll.domain.practice.CommitSummary
import com.syll.designsystem.motion.MotionTokens
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.syll.R
import com.syll.app.LocalLearningPlanStore
import com.syll.app.LocalPracticeSessionStore
import com.syll.app.text
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.ConfirmSheet
import com.syll.designsystem.components.ConfirmSheetStyle
import com.syll.designsystem.components.FlowHeader
import com.syll.designsystem.components.PinnedActionBar
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.StatusScreen
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.domain.NewWordReason
import com.syll.domain.practice.LearnCard
import com.syll.domain.practice.PartOpening
import com.syll.domain.practice.PlanStep
import com.syll.domain.practice.SessionPart
import com.syll.domain.practice.TaskPhase
import com.syll.domain.practice.TaskTemplate
import com.syll.features.plan.displayName
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.syll.domain.report.ContentReportTarget
import com.syll.features.report.ContentReportAction
import com.syll.features.report.LocalContentReportAction
import com.syll.features.report.ContentReportSheet

/** iOS `PracticeSessionView`: everything between tapping a practice button and returning to the tab it was started from. */
@Composable
fun PracticeSessionView() {
    val store = LocalPracticeSessionStore.current
    val scope = rememberCoroutineScope()
    val close = { store.close() }

    val motion = LocalMotion.current
    // Stages cross-fade with the `transition` curve (iOS `motion.perform(transition)` around stage changes).
    AnimatedContent(
        store.stage,
        Modifier.fillMaxSize().background(SyllColors.canvas),
        transitionSpec = { fadeIn(motion.animation(MotionTokens.transition)) togetherWith fadeOut(motion.animation(MotionTokens.transition)) },
        // A part's opening screen and its steps share one flow, so the header stays put between them.
        // So do the celebration and the results that fill it in: it keeps playing when the commit answers.
        contentKey = {
            when (it) {
                is PracticeSessionStore.Stage.Opening -> PracticeSessionStore.Stage.Running::class
                is PracticeSessionStore.Stage.Finished -> PracticeSessionStore.Stage.Celebrating::class
                else -> it::class
            }
        },
        label = "sessionStage",
    ) { stage ->
    Box(Modifier.fillMaxSize().background(SyllColors.canvas)) {
        when (stage) {
            PracticeSessionStore.Stage.Idle -> Unit
            PracticeSessionStore.Stage.Planning -> StatusScreen(
                stringResource(R.string.preparing_your_session), Modifier.safeDrawingPadding(), isBusy = true, showsFlyingSyllie = true,
            )
            PracticeSessionStore.Stage.Committing -> StatusScreen(
                stringResource(R.string.saving_your_progress), Modifier.safeDrawingPadding(), isBusy = true, showsFlyingSyllie = true,
            )
            PracticeSessionStore.Stage.Empty -> EmptyScreen()
            // One call site, so the flow keeps its state from an opening to its steps.
            is PracticeSessionStore.Stage.Opening, PracticeSessionStore.Stage.Running ->
                PracticeFlowView((stage as? PracticeSessionStore.Stage.Opening)?.opening)
            // One call site too, for the same reason.
            PracticeSessionStore.Stage.Celebrating, is PracticeSessionStore.Stage.Finished ->
                SessionFinishView((stage as? PracticeSessionStore.Stage.Finished)?.summary)
            is PracticeSessionStore.Stage.Failed -> when (val failure = stage.failure) {
                is PracticeSessionStore.Failure.Planning -> StatusScreen(
                    stringResource(R.string.couldn_t_start_the_session), Modifier.safeDrawingPadding(), message = failure.message.text(),
                ) {
                    PrimaryButton(stringResource(R.string.try_again_2), onClick = { scope.launch { store.retry() } })
                    SecondaryButton(stringResource(R.string.close), onClick = close)
                }
                is PracticeSessionStore.Failure.Commit -> StatusScreen(
                    stringResource(R.string.your_progress_isn_t_saved_yet), Modifier.safeDrawingPadding(), message = failure.message.text(),
                ) {
                    PrimaryButton(stringResource(R.string.try_saving_again), onClick = { scope.launch { store.retry() } })
                }
                is PracticeSessionStore.Failure.SessionLost -> StatusScreen(
                    stringResource(R.string.session_ended), Modifier.safeDrawingPadding(), message = failure.message.text(),
                ) {
                    SecondaryButton(stringResource(R.string.close), onClick = close)
                }
            }
        }
    }
    }

    // In the flow Back does what ✕ does; elsewhere it closes.
    val isInFlow = store.stage is PracticeSessionStore.Stage.Opening || store.stage == PracticeSessionStore.Stage.Running
    val isSaving = store.stage == PracticeSessionStore.Stage.Committing || store.stage == PracticeSessionStore.Stage.Celebrating
    BackHandler(enabled = !isInFlow && !isSaving) {
        store.close()
    }
}

@Composable
private fun EmptyScreen() {
    val store = LocalPracticeSessionStore.current
    val plan = LocalLearningPlanStore.current
    val withheld = store.newWords?.withheldReason
    val modifier = Modifier.safeDrawingPadding()
    val closeButton: @Composable () -> Unit = { SecondaryButton(stringResource(R.string.close), onClick = { store.close() }) }
    when {
        store.isDaily && withheld == NewWordReason.SCOPE_EXHAUSTED -> StatusScreen(
            stringResource(R.string.you_ve_learned_every_new_word_here),
            modifier,
            message = stringResource(
                if (plan.current.hasAllTopics) R.string.you_can_still_review_and_practise_the_words_you else R.string.you_can_still_review_and_practise_the_words_you_2,
            ),
        ) {
            PrimaryButton(
                stringResource(if (plan.current.hasAllTopics) R.string.change_collection else R.string.choose_topics),
                onClick = { store.close(PracticeSessionStore.FollowUp.CHOOSE_TOPICS) },
            )
            SecondaryButton(stringResource(R.string.practise), onClick = { store.close(PracticeSessionStore.FollowUp.RANDOM_PRACTICE) })
            closeButton()
        }
        // The free plan's new words are used up and nothing is due.
        store.isDaily && withheld == NewWordReason.FREE_LIMIT -> StatusScreen(
            stringResource(R.string.you_ve_learned_all_your_free_words),
            modifier,
            message = stringResource(R.string.upgrade_to_premium_to_keep_learning_new_words_yo),
        ) {
            PrimaryButton(
                stringResource(R.string.get_premium),
                onClick = { store.close(PracticeSessionStore.FollowUp.UPGRADE) },
                icon = Icons.Filled.WorkspacePremium,
                kind = ActionButtonKind.PREMIUM,
            )
            SecondaryButton(stringResource(R.string.practise), onClick = { store.close(PracticeSessionStore.FollowUp.RANDOM_PRACTICE) })
            closeButton()
        }
        else -> StatusScreen(stringResource(R.string.nothing_to_practise_right_now), modifier, message = emptyMessage()) {
            closeButton()
        }
    }
}

@Composable
private fun emptyMessage(): String {
    val store = LocalPracticeSessionStore.current
    return stringResource(
        when {
            store.isWeakPractice -> R.string.words_you_keep_missing_will_show_up_here
            store.isSpeakingPractice -> if (store.canRecord) {
                R.string.learned_words_with_a_pronunciation_will_show_up
            } else {
                R.string.allow_microphone_access_in_settings_to_practice
            }
            store.isReviewOnly -> R.string.no_words_are_waiting_for_review_right_now
            store.practiceFilter != null -> R.string.you_haven_t_learned_any_words_from_this_source_y
            else -> R.string.check_back_after_learning_more_words
        },
    )
}

// Flow

/** What the flow shows under its header: a part's opening screen, or the step at [index]. */
private data class FlowPage(val index: Int, val opening: PartOpening?) {
    /** An opening comes right before the step it opens. */
    val order: Int get() = index * 2 + if (opening == null) 1 else 0
}

/**
 * iOS `PracticeFlowView`: one persistent header for every part's opening screen and every step; only what is below it
 * transitions.
 */
@Composable
private fun PracticeFlowView(opening: PartOpening?) {
    val store = LocalPracticeSessionStore.current
    val motion = LocalMotion.current
    var isConfirmingExit by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<ContentReportTarget?>(null) }
    // Step numbers start over with the second plan of a daily chain.
    val host = remember(store.sessionToken, store.steps) { StepActionBarHost() }
    val progress = store.partProgress
    // iOS confirms a sent report with a toast; Android's is a snackbar.
    val snackbar = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val reportSent = stringResource(R.string.report_sent_thank_you)

    val leave: () -> Unit = {
        when {
            (opening != null && !store.hasUnsavedProgress) || store.isSaved -> store.close()
            // Nothing to lose by leaving: the save is under way, so end the session as "Continue" does.
            store.isFullyAnswered -> store.advance()
            else -> isConfirmingExit = true
        }
    }

    BackHandler(onBack = leave)

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        FlowHeader(
            stage = stringResource(
                when (progress.part) {
                    SessionPart.Kind.REVIEW -> R.string.review
                    SessionPart.Kind.NEW_WORDS -> R.string.new_words
                    SessionPart.Kind.NEW_MEANINGS -> R.string.new_meanings
                    SessionPart.Kind.PRACTICE -> R.string.practice
                },
            ),
            stageCurrent = progress.current,
            stageTotal = progress.total,
            // The finished part's bar stays full while its words are counted.
            step = when {
                store.isCountingFinishedPart -> progress.total
                opening != null -> 0
                else -> progress.current
            },
            totalSteps = progress.total,
            closeLabel = stringResource(R.string.exit_flow),
            onClose = leave,
            modifier = Modifier.padding(horizontal = Spacing.practiceGutter).padding(top = Spacing.xxs, bottom = Spacing.s),
        )
        // The step's report flag (beside the question, or in a Learn card's details row); it captures what's on screen
        // when tapped. Null where reporting is off (the Lab, the checkpoint challenge).
        val reportAction = if (store.contentReportTarget != null) {
            ContentReportAction(store.canOpenContentReport) { reportTarget = store.contentReportTarget }
        } else {
            null
        }
        // The snackbar sits at the foot of the step, right above its pinned bar: never over Check or Continue (M3).
        Box(Modifier.weight(1f).fillMaxWidth()) {
            CompositionLocalProvider(LocalStepActionBarHost provides host) {
                AnimatedContent(
                    targetState = FlowPage(store.stepIndex, opening),
                    // No SizeTransform: the pinned bar changes height on step change, and an animated size would shift the step.
                    transitionSpec = { motion.stepTransition(isMovingBack = false) using null },
                    contentKey = { it.order },
                    label = "practiceStep",
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    CompositionLocalProvider(LocalStepIndex provides page.order, LocalContentReportAction provides reportAction) {
                        if (page.opening != null) {
                            PartOpeningView(
                                page.opening,
                                isCounting = store.isCountingFinishedPart,
                                onCounted = store::finishedPartCounted,
                                onCountEnded = store::endFinishedPartCount,
                                onStart = store::startPart,
                            )
                        } else {
                            store.steps.getOrNull(page.index)?.let { StepView(it) }
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
        // Only the step content slides; its bottom bar is drawn here and stays in place.
        host.bar?.invoke()
    }

    reportTarget?.let { target ->
        ContentReportSheet(
            target,
            onDismiss = { reportTarget = null },
            onSent = {
                reportTarget = null
                snackbarScope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(reportSent)
                }
            },
        )
    }

    if (isConfirmingExit) {
        ConfirmSheet(
            style = ConfirmSheetStyle.LeavePractice,
            title = stringResource(R.string.leave_the_session),
            message = stringResource(R.string.progress_only_counts_once_the_whole_session_is_f),
            cancelTitle = stringResource(R.string.keep_practising),
            confirmTitle = stringResource(R.string.leave_without_saving),
            onDismiss = { isConfirmingExit = false },
            onConfirm = {
                isConfirmingExit = false
                store.close()
            },
        )
    }
}

@Composable
private fun StepView(step: PlanStep) {
    val store = LocalPracticeSessionStore.current
    when (step) {
        is PlanStep.Learn -> LearnCardStep(step.card)
        is PlanStep.Practice -> {
            val attempt = store.attempts[step.task.id] ?: return
            val offer = store.knownCheckOffer
            if (step.phase == TaskPhase.KNOWN_CHECK && offer != null && store.currentStep == step) {
                LearnCardStep(offer, offersKnownCheck = true)
            } else {
                PracticeTaskView(attempt)
            }
        }
    }
}

/** iOS `PracticeTaskView`: picks the view for a task's template. Shared by live sessions and Practice Lab. */
@Composable
fun PracticeTaskView(attempt: com.syll.domain.practice.TaskAttempt) {
    when (attempt.task.template) {
        TaskTemplate.SELECT -> ChoiceTaskView(attempt)
        TaskTemplate.CLOZE_SELECT -> ClozeTaskView(attempt)
        TaskTemplate.TYPING -> TypingTaskView(attempt)
        TaskTemplate.FLY_REORDER -> ReorderTaskView(attempt)
        TaskTemplate.MATCH -> MatchTaskView(attempt)
        TaskTemplate.SURGERY -> SurgeryTaskView(attempt)
        TaskTemplate.RECORDING -> RecordingTaskView(attempt)
    }
}

/** iOS `LearnCardStep`: the word's card, or the known-check offer ("Continue" / "I know this word"). */
@Composable
private fun LearnCardStep(card: LearnCard, offersKnownCheck: Boolean = false) {
    val store = LocalPracticeSessionStore.current
    val learner = LocalLearnerStore.current
    var otherMeanings by remember(card.wordId) { mutableStateOf<List<WordDetail.Meaning>>(emptyList()) }
    var isShowingOtherMeanings by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.practiceGutter)
            .padding(top = Spacing.m, bottom = Spacing.l),
    ) {
        WordIntroCard(card, playAudio = card.audio?.let { clip -> { store.playClip(clip) } }, isPlayingAudio = store.audio.isPlaying)
        // Reference only: the word's other meanings, outside the lesson. Fades in once loaded.
        val motion = LocalMotion.current
        AnimatedVisibility(
            otherMeanings.isNotEmpty(),
            enter = fadeIn(motion.animation(MotionTokens.transition)),
            exit = fadeOut(motion.animation(MotionTokens.transition)),
        ) {
            OtherMeaningsLink(otherMeanings.size) { isShowingOtherMeanings = true }
        }
    }
    // A failed load just leaves the link out.
    LaunchedEffect(card.wordId) {
        val wordId = card.wordId ?: return@LaunchedEffect
        val detail = try {
            learner.wordDetail(wordId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@LaunchedEffect
        }
        otherMeanings = detail.meanings.filter { it.meaningId != card.meaningId }
    }
    if (isShowingOtherMeanings) {
        OtherMeaningsSheet(card.word, otherMeanings, onDismiss = { isShowingOtherMeanings = false })
    }
    // A new word is heard once as its card appears, after the step transition, only while the session runs.
    LaunchedEffect(card) {
        val clip = card.audio ?: return@LaunchedEffect
        delay(AUTOPLAY_DELAY_MS)
        if (store.stage == PracticeSessionStore.Stage.Running) store.playClip(clip)
    }
    StepActionBar {
        PinnedActionBar(endsWithText = offersKnownCheck, gutter = Spacing.practiceGutter) {
            if (offersKnownCheck) {
                PrimaryButton(stringResource(R.string.s_continue), onClick = store::declineKnownCheck)
                SecondaryButton(
                    stringResource(R.string.i_know_this_meaning),
                    onClick = store::markKnown,
                    kind = ActionButtonKind.PLAIN,
                )
            } else {
                PrimaryButton(stringResource(R.string.s_continue), onClick = store::advance)
            }
        }
    }
}

/**
 * iOS `SessionFinishView`: the end of a session, one screen, Syllie's celebration with the results under it. [summary] is
 * null until the commit answers.
 */
@Composable
private fun SessionFinishView(summary: CommitSummary?) {
    val store = LocalPracticeSessionStore.current
    val plan = LocalLearningPlanStore.current
    val appScope = LocalAppScope.current
    val result = remember(summary) { store.result(summary ?: CommitSummary()) }
    // The collection this session finished; a finished topic alone is not called out.
    val finishedScopeName = if (store.scopeEvents?.collectionCompleted == true) plan.current.collection?.displayName() else null
    PracticeResultsView(
        result = result,
        scopeEvents = store.scopeEvents,
        onChooseTopics = { store.close(PracticeSessionStore.FollowUp.CHOOSE_TOPICS) },
        firstTryCount = store.firstTryCount,
        // Planning swaps this screen out, so it runs in the app's scope.
        onPracticeAgain = if (store.canPracticeAgain) ({ appScope.launch { store.practiceAgain() } }) else null,
        onDone = { store.close() },
        effort = store.effort,
        wordMilestone = store.wordMilestone,
        finishedScopeName = finishedScopeName,
        isSaving = summary == null,
        celebratesEarly = store.celebratesEarly,
    )
}
