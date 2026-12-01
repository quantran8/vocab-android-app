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
    enum class Step { WELCOME, LEVEL, PLACEMENT, COLLECTION, TOPICS, ROUTINE, READY, ACCOUNT }

    var step by mutableStateOf(Step.WELCOME)
        private set
    /** Which way the last step change went, so the slide can follow it. */
    var isMovingBack = false
        private set
    /** Resumes from the last saved choices if the learner quit before finishing. */
    var draft by mutableStateOf(plan.current)
    var level by mutableStateOf<CefrLevel?>(null)
        private set
    /** The free plan's topic cap from the public catalog, for a learner without an account yet. */
    var freeMaxTopics by mutableStateOf<Int?>(null)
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

    val canContinueFromCollection: Boolean get() = draft.collection != null
    val canContinueFromTopics: Boolean get() = draft.topicIds.isNotEmpty()

    private fun go(next: Step) {
        isMovingBack = next.ordinal < step.ordinal
        step = next
    }

    // Navigation

    fun begin() = go(Step.LEVEL)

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
        freeMaxTopics = null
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
        // The placement test is a detour off the level step, not a stop on the way back.
        if (step == Step.COLLECTION) {
            go(Step.LEVEL)
            return
        }
        // Resumed after a relaunch, the catalog isn't loaded; the level step's Continue loads it.
        if (step == Step.ACCOUNT && draft.collection == null) {
            go(Step.LEVEL)
            return
        }
        Step.entries.getOrNull(step.ordinal - 1)?.let(::go)
    }

    fun openPlacementTest() {
        if (isSaving) return
        errorMessage = null
        go(Step.PLACEMENT)
    }

    suspend fun acceptPlacement(result: PlacementResult) {
        adoptPlacement(result)
        continueToCollection()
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
    suspend fun continueToCollection() {
        if (level == null) return
        save {
            val catalog = api.publicCatalog(language().uiLocale)
            if (catalog.collections.isEmpty()) throw ApiError.InvalidResponse
            TopicCatalog.update(catalog.collections.map { it.toEntry() })
            freeMaxTopics = catalog.freeLimits?.maxTopics
            if (draft.collection == null) {
                TopicCatalog.collections.firstOrNull()?.let { first ->
                    draft = draft.copy(collectionId = first.id, topicIds = emptySet())
                }
            }
            go(Step.COLLECTION)
        }
    }

    fun continueToTopics() {
        if (canContinueFromCollection) go(Step.TOPICS)
    }

    fun continueToRoutine() {
        if (!canContinueFromTopics) return
        errorMessage = null
        go(Step.ROUTINE)
    }

    /** Keeps the choices on the device and shows the summary. Signed in already, the plan is sent first. */
    suspend fun createFlow(isSignedIn: Boolean) {
        val level = level ?: return
        if (!draft.isComplete) return
        plan.savePending(PendingOnboarding(level, draft))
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
        val level = level ?: return false
        val draft = draft
        if (!draft.isComplete) return false
        var sent = false
        save {
            api.updateLevels(level)
            try {
                api.updateScope(LearningScope(draft.collectionId, draft.topicIds.toList()))
            } catch (e: ApiError.Server) {
                // The cap changed between choosing and sending: the topics need choosing again.
                if (e.code == "FREE_TOPIC_LIMIT") go(Step.TOPICS)
                throw e
            }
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

    /** False when the free plan's [limit] stopped the topic being added. */
    fun toggleTopic(id: String, limit: Int? = null): Boolean {
        val next = draft.toggleTopic(id, limit) ?: return false
        draft = next
        haptics.selectionChanged()
        return true
    }

    fun toggleAllTopics(limit: Int? = null) {
        draft = draft.toggleAllTopics(limit)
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
