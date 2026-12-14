package com.syll.features.practice

import com.syll.domain.practice.PracticeResult
import com.syll.domain.ranking.SessionEffort
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.R
import com.syll.app.UserMessage
import com.syll.domain.practice.AudioClip
import com.syll.domain.practice.CommitBody
import com.syll.domain.practice.CommitResponse
import com.syll.domain.practice.CommitSummary
import com.syll.domain.practice.FinishedPart
import com.syll.domain.practice.KnownCheck
import com.syll.domain.practice.LearnCard
import com.syll.domain.practice.TaskTemplate
import com.syll.domain.report.ContentReportTarget
import com.syll.domain.report.canAppealAnswer
import com.syll.domain.report.reportExcerpt
import com.syll.domain.practice.NewWordsIssue
import com.syll.domain.practice.PartOpening
import com.syll.domain.practice.PlanRequest
import com.syll.domain.practice.PlanStep
import com.syll.domain.practice.PracticeTask
import com.syll.domain.practice.PracticeFilter
import com.syll.domain.practice.RecordedAudio
import com.syll.domain.practice.RecordingAssessment
import com.syll.domain.practice.RecordingScoring
import com.syll.domain.practice.ReviewSummary
import com.syll.domain.practice.ReviewWord
import com.syll.domain.practice.ScopeEvents
import com.syll.domain.practice.SessionMode
import com.syll.domain.practice.SessionPart
import com.syll.domain.practice.SessionPlan
import com.syll.domain.practice.TaskAttempt
import com.syll.domain.practice.TaskBody
import com.syll.domain.practice.TaskPhase
import com.syll.domain.practice.TaskPrompt
import com.syll.domain.practice.TranscriptMatcher
import com.syll.domain.practice.WordMilestone
import com.syll.network.ApiError
import com.syll.network.SpeechAllowance
import com.syll.network.VocabApi
import com.syll.network.asApiError
import com.syll.platform.AudioClipPlaying
import com.syll.platform.FeedbackProviding
import com.syll.platform.NoSpeechTranscriber
import com.syll.platform.SilentSoundEffects
import com.syll.platform.SoundEffectsPlaying
import com.syll.platform.SpeechTranscribing
import com.syll.platform.VoiceRecording
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

/** iOS `SessionPartProgress`: where the learner is in one part of a session. */
data class SessionPartProgress(val part: SessionPart.Kind, val current: Int, val total: Int)

/**
 * iOS `PracticeSessionStore`: runs one planned session: renders steps in order, scores instantly with each task's
 * answer key, and commits the recorded events at the end. Nothing counts until the commit succeeds. The commit goes
 * out silently as soon as the last task is answered, so the results follow the last step without a wait.
 */
class PracticeSessionStore(
    private val api: VocabApi,
    val audio: AudioClipPlaying,
    private val recorder: VoiceRecording,
    val haptics: FeedbackProviding,
    /** Where background work runs (the commit after the last step, a limit-stopped recording). Main thread. */
    private val scope: CoroutineScope,
    private val sounds: SoundEffectsPlaying = SilentSoundEffects,
    /**
     * Backend (Azure) by default. `OnDevice` falls back to the backend when a task has no reference text or
     * recognition can't run. `OnDeviceOnly` is the free tier, `QuotaUsedUp` Premium out of scoring minutes. Re-read from [scoringForSession] on every start.
     */
    var recordingScoring: RecordingScoring = RecordingScoring.Backend,
    private val transcriber: SpeechTranscribing = NoSpeechTranscriber,
    /** Monotonic milliseconds; events carry the time since their step appeared. */
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    sealed interface Stage {
        data object Idle : Stage
        data object Planning : Stage
        /** Nothing to learn or review right now. */
        data object Empty : Stage
        /** Before the first step of each daily part, shown until the learner starts it. */
        data class Opening(val opening: PartOpening) : Stage
        data object Running : Stage
        /** The saving screen: a review that may go on to new words, or a retried save. */
        data object Committing : Stage
        /** The celebration, opened before the commit has answered. [Finished] fills it in. */
        data object Celebrating : Stage
        data class Finished(val summary: CommitSummary) : Stage
        data class Failed(val failure: Failure) : Stage
    }

    sealed interface Failure {
        val message: UserMessage
        data class Planning(override val message: UserMessage) : Failure
        /** Unknown outcome or a passing outage: retrying resends the same bytes. */
        data class Commit(override val message: UserMessage) : Failure
        /** The session can't be saved any more; only a new plan helps. */
        data class SessionLost(override val message: UserMessage) : Failure
    }

    sealed interface RecordingStage {
        data object Idle : RecordingStage
        data object Recording : RecordingStage
        data object Uploading : RecordingStage
        data class Assessed(val assessment: RecordingAssessment) : RecordingStage
        /** Can retry the same audio; a persistent failure ends in `unavailable`. */
        data object UploadFailed : RecordingStage
        /** Can't record at all. The reason goes into the `unavailable` event. */
        data class Blocked(val reason: String) : RecordingStage
    }

    /** Where the shell goes after a session screen closes, when the learner picked a next step there. */
    enum class FollowUp {
        CHOOSE_TOPICS, RANDOM_PRACTICE,
        /** The free plan's new words ran out: open Premium (Phase 4). */
        UPGRADE,
    }

    object UnavailableReason {
        const val MIC_DENIED = "micPermissionDenied"
        const val RECORDER_FAILED = "recorderFailed"
        const val ASSESSMENT_FAILED = "assessmentFailed"
        const val SPEECH_UNAVAILABLE = "speechProviderUnavailable"
        /** Free tier: on-device recognition can't run (or the task has no text to check), and uploads need Premium. */
        const val ON_DEVICE_UNAVAILABLE = "onDeviceRecognitionUnavailable"
        const val SKIPPED = "userSkipped"
    }

    private var stageState by mutableStateOf<Stage>(Stage.Idle)
    var stage: Stage
        get() = stageState
        private set(value) {
            // A part's opening screen is not time spent on the task.
            if (value == Stage.Running && stageState != Stage.Running) stepShownAt = now()
            stageState = value
        }

    private var stepsState by mutableStateOf<List<PlanStep>>(emptyList())
    var steps: List<PlanStep>
        get() = stepsState
        private set(value) {
            stepsState = value
            parts = SessionPart.split(value)
        }
    var parts by mutableStateOf<List<SessionPart>>(emptyList())
        private set
    private var reviewWords = emptyList<ReviewWord>()
    /** While the opening screen still counts the words of the part before it. */
    var isCountingFinishedPart by mutableStateOf(false)
        private set
    private var stepIndexState by mutableIntStateOf(0)
    var stepIndex: Int
        get() = stepIndexState
        private set(value) {
            stepIndexState = value
            stepShownAt = now()
        }

    /** When the current step appeared; events carry the time since. */
    private var stepShownAt: Long? = null
    var attempts by mutableStateOf<Map<String, TaskAttempt>>(emptyMap())
        private set
    var recording by mutableStateOf<RecordingStage>(RecordingStage.Idle)
        private set
    /** New for every session; keys the route so screens never carry over. */
    var sessionToken by mutableStateOf(UUID.randomUUID())
        private set
    var audioFailed by mutableStateOf(false)
        private set
    /** Practice Lab: tasks are scored locally and nothing is planned, assessed or committed. */
    var isSandbox by mutableStateOf(false)
        private set
    var onSandboxEnd: () -> Unit = {}
    /** The last daily plan's new-word figures: why it had fewer new words than the goal, if it did. */
    var newWords by mutableStateOf<NewWordsIssue?>(null)
        private set
    /** From the last commit; set only by the commit that used up a topic, the scope or the collection. */
    var scopeEvents by mutableStateOf<ScopeEvents?>(null)
        private set
    /** LP and Tier across this session screen (both commits of a daily chain). Null from a backend without ranking. */
    var effort by mutableStateOf<SessionEffort?>(null)
        private set
    /** A word milestone this session reached, in either commit of a daily chain. */
    var wordMilestone by mutableStateOf<WordMilestone?>(null)
        private set
    /** Read and cleared by the shell once the session screen is gone. */
    var followUp: FollowUp? = null
        private set
    /** A daily chain's first commit (the review), kept for the results screen once the new words are saved. */
    var pendingReviewSummary by mutableStateOf<ReviewSummary?>(null)
        private set
    /** Set by the app: who scores recordings in the next session (the learner's plan can change between sessions). */
    var scoringForSession: (() -> RecordingScoring)? = null
    /** The server ran out of this learner's scoring minutes; null when the body had no `details`. */
    var onSpeechQuotaUsedUp: (SpeechAllowance?) -> Unit = {}
    /** A session was saved and its results are on screen (not the Lab). The ads count these. */
    var onSessionFinished: () -> Unit = {}
    /** Every saved commit, so a daily chain fires twice, and once if it is left after the review. */
    var onCommitted: () -> Unit = {}

    private var sessionId: String? = null
    private var lastRequest: Request? = null
    private var completedLearnIds = setOf<String>()
    private var knownChecks = mapOf<String, KnownCheck>()
    /** Known-check tasks the learner declined, and the tasks a passed check made unnecessary. Never committed. */
    private var skippedTaskIds = setOf<String>()
    /** Learn steps a passed known check skipped. */
    private var knownLearnIds by mutableStateOf(setOf<String>())

    private data class Request(
        val mode: SessionMode,
        val challengeId: String? = null,
        val filter: PracticeFilter? = null,
        val reviewOnly: Boolean = false,
    )

    /** Encoded once: a retried commit must be byte-identical or the backend reports a conflict. */
    private var commitBody: ByteArray? = null

    private sealed interface SaveOutcome {
        data class Ended(val summary: CommitSummary) : SaveOutcome
        /** A saved review, with the plan of the new words after it. */
        data class Continues(val summary: CommitSummary, val plan: SessionPlan) : SaveOutcome
        data class Failed(val failure: Failure) : SaveOutcome
    }

    private var isSaving = false
    /** The server has this session: leaving it loses nothing any more. */
    var isSaved by mutableStateOf(false)
        private set
    /** How the silent save ended, until the learner leaves the last step. */
    private var saveOutcome: SaveOutcome? = null
    /** The celebration opened before the commit answered, so its title can't depend on it. */
    var celebratesEarly by mutableStateOf(false)
        private set
    private var pendingAudio: RecordedAudio? = null
    private var latestReceiptId: String? = null
    /** Decided on a task's first take: its events can't mix receipts and transcripts. */
    private var canTranscribe: Boolean? = null
    /** Starting waits on permissions; a second tap in that gap must not start a second recorder. */
    private var isStartingRecording = false

    init {
        recorder.onLimitReached = { scope.launch { stopRecording() } }
    }

    val isActive: Boolean get() = stage != Stage.Idle
    val currentStep: PlanStep? get() = steps.getOrNull(stepIndex)

    val currentAttempt: TaskAttempt?
        get() = (currentStep as? PlanStep.Practice)?.let { attempts[it.task.id] }

    /** The check step is never answered: it shows its word's Learn card, offering "I know this word". */
    val knownCheckOffer: LearnCard?
        get() {
            val step = currentStep as? PlanStep.Practice ?: return null
            if (step.phase != TaskPhase.KNOWN_CHECK) return null
            val learnId = knownChecks[step.task.id]?.learnStepId ?: return null
            return steps.firstNotNullOfOrNull { (it as? PlanStep.Learn)?.takeIf { learn -> learn.id == learnId }?.card }
        }

    /** Words passed with "I know this" so far in this session. */
    val knownWordCount: Int get() = knownLearnIds.size

    private val currentPart: SessionPart? get() = parts.firstOrNull { stepIndex in it.range }

    /** Each part counts from its own beginning. */
    val partProgress: SessionPartProgress
        get() {
            val part = currentPart ?: return SessionPartProgress(SessionPart.Kind.PRACTICE, 1, 1)
            return SessionPartProgress(part.kind, stepIndex - part.range.first + 1, part.range.count())
        }

    /** Whether leaving now loses something: answers or cards that haven't been saved. */
    val hasUnsavedProgress: Boolean
        get() = completedLearnIds.isNotEmpty() || knownLearnIds.isNotEmpty() || attempts.values.any { it.events.isNotEmpty() }

    val firstTryCount: Int get() = attempts.values.count { it.isRightFirstTime }

    val mode: SessionMode? get() = lastRequest?.mode

    /** iOS `result(for:)`: what the results screen shows for [summary], the summary in `Stage.Finished`. */
    fun result(summary: CommitSummary): PracticeResult = PracticeResult.of(lastRequest?.mode ?: SessionMode.DAILY, summary)
    val isWeakPractice: Boolean get() = lastRequest?.mode == SessionMode.WEAK_WORDS_PRACTICE
    val isSpeakingPractice: Boolean get() = lastRequest?.mode == SessionMode.SPEAKING_PRACTICE
    val isDaily: Boolean get() = lastRequest?.mode == SessionMode.DAILY
    val isReviewOnly: Boolean get() = lastRequest?.reviewOnly == true
    val practiceFilter: PracticeFilter? get() = lastRequest?.filter
    /** Random, Weak and Speaking end with "Practice again", which plans the same request anew. */
    val canPracticeAgain: Boolean
        get() = lastRequest?.mode in setOf(SessionMode.RANDOM_PRACTICE, SessionMode.WEAK_WORDS_PRACTICE, SessionMode.SPEAKING_PRACTICE)
    /** A denied microphone empties a speaking plan, and only Settings can fix that. */
    val canRecord: Boolean get() = recorder.canRecord

    // Lifecycle

    suspend fun start(mode: SessionMode, challengeId: String? = null) {
        if (stage != Stage.Idle) return
        begin(Request(mode, challengeId = challengeId))
    }

    /** A daily session of due reviews only: no new words and no Journey slot. */
    suspend fun startReviewOnly() {
        if (stage != Stage.Idle) return
        begin(Request(SessionMode.DAILY, reviewOnly = true))
    }

    /** Random practice from [filter] (null is every learned word). */
    suspend fun startPractice(filter: PracticeFilter? = null) {
        if (stage != Stage.Idle) return
        begin(Request(SessionMode.RANDOM_PRACTICE, filter = filter))
    }

    /** From the results of a Random, Weak or Speaking session: a new session with the same source. */
    suspend fun practiceAgain() {
        val request = lastRequest
        if (stage !is Stage.Finished || !canPracticeAgain || request == null) return
        close()
        begin(request)
    }

    private suspend fun begin(request: Request) {
        lastRequest = request
        pendingReviewSummary = null
        scoringForSession?.let { recordingScoring = it() }
        plan(request)
    }

    /** The shell reads this once the session screen is gone. */
    fun consumeFollowUp(): FollowUp? = followUp.also { followUp = null }

    suspend fun retry() {
        when (val stage = stage) {
            is Stage.Failed -> when (stage.failure) {
                is Failure.Planning -> lastRequest?.let { plan(it) }
                is Failure.Commit -> {
                    this.stage = Stage.Committing
                    save()
                }
                is Failure.SessionLost -> Unit
            }
            else -> Unit
        }
    }

    fun startPart() {
        if (stage !is Stage.Opening) return
        isCountingFinishedPart = false
        stage = Stage.Running
    }

    /** The count is complete: one quiet cue, deliberately not the right-answer one, as some words may have been missed. */
    fun finishedPartCounted() {
        if ((stage as? Stage.Opening)?.opening?.finished == null) return
        haptics.selectionChanged()
        sounds.playCue(PART_DONE_CUE)
    }

    /** The count has played, was skipped or isn't shown (reduced motion, TalkBack): the screen rests on the next part. */
    fun endFinishedPartCount() {
        isCountingFinishedPart = false
    }

    /** Opens the current part, or starts it straight away when there is nothing to list. */
    private fun openPart(after: FinishedPart?) {
        val opening = currentPart?.let { PartOpening.of(it, after, steps, reviewWords) }
        if (opening == null) {
            stage = Stage.Running
            return
        }
        isCountingFinishedPart = after?.words?.isNotEmpty() == true
        if (after != null) sounds.prepareCues(listOf(PART_DONE_CUE))
        stage = Stage.Opening(opening)
    }

    private fun finishedPart(part: SessionPart): FinishedPart {
        if (part.kind == SessionPart.Kind.REVIEW) return FinishedPart(part.kind, reviewWords.map { it.lemma })
        val learned = steps.slice(part.range).filterIsInstance<PlanStep.Learn>()
        return FinishedPart(
            part.kind,
            words = learned.filter { it.id !in knownLearnIds && it.id in completedLearnIds }.map { it.card.word },
            knownCount = learned.count { it.id in knownLearnIds },
        )
    }

    /**
     * Practice Lab (iOS `startSandbox`): plays bundled tasks with the same views and rules as a session. Nothing is
     * planned, assessed or committed; the last step calls [onSandboxEnd].
     */
    fun startSandbox(tasks: List<PracticeTask>) {
        if (stage != Stage.Idle || tasks.isEmpty()) return
        isSandbox = true
        val plan = SessionPlan("sandbox", SessionMode.RANDOM_PRACTICE, tasks.map { PlanStep.Practice(TaskPhase.RANDOM_PRACTICE, it) })
        load(plan, "sandbox")
        stage = Stage.Running
        val steps = steps
        scope.launch { preloadAudio(steps) }
    }

    /** Nothing is written: words stay unlearned until a session commits. [followUp] is where the learner asked to go next. */
    fun close(followUp: FollowUp? = null) {
        audio.stop()
        recorder.cancel()
        steps = emptyList()
        reviewWords = emptyList()
        attempts = emptyMap()
        stepIndex = 0
        completedLearnIds = emptySet()
        knownChecks = emptyMap()
        skippedTaskIds = emptySet()
        knownLearnIds = emptySet()
        isCountingFinishedPart = false
        this.followUp = followUp
        sessionId = null
        commitBody = null
        isSaving = false
        isSaved = false
        saveOutcome = null
        celebratesEarly = false
        isSandbox = false
        // A chain left halfway has no results screen; its review must not show up under the next session.
        pendingReviewSummary = null
        resetStepState()
        stage = Stage.Idle
        sessionToken = UUID.randomUUID()
    }

    fun advance() {
        val step = currentStep
        if (stage != Stage.Running || step == null) return
        when (step) {
            is PlanStep.Learn -> completedLearnIds = completedLearnIds + step.id
            is PlanStep.Practice -> if (attempts[step.task.id]?.isFinished != true) return
        }
        moveForward()
    }

    /** "Continue" on the offered card: the word is learned from it, and the check is never answered. */
    fun declineKnownCheck() {
        val step = currentStep as? PlanStep.Practice ?: return
        if (stage != Stage.Running || step.phase != TaskPhase.KNOWN_CHECK) return
        val learnId = knownChecks[step.task.id]?.learnStepId ?: return
        skippedTaskIds = skippedTaskIds + step.task.id
        completedLearnIds = completedLearnIds + learnId
        moveForward()
    }

    /** "I know this word": no recall; the word goes out in `knownLearnSteps`, its card and own tasks are skipped. */
    fun markKnown() {
        val step = currentStep as? PlanStep.Practice ?: return
        if (stage != Stage.Running || step.phase != TaskPhase.KNOWN_CHECK) return
        val check = knownChecks[step.task.id] ?: return
        knownLearnIds = knownLearnIds + check.learnStepId
        skippedTaskIds = skippedTaskIds + step.task.id + check.skippableTaskIds
        moveForward()
    }

    private fun isSkipped(step: PlanStep): Boolean = when (step) {
        is PlanStep.Learn -> step.id in knownLearnIds || step.id in completedLearnIds
        is PlanStep.Practice -> step.task.id in skippedTaskIds
    }

    private val nextStepIndex: Int? get() = steps.indices.firstOrNull { it > stepIndex && !isSkipped(steps[it]) }

    /** Every step is done and only "Continue" is left: the session is being saved, or already is. */
    val isFullyAnswered: Boolean
        get() = stage == Stage.Running && !isSandbox && currentAttempt?.isFinished == true && nextStepIndex == null

    private fun moveForward() {
        audio.stop()
        resetStepState()
        val next = nextStepIndex
        when {
            next != null -> {
                val finished = currentPart
                stepIndex = next
                if (finished != null && currentPart != finished) openPart(after = finishedPart(finished))
            }
            isSandbox -> onSandboxEnd()
            else -> leaveLastStep()
        }
    }

    // Answers

    fun submitOption(id: Int) = score { it.submitOption(id) }
    fun submitText(text: String) = score { it.submitText(text) }
    fun submitTiles() = score { it.submitTiles() }
    fun submitRepair(edits: Map<Int, String>) = score { it.submitRepair(edits) }
    fun submitPair(leftId: Int, rightId: Int) = score { it.submitPair(leftId, rightId) }
    fun tapTile(id: Int) = update(click = true) { it.tapTile(id) }
    fun removeTile(id: Int) = update(click = true) { it.removeTile(id) }
    fun moveTile(id: Int, toIndex: Int) = update(click = true) { it.moveTile(id, toIndex) }
    fun useHint() = update { it.useHint() }
    fun reveal() = update { it.reveal() }
    fun tryAgain() {
        mutate { it.tryAgain() }
    }

    // Audio

    suspend fun playPromptAudio() {
        val attempt = currentAttempt ?: return
        val clip = (attempt.task.prompt as? TaskPrompt.Audio)?.clip ?: return
        val succeeded = audio.play(clip.url)
        attempts[attempt.task.id]?.let { stored ->
            attempts = attempts + (attempt.task.id to stored.copy().apply { recordAudioPlayback(succeeded) })
        }
        if (currentAttempt?.task?.id == attempt.task.id) audioFailed = !succeeded
    }

    fun playClip(clip: AudioClip) {
        scope.launch { audio.play(clip.url) }
    }

    // Recording

    suspend fun startRecording() {
        if (recording == RecordingStage.Recording || isStartingRecording || currentAttempt?.canRecordAgain != true) return
        isStartingRecording = true
        try {
            val taskId = currentAttempt?.task?.id
            audio.stop()
            if (!recorder.requestAccess()) {
                recording = RecordingStage.Blocked(UnavailableReason.MIC_DENIED)
                return
            }
            if (canTranscribe == null) canTranscribe = if (transcriptTarget != null) transcriber.requestAccess() else false
            if (mustScoreOnDevice && canTranscribe != true) {
                // Nothing could check the take; don't ask the learner to read for nothing.
                recording = RecordingStage.Blocked(UnavailableReason.ON_DEVICE_UNAVAILABLE)
                return
            }
            try {
                recorder.start()
                // The learner may have left the task meanwhile; don't leave the mic running behind them.
                if (currentAttempt?.task?.id != taskId) {
                    recorder.cancel()
                    return
                }
                recording = RecordingStage.Recording
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                recording = RecordingStage.Blocked(UnavailableReason.RECORDER_FAILED)
            }
        } finally {
            isStartingRecording = false
        }
    }

    fun inputLevel(): Double = if (recording == RecordingStage.Recording) recorder.inputLevel() else 0.0

    suspend fun stopRecording() {
        if (recording != RecordingStage.Recording) return
        val captured = recorder.stop()
        if (captured == null) {
            recording = RecordingStage.Blocked(UnavailableReason.RECORDER_FAILED)
            return
        }
        pendingAudio = captured
        val target = transcriptTarget
        when {
            canTranscribe == true && target != null -> assessOnDevice(target)
            mustScoreOnDevice -> recording = RecordingStage.Blocked(UnavailableReason.ON_DEVICE_UNAVAILABLE)
            else -> upload()
        }
    }

    /** The free tier, or Premium out of scoring minutes, outside the Lab: a take is checked on the device or not at all. */
    private val mustScoreOnDevice: Boolean get() = recordingScoring.neverUploads && !isSandbox

    /** A free learner's take: checked on the device, with no pronunciation score. Drives the Premium hint. */
    val isFreeSpeaking: Boolean get() = recordingScoring == RecordingScoring.OnDeviceOnly && !isSandbox

    /** Set while a Premium learner's scoring minutes are used up; its `resetsAt` is null when unknown. */
    val speechQuota: RecordingScoring.QuotaUsedUp?
        get() = if (isSandbox) null else recordingScoring as? RecordingScoring.QuotaUsedUp

    suspend fun retryUpload() = upload()

    /** Leaves a take's result for the mic. The take stays the one to commit until a new one replaces it. */
    fun retryRecording() {
        if (recording !is RecordingStage.Assessed || currentAttempt?.canRecordAgain != true) return
        recording = RecordingStage.Idle
    }

    /** Ends the task with the last assessment. An invalid one still counts as this task's attempt. */
    fun acceptRecording() {
        val receipt = latestReceiptId
        when {
            receipt != null -> mutate { it.finishRecording(receipt) }
            currentAttempt?.hasTranscripts == true -> mutate { it.finishTranscribed() }
            else -> {
                val reason = when (val stage = recording) {
                    is RecordingStage.Blocked -> stage.reason
                    RecordingStage.UploadFailed -> UnavailableReason.SPEECH_UNAVAILABLE
                    else -> UnavailableReason.SKIPPED
                }
                mutate { it.markRecordingUnavailable(reason) }
            }
        }
        advance()
    }

    /** The current take is checked by the device's transcript, not scored by the backend (no score to show). */
    val scoresOnDevice: Boolean get() = canTranscribe == true && transcriptTarget != null

    private val transcriptTarget: String?
        get() {
            if (recordingScoring == RecordingScoring.Backend) return null
            return (currentAttempt?.task?.body as? TaskBody.Recording)?.accepted?.firstOrNull()
        }

    private suspend fun assessOnDevice(target: String) {
        val audio = pendingAudio ?: return
        val taskId = currentAttempt?.task?.id ?: return
        recording = RecordingStage.Uploading
        val candidates = transcriber.transcribe(audio)
        if (currentAttempt?.task?.id != taskId) return
        val assessment = TranscriptMatcher.assess(candidates, target)
        mutate { it.recordTranscript(assessment.heard.orEmpty(), passed = assessment.passed == true) }
        recording = RecordingStage.Assessed(assessment)
        assessmentFeedback(assessment.passed == true)
    }

    /** Every way a take gets scored ends with the same cue as an answered task. */
    private fun assessmentFeedback(passed: Boolean) {
        if (passed) {
            haptics.success()
            sounds.playCorrect()
        } else {
            haptics.error()
            sounds.playWrong()
        }
    }

    private suspend fun upload() {
        val audio = pendingAudio ?: return
        val sessionId = sessionId ?: return
        val taskId = currentAttempt?.task?.id ?: return
        recording = RecordingStage.Uploading
        if (isSandbox) {
            // No speech scoring in the Lab; any take counts as a pass so the flow can be tried end to end.
            latestReceiptId = "sandbox"
            mutate { it.countAssessment(passed = true) }
            recording = RecordingStage.Assessed(RecordingAssessment("sandbox", "valid", passed = true))
            assessmentFeedback(true)
            return
        }
        try {
            val assessment = api.assessRecording(sessionId, taskId, audio)
            if (currentAttempt?.task?.id != taskId) return
            latestReceiptId = assessment.assessmentReceiptId
            mutate { it.countAssessment(passed = assessment.passed == true) }
            recording = RecordingStage.Assessed(assessment)
            assessmentFeedback(assessment.passed == true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (currentAttempt?.task?.id != taskId) return
            val failure = e.asApiError
            when {
                endsSession(failure) -> stage = Stage.Failed(Failure.SessionLost(sessionLostMessage))
                // Premium lapsed mid-session: score this and later takes on the device instead.
                failure.code == "PREMIUM_REQUIRED" -> fallBackToDevice(RecordingScoring.OnDeviceOnly, taskId)
                failure.code == "SPEECH_QUOTA_EXCEEDED" -> {
                    val allowance = SpeechAllowance.from(failure)
                    onSpeechQuotaUsedUp(allowance)
                    fallBackToDevice(RecordingScoring.QuotaUsedUp(allowance?.resetsAt), taskId)
                }
                failure.isRetryable || failure.code == "PAYLOAD_TOO_LARGE" -> recording = RecordingStage.UploadFailed
                else -> recording = RecordingStage.Blocked(UnavailableReason.ASSESSMENT_FAILED)
            }
        }
    }

    private suspend fun fallBackToDevice(scoring: RecordingScoring, taskId: String) {
        recordingScoring = scoring
        // A task whose earlier take has a receipt keeps it: its events can't mix receipts and transcripts.
        val onDeviceTarget = transcriptTarget
        if (latestReceiptId == null && onDeviceTarget != null && transcriber.requestAccess() &&
            currentAttempt?.task?.id == taskId
        ) {
            canTranscribe = true
            assessOnDevice(onDeviceTarget)
        } else {
            recording = RecordingStage.Blocked(UnavailableReason.ON_DEVICE_UNAVAILABLE)
        }
    }

    // Private

    /** Every clip the plan can play, fetched before the session starts; waits at most [AUDIO_PRELOAD_LIMIT_MS]. */
    private suspend fun preloadAudio(steps: List<PlanStep>) {
        val urls = steps.mapNotNull { step ->
            when (step) {
                is PlanStep.Learn -> step.card.audio?.url
                is PlanStep.Practice -> (step.task.prompt as? TaskPrompt.Audio)?.clip?.url
            }
        }
        if (urls.isEmpty()) return
        // Clips still loading after the limit keep going in the background.
        val download = scope.launch { audio.preload(urls) }
        withTimeoutOrNull(AUDIO_PRELOAD_LIMIT_MS) { download.join() }
    }

    private suspend fun plan(request: Request) {
        stage = Stage.Planning
        scopeEvents = null
        effort = null
        wordMilestone = null
        try {
            val plan = api.planSession(planRequest(request))
            if (stage != Stage.Planning) return
            newWords = plan.newWords
            val id = plan.sessionId
            if (id == null || plan.steps.isEmpty()) {
                stage = Stage.Empty
                return
            }
            val reviewWords = coroutineScope {
                val preloaded = async { preloadAudio(plan.steps) }
                val words = loadReviewWords(plan)
                preloaded.await()
                words
            }
            if (stage != Stage.Planning) return
            load(plan, id, reviewWords)
            openPart(after = null)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = e.asApiError
            if (stage != Stage.Planning) return
            // `checkpointChallenge` answers 404 when no challenge is open.
            stage = if (error.code == "NOT_FOUND") Stage.Empty else Stage.Failed(Failure.Planning(UserMessage.Api(error)))
        }
    }

    private val capabilities: PlanRequest.Capabilities
        get() = PlanRequest.Capabilities(audioPlayback = audio.canPlay, microphone = recorder.canRecord)

    private fun planRequest(request: Request): PlanRequest {
        val isDaily = request.mode == SessionMode.DAILY
        return PlanRequest(
            mode = request.mode,
            capabilities = capabilities,
            challengeId = request.challengeId,
            reviewOnly = if (isDaily && request.reviewOnly) true else null,
            knownCheck = if (isDaily && !request.reviewOnly) true else null,
            filter = request.filter,
        )
    }

    private fun load(plan: SessionPlan, id: String, reviewWords: List<ReviewWord> = emptyList()) {
        sessionId = id
        this.reviewWords = reviewWords
        steps = plan.steps
        stepIndex = 0
        completedLearnIds = emptySet()
        knownChecks = plan.knownChecks
        skippedTaskIds = emptySet()
        knownLearnIds = emptySet()
        commitBody = null
        isSaved = false
        attempts = plan.steps.filterIsInstance<PlanStep.Practice>().associate { it.task.id to TaskAttempt(it.task, it.phase) }
        resetStepState()
    }

    /**
     * The opening screen is only informational, so without the words the review starts straight away. A current backend
     * names the reviewed words with their topic; the library guess iOS keeps for an older backend arrives with the words
     * endpoint (step 7).
     */
    private fun loadReviewWords(plan: SessionPlan): List<ReviewWord> {
        if (plan.steps.none { it.isDueReview }) return emptyList()
        return plan.reviewWords.orEmpty().distinctBy { it.wordId }.map { ReviewWord(it.wordId, it.lemma, it.sourceTopic?.name) }
    }

    /**
     * Sends the session while the learner is still on its last answer, so the results are usually there by "Continue".
     * Nothing on screen changes until [leaveLastStep].
     */
    private fun startSaving() {
        if (isSaving || saveOutcome != null) return
        isSaving = true
        scope.launch { save() }
    }

    /** Sends the commit and keeps how it ended for whoever is waiting: the last step, the celebration or the saving screen. */
    private suspend fun save() {
        val token = sessionToken
        val sessionId = sessionId ?: return
        isSaving = true
        val outcome = commit(sessionId, token)
        // Closed meanwhile: the session is gone from the screen and nothing here may touch the next one.
        if (token != sessionToken) return
        isSaving = false
        saveOutcome = outcome
        if (stage == Stage.Committing || stage == Stage.Celebrating) showOutcome()
    }

    private suspend fun commit(sessionId: String, token: UUID): SaveOutcome {
        val response = try {
            val body = commitBody ?: makeCommitBody().encoded()
            commitBody = body
            api.commitSession(sessionId, body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val error = e.asApiError
            // Already committed with other data: the saved result is the one that stands.
            val saved = if (error.code == "SESSION_PAYLOAD_CONFLICT") savedResponse(sessionId) else null
            saved ?: return SaveOutcome.Failed(commitFailure(error))
        }
        if (token != sessionToken) return SaveOutcome.Ended(response.summary)
        isSaved = true
        record(response)
        val next = planNewWords() ?: return SaveOutcome.Ended(response.summary)
        return SaveOutcome.Continues(response.summary, next)
    }

    private suspend fun savedResponse(sessionId: String): CommitResponse? = try {
        api.commitStatus(sessionId).response
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    /**
     * "Continue" on the last step: the celebration at once, even if the commit hasn't answered yet. Only a review that
     * may go on to new words has to wait, since the celebration would be too early.
     */
    private fun leaveLastStep() {
        // A silent save that failed is sent again, with the same bytes.
        if ((saveOutcome as? SaveOutcome.Failed)?.failure is Failure.Commit) saveOutcome = null
        if (saveOutcome != null) return showOutcome()
        if (mayContinueToNewWords) {
            stage = Stage.Committing
        } else {
            celebratesEarly = true
            stage = Stage.Celebrating
            haptics.success()
        }
        startSaving()
    }

    private fun showOutcome() {
        val outcome = saveOutcome ?: return
        saveOutcome = null
        when (outcome) {
            is SaveOutcome.Ended -> finish(outcome.summary)
            is SaveOutcome.Continues -> {
                val id = outcome.plan.sessionId ?: return finish(outcome.summary)
                pendingReviewSummary = outcome.summary.review
                newWords = outcome.plan.newWords
                // Read before `load` clears the words that were reviewed.
                val review = currentPart?.let(::finishedPart) ?: FinishedPart(SessionPart.Kind.REVIEW)
                load(outcome.plan, id)
                openPart(after = review)
            }
            is SaveOutcome.Failed -> {
                // A retry that works celebrates from the start, with everything known.
                celebratesEarly = false
                stage = Stage.Failed(outcome.failure)
            }
        }
    }

    private fun makeCommitBody(): CommitBody {
        val results = steps.mapNotNull { step ->
            val task = (step as? PlanStep.Practice)?.task ?: return@mapNotNull null
            if (task.id in skippedTaskIds) null else attempts[task.id]?.result
        }
        val learnIds = steps.mapNotNull { (it as? PlanStep.Learn)?.id }
        val known = learnIds.filter { it in knownLearnIds }
        return CommitBody(
            learnStepsCompleted = learnIds.filter { it in completedLearnIds },
            knownLearnSteps = known.ifEmpty { null },
            taskResults = results,
        )
    }

    private fun commitFailure(error: ApiError): Failure = when {
        error.isRetryable -> Failure.Commit(UserMessage.Api(error))
        endsSession(error) || error.code == "SESSION_PAYLOAD_CONFLICT" -> Failure.SessionLost(sessionLostMessage)
        else -> Failure.SessionLost(UserMessage.Api(error))
    }

    private fun record(response: CommitResponse) {
        onCommitted()
        scopeEvents = response.scopeEvents
        wordMilestone = response.wordMilestone ?: wordMilestone
        val lp = response.lp ?: return
        effort = (effort ?: SessionEffort()).adding(lp, response.tier)
    }

    private fun finish(summary: CommitSummary) {
        // A daily chain: the review came with the first commit, the new words with this one.
        val merged = pendingReviewSummary?.let { summary.copy(review = it) } ?: summary
        pendingReviewSummary = null
        if (stage != Stage.Celebrating) haptics.success()
        stage = Stage.Finished(merged)
        onSessionFinished()
    }

    /**
     * A daily session goes straight from review to new words, even when the plan held only review. Only when the plan
     * held back nothing: any `withheldReason` means asking again would loop on the same answer.
     */
    private val mayContinueToNewWords: Boolean
        get() {
            val request = lastRequest ?: return false
            return request.mode == SessionMode.DAILY && !request.reviewOnly && newWords?.withheldReason == null &&
                steps.all { it.isDueReview }
        }

    /** The review is already saved; if this plan fails or is more review, the session just ends. */
    private suspend fun planNewWords(): SessionPlan? {
        val request = lastRequest
        if (request == null || !mayContinueToNewWords) return null
        val plan = try {
            api.planSession(planRequest(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        if (plan.sessionId == null || plan.steps.firstOrNull()?.isDueReview != false) return null
        // Not waited for: the part's opening screen gives the clips time, and a clip that isn't there yet loads when played.
        scope.launch { preloadAudio(plan.steps) }
        return plan
    }

    private fun resetStepState() {
        recording = RecordingStage.Idle
        pendingAudio = null
        latestReceiptId = null
        canTranscribe = null
        audioFailed = false
    }

    /** Applies [body] to a copy of the current attempt (so Compose sees the change) and stores it. */
    private fun <T> mutate(body: (TaskAttempt) -> T): T? {
        val id = currentAttempt?.task?.id ?: return null
        if (stage != Stage.Running) return null
        val copy = attempts[id]?.copy() ?: return null
        copy.elapsedMs = stepShownAt?.let { maxOf(now() - it, 0L).toInt() }
        val result = body(copy)
        attempts = attempts + (id to copy)
        if (isFullyAnswered) startSaving()
        return result
    }

    /** Feedback for picking an answer in a task view. Buttons outside the answer area stay silent. */
    fun answerPicked() {
        haptics.selectionChanged()
        sounds.playClick()
    }

    private fun update(click: Boolean = false, body: (TaskAttempt) -> Unit) {
        val before = currentAttempt?.events?.size
        mutate(body)
        if (currentAttempt?.events?.size == before) return
        if (click) answerPicked() else haptics.selectionChanged()
    }

    private fun score(body: (TaskAttempt) -> Boolean?) {
        when (mutate(body)) {
            true -> {
                haptics.success()
                sounds.playCorrect()
            }
            false -> {
                haptics.error()
                sounds.playWrong()
            }
            null -> Unit
        }
    }

    private val sessionLostMessage = UserMessage.Resource(R.string.this_session_is_no_longer_available_start_a_new)

    private companion object {
        const val PART_DONE_CUE = "part_done"
        /** The longest a session waits for its audio before showing the first step. */
        const val AUDIO_PRELOAD_LIMIT_MS = 6_000L

        fun endsSession(error: ApiError): Boolean =
            error.code in setOf("SESSION_STALE", "SESSION_EXPIRED", "SESSION_NOT_OWNED", "TASK_DATA_INVALID")
    }

    // Content reports (iOS PracticeSessionStore+ContentReport)

    /**
     * What the flag in the header reports right now; null where reporting is off (Practice Lab, checkpoint challenge).
     * Captured once when the sheet opens, so a later step never changes it.
     */
    val contentReportTarget: ContentReportTarget?
        get() {
            val sessionId = sessionId ?: return null
            if (isSandbox || lastRequest?.mode == SessionMode.CHECKPOINT_CHALLENGE) return null
            return when (val step = currentStep ?: return null) {
                is PlanStep.Learn -> learnReportTarget(sessionId, step.id, step.card)
                is PlanStep.Practice -> if (step.phase == TaskPhase.KNOWN_CHECK) {
                    // The check step shows its word's Learn card, so a report is about that card.
                    val learnId = knownChecks[step.task.id]?.learnStepId ?: return null
                    learnReportTarget(sessionId, learnId, knownCheckOffer ?: return null)
                } else {
                    val attempt = attempts[step.task.id]
                    val canAppeal = attempt?.canAppealAnswer ?: false
                    val isRecording = step.task.template == TaskTemplate.RECORDING
                    ContentReportTarget(
                        context = ContentReportTarget.Context.PracticeTask(sessionId, step.task.id, if (canAppeal) attempt?.reportExcerpt else null),
                        subtitle = step.task.question,
                        reasons = ContentReportTarget.taskReasons(canAppeal, hasAudio = isRecording || step.task.prompt?.isAudio == true),
                        isRecording = isRecording,
                    )
                }
            }
        }

    /** The flag is shown but off while recording or uploading: the sheet must never open over a live mic. */
    val canOpenContentReport: Boolean
        get() = recording != RecordingStage.Recording && recording != RecordingStage.Uploading

    private fun learnReportTarget(sessionId: String, learnStepId: String, card: LearnCard) = ContentReportTarget(
        context = ContentReportTarget.Context.LearnCard(sessionId, learnStepId),
        subtitle = card.word,
        reasons = ContentReportTarget.meaningReasons(
            hasDefinition = !card.definition.isNullOrEmpty(),
            hasExample = !card.examples.isNullOrEmpty(),
            hasAudio = card.audio != null,
        ),
    )
}
