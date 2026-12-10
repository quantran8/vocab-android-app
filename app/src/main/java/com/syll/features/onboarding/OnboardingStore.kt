package com.syll.features.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.app.UserMessage
import com.syll.domain.CefrLevel
import com.syll.domain.AppLanguage
import com.syll.domain.TopicCatalog
import com.syll.features.plan.LearningPlanStore
import com.syll.features.plan.PendingOnboarding
import com.syll.network.ApiError
import com.syll.network.LearningScope
import com.syll.network.PlacementResult
import com.syll.network.SettingsUpdate
import com.syll.network.VocabApi
import com.syll.network.asApiError
import com.syll.platform.FeedbackProviding
import kotlinx.coroutines.CancellationException

/** iOS `OnboardingStore`. */
class OnboardingStore(
    private val plan: LearningPlanStore,
    private val api: VocabApi,
    val haptics: FeedbackProviding,
    /** The display language, whose `uiLocale` localizes the public catalog. */
    private val language: () -> AppLanguage = { AppLanguage.ENGLISH },
) {
    /** [ACCOUNT] follows Ready for a learner not signed in yet, and is skipped otherwise (FRONTEND_FLOW §3.1). */
    enum class Step { WELCOME, COLLECTION, LEVEL, PLACEMENT, TOPICS, ROUTINE, READY, ACCOUNT }

    var step by mutableStateOf(Step.WELCOME)
        private set
    /** Which way the last step change went, so the slide can follow it. */
    var isMovingBack = false
        private set
    /** Resumes from the last saved choices if the learner quit before finishing. */
    var draft by mutableStateOf(plan.current)
    var level by mutableStateOf<CefrLevel?>(null)
        private set
    /** The public catalog is loading or failed; the collection step shows a skeleton or a retry. */
    var isLoadingCatalog by mutableStateOf(false)
        private set
    var catalogFailed by mutableStateOf(false)
        private set
    /** The backend's collections are in (the bundled ones carry other ids, so they can't be chosen). */
    private var hasLoadedCatalog by mutableStateOf(false)
    /** Words in the topics chosen, counted once each by the server; null until it answers (or when it can't). */
    var chosenWordCount by mutableStateOf<Int?>(null)
        private set
    /** Welcome's "I already have an account": the log-in screen replaces onboarding until it goes back. */
    var isSigningIn by mutableStateOf(false)
        private set
    /** A request is in flight; the step's action stays disabled until it answers. */
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<UserMessage?>(null)
        private set

    init {
        resumePending()
    }

    val isCatalogReady: Boolean get() = hasLoadedCatalog && TopicCatalog.collections.isNotEmpty()
    val canContinueFromCollection: Boolean get() = isCatalogReady && draft.collection != null
    /** The chosen collection is divided by level: a level question follows, never a topic one. */
    val asksLevel: Boolean get() = draft.isByLevel
    val canContinueFromLevel: Boolean get() = level != null && !isSaving
    val canContinueFromTopics: Boolean get() = draft.topicIds.isNotEmpty()

    private fun go(next: Step) {
        isMovingBack = next.ordinal < step.ordinal
        step = next
    }

    // Navigation

    /** The collection step loads the catalog when it appears ([loadCatalog]). */
    fun begin() = go(Step.COLLECTION)

    /**
     * Asks for the distinct words of the chosen topics, so the total never double-counts a shared word.
     * A cancelled or failed answer leaves the client's own sum on screen.
     */
    suspend fun refreshWordCount() {
        val ids = draft.topicIds.sorted()
        chosenWordCount = null
        if (ids.isEmpty() || draft.hasAllTopics) return
        val collectionId = draft.collectionId
        val count = try {
            api.publicWordCount(collectionId, ids, language().uiLocale)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        // The learner may have chosen again while this was in flight.
        if (draft.collectionId == collectionId && draft.topicIds.sorted() == ids) chosenWordCount = count
    }

    fun openSignIn() {
        isSigningIn = true
    }

    fun closeSignIn() {
        isSigningIn = false
    }

    /** A new account may be finishing onboarding that a previous account left half done. */
    fun reset() {
        plan.savePending(null)
        go(Step.WELCOME)
        isSigningIn = false
        level = null
        errorMessage = null
        draft = plan.current
    }

    /** Choices made before signing up wait at the account step, across launches and email confirmation. */
    private fun resumePending() {
        val pending = plan.pendingOnboarding ?: return
        level = pending.level
        draft = pending.preferences
        step = Step.ACCOUNT
    }

    fun back() {
        when {
            // Topics and level are alternatives after the collection; the routine follows whichever was asked.
            step == Step.TOPICS -> go(Step.COLLECTION)
            step == Step.ROUTINE -> go(if (asksLevel) Step.LEVEL else Step.TOPICS)
            // Resumed after a relaunch, the catalog isn't loaded; the collection step loads it.
            step == Step.ACCOUNT && draft.collection == null -> go(Step.COLLECTION)
            else -> Step.entries.getOrNull(step.ordinal - 1)?.let(::go)
        }
    }

    fun openPlacementTest() {
        if (isSaving) return
        errorMessage = null
        go(Step.PLACEMENT)
    }

    suspend fun acceptPlacement(result: PlacementResult) {
        adoptPlacement(result)
        continueToRoutine()
    }

    /** Back to the level list: the test had no content or failed, or the learner disagrees with its result. */
    fun chooseLevelByHand(after: PlacementResult?) {
        after?.let(::adoptPlacement)
        errorMessage = null
        go(Step.LEVEL)
    }

    private fun adoptPlacement(result: PlacementResult) {
        level = result.proficiencyLevel
    }

    /** Loads the catalog from the public route, which works with or without an account. Nothing is saved yet. */
    suspend fun loadCatalog() {
        if (isLoadingCatalog) return
        isLoadingCatalog = true
        catalogFailed = false
        try {
            val catalog = api.publicCatalog(language().uiLocale)
            if (catalog.collections.isEmpty()) throw ApiError.InvalidResponse
            TopicCatalog.update(catalog.collections.map { it.toEntry() })
            hasLoadedCatalog = true
            // The first collection (the one divided by level, when there is one) starts chosen.
            if (draft.collection == null) {
                val first = TopicCatalog.collections.firstOrNull { it.isByLevel } ?: TopicCatalog.collections.first()
                draft = draft.selectCollection(first.id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            catalogFailed = true
            errorMessage = UserMessage.Api(e.asApiError)
        } finally {
            isLoadingCatalog = false
        }
    }

    /** Collection → level (by-level collections) or topics (by-topic ones). */
    fun continueFromCollection() {
        if (!canContinueFromCollection) return
        errorMessage = null
        go(if (asksLevel) Step.LEVEL else Step.TOPICS)
    }

    fun continueFromLevel() {
        if (canContinueFromLevel) continueToRoutine()
    }

    fun continueToRoutine() {
        if (!canContinueFromTopics) return
        errorMessage = null
        go(Step.ROUTINE)
    }

    /** Keeps the choices on the device and shows the summary. Signed in already, the plan is sent first. */
    suspend fun createFlow(isSignedIn: Boolean) {
        if (!draft.isComplete || (asksLevel && level == null)) return
        plan.savePending(PendingOnboarding(if (asksLevel) level else null, draft))
        if (isSignedIn) {
            if (submitPlan()) go(Step.READY)
        } else {
            errorMessage = null
            go(Step.READY)
        }
    }

    /** Ready's action without an account: the plan waits for one. */
    fun continueToAccount() {
        errorMessage = null
        go(Step.ACCOUNT)
    }

    /** Sends level, scope and settings in that order, then saves the choices and schedules reminders. */
    suspend fun submitPlan(): Boolean {
        val draft = draft
        if (!draft.isComplete || (draft.isByLevel && this.level == null)) return false
        // A topic-organised collection has no level to send.
        val level = if (draft.isByLevel) this.level else null
        var sent = false
        save {
            level?.let { api.updateLevels(it) }
            api.updateScope(LearningScope.of(draft))
            var settings = SettingsUpdate.sessionSize(draft)
            // Left out while it follows the new-word goal, so a backend without the field never sees it.
            draft.reviewsPerSession?.let { settings = settings.copy(sendsReviewsPerSession = true, reviewsPerSession = it) }
            // Off is the backend's default, so it is only sent once the learner opts in.
            if (draft.dailySpeaking) settings = settings.copy(dailySpeaking = true)
            api.updateSettings(settings)
            // After a relaunch the catalog isn't loaded, and the summary names the collection.
            if (draft.collection == null) {
                try {
                    TopicCatalog.update(api.catalog().map { it.toEntry() })
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Only the summary's collection row is missing.
                }
            }
            plan.save(draft)
            plan.savePending(null)
            haptics.success()
            sent = true
        }
        return sent
    }

    fun finish() {
        plan.completeOnboarding()
    }

    private suspend fun save(work: suspend () -> Unit) {
        if (isSaving) return
        isSaving = true
        errorMessage = null
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorMessage = UserMessage.Api(e.asApiError)
        } finally {
            isSaving = false
        }
    }

    // Intents

    fun selectLevel(level: CefrLevel) {
        if (level == this.level) return
        this.level = level
        haptics.selectionChanged()
    }

    fun selectCollection(id: String) {
        if (id == draft.collectionId) return
        draft = draft.selectCollection(id)
        haptics.selectionChanged()
    }

    fun toggleTopic(id: String) {
        draft = draft.toggleTopic(id)
        haptics.selectionChanged()
    }

    fun toggleAllTopics() {
        draft = draft.toggleAllTopics()
        haptics.selectionChanged()
    }

    fun toggleDay(weekday: Int) {
        draft = draft.toggleDay(weekday)
        haptics.selectionChanged()
    }

    fun toggleEveryDay() {
        draft = draft.toggleEveryDay()
        haptics.selectionChanged()
    }

    fun selectSessionMinutes(minutes: Int) {
        if (draft.sessionMinutes == minutes) return
        draft = draft.copy(sessionMinutes = minutes)
        haptics.selectionChanged()
    }

    fun adjustWordsPerDay(amount: Int) {
        val before = draft.wordsPerDay
        draft = draft.adjustWordsPerDay(amount)
        if (draft.wordsPerDay != before) haptics.selectionChanged()
    }
}
