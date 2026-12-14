package com.syll.features.main

import com.syll.network.WordDetail
import com.syll.network.WordStats
import com.syll.network.WordProgress
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.app.UserMessage
import com.syll.domain.AppLanguage
import com.syll.domain.CefrLevel
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import com.syll.domain.customwords.CustomWordAddition
import com.syll.domain.practice.RecordingScoring
import com.syll.features.plan.LearningPlanStore
import com.syll.network.LearnHome
import com.syll.network.LearningScope
import com.syll.network.NewWordOverrideMode
import com.syll.network.PremiumPlan
import com.syll.network.SettingsUpdate
import com.syll.network.SpeechAllowance
import com.syll.network.UserProfile
import com.syll.network.UserSettings
import com.syll.network.VocabApi
import com.syll.network.asApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.util.TimeZone

/**
 * iOS `LearnerStore`: the signed-in learner's server state: profile, plan, Premium and Home figures. Words and the
 * Journey arrive with My Words (step 7); checkpoint challenges with Challenge (Phase 2).
 */
class LearnerStore(
    private val api: VocabApi,
    private val plan: LearningPlanStore,
    /** The app's interface language (iOS `AppLanguage.active`). */
    private val language: () -> AppLanguage,
    private val timeZone: () -> String = { TimeZone.getDefault().id },
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Ready : Phase
        data class Failed(val message: UserMessage) : Phase
    }

    var phase by mutableStateOf<Phase>(Phase.Loading)
        private set
    var profile by mutableStateOf<UserProfile?>(null)
        private set
    var home by mutableStateOf<LearnHome?>(null)
        private set
    private var homeLoadFailed by mutableStateOf(false)
    /** The first answer is still on its way. False once it failed, so a lesson can start without the figures. */
    val isLoadingHome: Boolean get() = home == null && !homeLoadFailed
    /** The review-load choice shows at most once per launch, whatever the server says. */
    var hasShownReviewChoice by mutableStateOf(false)

    // My Words

    /** The pages loaded so far for [wordsQuery], not the whole library. */
    var words by mutableStateOf<List<WordProgress>>(emptyList())
        private set
    var wordStats by mutableStateOf<WordStats?>(null)
        private set
    var wordsQuery by mutableStateOf("")
        private set
    var hasMoreWords by mutableStateOf(false)
        private set
    var isSearchingWords by mutableStateOf(false)
        private set
    var isLoadingMoreWords by mutableStateOf(false)
        private set
    var wordsError by mutableStateOf<UserMessage?>(null)
        private set
    /** Bumped by every new load, so an answer for an older query or a reset is ignored. */
    private var wordsGeneration = 0
        private set

    /**
     * Runs after sign-in. `GET /me` decides between onboarding and Home, so the route stays on the loading screen
     * until it answers.
     */
    suspend fun load() {
        phase = Phase.Loading
        try {
            val profile = api.profile()
            this.profile = profile
            // Read before `adopt`, which stores the defaults when this device has no plan yet.
            val localWeeklyGoal = plan.preferences?.weeklySessionGoal
            syncDeviceSettings(profile.settings, localWeeklyGoal)
            val scope = profile.scope
            if (scope != null && profile.hasFinishedOnboarding) {
                TopicCatalog.update(api.catalog().map { it.toEntry() })
                plan.adopt(scope, profile.settings)
            } else {
                plan.resetOnboarding()
            }
            phase = Phase.Ready
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            phase = Phase.Failed(UserMessage.Api(e.asApiError))
        }
    }

    /**
     * Runs whenever the main shell appears, so also after onboarding and every session. Non-fatal: Home keeps what it
     * has if a refresh fails. The profile is included because onboarding saves the level and scope after [load].
     */
    suspend fun refresh() = coroutineScope {
        val profile = async { reloadProfile() }
        val home = async { runCatchingApi { api.learnHome() } }
        // Topic progress ("45/120", "Finished") moves with every session.
        val catalog = async { runCatchingApi { api.catalog() } }
        val stats = async { runCatchingApi { api.wordStats() } }
        val library = async { loadWords(wordsQuery) }
        val loadedHome = home.await()
        if (loadedHome != null) this@LearnerStore.home = loadedHome else homeLoadFailed = true
        stats.await()?.let { wordStats = it }
        library.await()
        catalog.await()?.let { list -> TopicCatalog.update(list.map { it.toEntry() }) }
        profile.await()
    }

    /** Scope and goal go to the server first, so a failed save leaves the local plan unchanged. */
    suspend fun savePlan(preferences: LearningPreferences) {
        api.updateScope(LearningScope.of(preferences))
        val current = profile?.settings
        var update = SettingsUpdate.sessionSize(preferences)
        // Sent only when changed, so a backend without the field never sees it.
        if (preferences.reviewsPerSession != current?.reviewsPerSession) {
            update = update.copy(sendsReviewsPerSession = true, reviewsPerSession = preferences.reviewsPerSession)
        }
        if (preferences.dailySpeaking != (current?.dailySpeaking ?: false)) {
            update = update.copy(dailySpeaking = preferences.dailySpeaking)
        }
        if (preferences.expandKnownWords != (current?.expandKnownWords ?: true)) {
            update = update.copy(expandKnownWords = preferences.expandKnownWords)
        }
        api.updateSettings(update)
        plan.save(preferences)
        // Home's review count (`dueCap`) follows both numbers.
        reloadProfile()
        refreshHome()
    }

    /** The level goes to the server first; the profile is re-read so Profile shows what the server kept. */
    suspend fun updateLevel(level: CefrLevel) {
        api.updateLevels(level)
        reloadProfile()
    }

    /** Saved straight from the Profile switch; applies from the next planned session. */
    suspend fun setDailySpeaking(enabled: Boolean) {
        api.updateSettings(SettingsUpdate(dailySpeaking = enabled))
        plan.save(plan.current.copy(dailySpeaking = enabled))
        reloadProfile()
    }

    /**
     * The server holds the language of the catalog and of the words' meanings (both follow the app's), and scheduled
     * reminders hold their text. A failed save is retried by the next [load], which compares both locales.
     */
    suspend fun languageDidChange() {
        plan.rescheduleReminders()
        val locale = language().uiLocale
        runCatchingApi { api.updateSettings(SettingsUpdate(explanationLocale = locale, uiLocale = locale)) }
        refresh()
    }

    /** Whether Home should offer the review-load choice now. The caller also keeps it out of a session. */
    val shouldOfferReviewChoice: Boolean
        get() = !hasShownReviewChoice && home?.reviewLoad?.promptChoice == true

    /** Any choice, including dismissing, counts as seen here and on the learner's other devices. */
    suspend fun acknowledgeReviewChoice() {
        hasShownReviewChoice = true
        val backlog = home?.reviewLoad?.backlog ?: return
        runCatchingApi { api.acknowledgeReviewLoad(backlog) }
        refreshHome()
    }

    /** Lowers new words for now. [NewWordOverrideMode.UNTIL_DATE] ends with the learner's Sunday. */
    suspend fun setNewWordOverride(value: Int, mode: NewWordOverrideMode) {
        api.setNewWordOverride(value, mode)
        refreshHome()
    }

    suspend fun clearNewWordOverride() {
        api.clearNewWordOverride()
        refreshHome()
    }

    /**
     * "Learn this meaning": the next Daily teaches it as a new meaning, first in line and free of the free-plan
     * allowance. Safe to repeat (the server answers `added: false`).
     */
    suspend fun learnMeaning(meaningId: String) {
        api.addCustomWord(CustomWordAddition.meaning(meaningId))
        refreshHome()
    }

    suspend fun setExpandKnownWords(enabled: Boolean) {
        api.updateSettings(SettingsUpdate(expandKnownWords = enabled))
        plan.save(plan.current.copy(expandKnownWords = enabled))
        coroutineScope {
            launch { reloadProfile() }
            launch { refreshHome() }
        }
    }

    suspend fun setAutoBalance(enabled: Boolean) {
        api.updateSettings(SettingsUpdate(autoBalanceNewWords = enabled))
        coroutineScope {
            launch { reloadProfile() }
            launch { refreshHome() }
        }
    }

    /** The active collection is always reviewed; the server rejects pausing it. */
    suspend fun setReviewPaused(paused: Boolean, collectionId: String) {
        api.setReviewPaused(collectionId, paused)
        coroutineScope {
            launch { reloadProfile() }
            launch { refreshHome() }
        }
    }

    fun isReviewPaused(collectionId: String): Boolean = profile?.reviewPauses?.any { it.collectionId == collectionId } ?: false

    // Premium (FRONTEND_FLOW §16)

    /** Null while nothing limits the learner: Premium, freemium off on the server, or an older backend. */
    val freeLimits: PremiumPlan.Limits? get() = profile?.plan?.limits
    val isPremium: Boolean get() = profile?.plan?.isPremium == true
    /** Premium can be bought: the server runs freemium, or the learner already has it (to manage it). */
    val offersPremium: Boolean get() = profile?.features?.freemiumEnabled == true || isPremium
    val canRedeem: Boolean get() = profile?.features?.redeemEnabled == true
    /** The plans the paywall lists, in the server's order. */
    val paywallProductIds: List<String> get() = profile?.features?.playStorePaywall ?: com.syll.domain.premium.PremiumProduct.paywall
    /** The limit offer while it lasts and the free plan still limits the learner. */
    fun openLimitOffer(now: java.time.Instant = java.time.Instant.now()): com.syll.network.LimitOffer? {
        val offer = profile?.limitOffer ?: return null
        return offer.takeIf { freeLimits != null && it.isOpen(now) }
    }
    /**
     * iOS `accountToken`: the Play purchase's `obfuscatedAccountId`, so the backend's Play notifications find this
     * account.
     */
    val accountId: String? get() = profile?.id

    /** Applies the plan a purchase, restore or redeem answered with, then re-reads what it unlocks. */
    suspend fun adoptPlan(premium: PremiumPlan) {
        profile = profile?.copy(plan = premium)
        coroutineScope {
            launch { reloadProfile() }
            launch { refreshHome() }
        }
    }

    suspend fun redeem(code: String) {
        adoptPlan(api.redeem(code))
    }
    /** Free learners are scored on the device; Premium by the backend until its scoring minutes run out. */
    fun recordingScoring(now: java.time.Instant = java.time.Instant.now()): RecordingScoring {
        if (freeLimits != null) return RecordingScoring.OnDeviceOnly
        val allowance = profile?.speechAllowance
        if (allowance == null || !allowance.isUsedUp(now)) return RecordingScoring.Backend
        return RecordingScoring.QuotaUsedUp(allowance.resetsAt)
    }

    /** A `429 SPEECH_QUOTA_EXCEEDED` mid-session: the next session starts on the device without asking again. */
    fun markSpeechQuotaUsedUp(allowance: SpeechAllowance?) {
        val current = profile ?: return
        profile = current.copy(speechAllowance = allowance ?: current.speechAllowance?.usedUp())
    }

    /** The collection a limited learner is kept on: the backend answers `FREE_COLLECTION_LOCKED` to any other. */
    fun lockedCollectionId(saved: String): String? = if (freeLimits == null) null else saved

    private suspend fun refreshHome() {
        runCatchingApi { api.learnHome() }?.let { home = it }
    }

    suspend fun reloadProfile() {
        runCatchingApi { api.profile() }?.let { profile = it }
    }

    /**
     * Replaces the list with the first page for [query]. A failed reload keeps what is on screen, but a failed new
     * search clears it: those rows don't answer the new query.
     */
    suspend fun loadWords(query: String) {
        val generation = ++wordsGeneration
        val isNewQuery = query != wordsQuery
        wordsQuery = query
        isSearchingWords = true
        isLoadingMoreWords = false
        wordsError = null
        try {
            val page = api.words(WORDS_PAGE_SIZE, 0, query)
            if (generation != wordsGeneration) return
            words = page
            hasMoreWords = page.size == WORDS_PAGE_SIZE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != wordsGeneration) return
            if (isNewQuery) {
                words = emptyList()
                hasMoreWords = false
            }
            wordsError = UserMessage.Api(e.asApiError)
        } finally {
            if (generation == wordsGeneration) isSearchingWords = false
        }
    }

    /** Appends the next page, if there is one and nothing is loading already. */
    suspend fun loadMoreWords() {
        if (!hasMoreWords || isLoadingMoreWords || isSearchingWords) return
        val generation = wordsGeneration
        isLoadingMoreWords = true
        wordsError = null
        try {
            val page = api.words(WORDS_PAGE_SIZE, words.size, wordsQuery)
            if (generation != wordsGeneration) return
            // Learning a word between pages shifts the offsets, so a word can come back twice.
            val known = words.map { it.id }.toSet()
            words = words + page.filter { it.id !in known }
            hasMoreWords = page.size == WORDS_PAGE_SIZE
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (generation != wordsGeneration) return
            wordsError = UserMessage.Api(e.asApiError)
        } finally {
            if (generation == wordsGeneration) isLoadingMoreWords = false
        }
    }

    /** Skill states are only read when a word is opened. */
    suspend fun wordDetail(id: String): WordDetail = api.wordDetail(id)

    fun reset() {
        phase = Phase.Loading
        profile = null
        home = null
        homeLoadFailed = false
        hasShownReviewChoice = false
        wordsGeneration += 1
        words = emptyList()
        wordStats = null
        wordsQuery = ""
        hasMoreWords = false
        isSearchingWords = false
        isLoadingMoreWords = false
        wordsError = null
    }

    /**
     * `timeZone` defines the learner's "day" for the daily goal; `uiLocale` localizes the catalog and the
     * task questions, `explanationLocale` the meanings; both are the app's language. The learning days only live on
     * the device, so their count goes up here too. A device without a saved plan sends nothing.
     */
    private suspend fun syncDeviceSettings(settings: UserSettings, weeklySessionGoal: Int?) {
        val timeZone = timeZone()
        val uiLocale = language().uiLocale
        val goal = weeklySessionGoal?.takeIf { settings.weeklySessionGoal != it }
        val hasSameLocales = settings.uiLocale == uiLocale && settings.explanationLocale == uiLocale
        if (settings.timeZone == timeZone && hasSameLocales && goal == null) return
        runCatchingApi {
            api.updateSettings(SettingsUpdate(explanationLocale = uiLocale, uiLocale = uiLocale, timeZone = timeZone, weeklySessionGoal = goal))
        }
    }

    /** iOS `try?`: a failure is dropped, cancellation still propagates. */
    private suspend fun <T> runCatchingApi(work: suspend () -> T): T? = try {
        work()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    companion object {
        const val WORDS_PAGE_SIZE = 50
    }
}
