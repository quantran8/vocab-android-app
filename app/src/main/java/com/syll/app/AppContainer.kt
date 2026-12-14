package com.syll.app

import com.syll.platform.AlarmReminderScheduler
import com.syll.platform.NotificationPermission
import com.syll.platform.SpeechPlayer
import com.syll.platform.SilentSoundEffects
import com.syll.platform.SoundEffectsPlaying
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import com.syll.BuildConfig
import com.syll.data.KeystoreTokenStore
import com.syll.data.SharedPreferencesKeyValueStore
import com.syll.features.auth.AuthStore
import com.syll.features.settings.AppSettingsStore
import com.syll.network.ApiClient
import com.syll.network.LiveVocabApi
import com.syll.network.VocabApi
import com.syll.features.main.LearnerStore
import com.syll.features.onboarding.OnboardingStore
import com.syll.features.placement.PlacementTestStore
import com.syll.features.practice.PracticeSessionStore
import com.syll.features.challenge.ChallengeMapStore
import com.syll.features.challenge.ChallengeRunStore
import com.syll.features.journey.LearningJourneyStore
import com.syll.features.yearreview.YearReviewStore
import com.syll.features.ranking.RankingStore
import com.syll.features.report.ContentReportStore
import com.syll.features.customwords.CustomWordStore
import com.syll.features.lab.TemplateSandboxStore
import com.syll.domain.practice.LabLibrary
import com.syll.platform.AudioClipPlayer
import com.syll.platform.MicrophonePermission
import com.syll.platform.OnDeviceSpeechTranscriber
import com.syll.platform.SoundEffects
import com.syll.platform.VoiceRecorder
import com.syll.features.plan.CatalogState
import com.syll.features.plan.KeyValuePreferencesStore
import com.syll.features.plan.LearningPlanStore
import com.syll.platform.FeedbackProviding
import com.syll.platform.SettingsAwareFeedback
import com.syll.platform.SettingsAwareSoundEffects
import com.syll.platform.VibratorFeedback
import com.syll.features.ads.AdMobInterstitials
import com.syll.features.ads.AdMobRewardedAds
import com.syll.features.dailychallenge.DailyChallengeStore
import com.syll.features.dailychallenge.LabPuzzleSource
import com.syll.features.dailychallenge.LivePuzzleSource
import com.syll.domain.dailychallenge.DailyChallengeLibrary
import com.syll.domain.dailychallenge.PuzzleSet
import kotlinx.coroutines.launch
import com.syll.features.ads.AdStore
import com.syll.features.premium.LivePlayBilling
import com.syll.features.premium.PurchaseStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.withContext

/**
 * iOS `VocabFlowApp.init`: builds every store once, for the whole process, and wires them together.
 * Views read them through the `Local…` composition locals below (iOS `@Environment(StoreType.self)`).
 *
 * Previews and UI tests build stores with test doubles instead (in-memory storage, offline API), like the iOS
 * `#Preview` in `AppRootView`.
 */
class AppContainer(context: Context) {
    val apiClient = ApiClient(baseUrl = BuildConfig.API_URL, tokens = KeystoreTokenStore(context))
    private val storage = SharedPreferencesKeyValueStore(context)
    val settings = AppSettingsStore(
        storage,
        SettingsAwareFeedback(VibratorFeedback(context)),
        SettingsAwareSoundEffects(SoundEffects(context)),
    )
    private val haptics: FeedbackProviding = settings.feedback
    /** The app's own scope for work that outlives a screen (iOS unstructured `Task`s). Main thread. */
    val appScope = MainScope()
    val api: VocabApi = LiveVocabApi(apiClient)
    val auth = AuthStore(api, storage)
    /** Attached by `MainActivity`, which hosts the system permission dialogs. */
    val notifications = NotificationPermission(context, storage)
    val plan = LearningPlanStore(KeyValuePreferencesStore(storage), AlarmReminderScheduler(context, notifications, appScope))
    val learner = LearnerStore(api, plan, language = { settings.language })
    val onboarding = OnboardingStore(plan, api, haptics, language = { settings.language })
    val placement = PlacementTestStore(api, haptics, appScope, language = { settings.language })
    /** Attached by `MainActivity`, which hosts the system permission dialog. */
    val microphone = MicrophonePermission(context, storage)
    val sounds: SoundEffectsPlaying = settings.sounds
    val speech = SpeechPlayer(context)
    val practice = PracticeSessionStore(
        api, AudioClipPlayer(context), VoiceRecorder(microphone), haptics, appScope,
        sounds = sounds,
        transcriber = OnDeviceSpeechTranscriber(context, microphone),
    )
    val challengeMap = ChallengeMapStore(api)
    val challengeRun = ChallengeRunStore(api, haptics, appScope, storage = storage)
    val ranking = RankingStore(api)
    val journey = LearningJourneyStore(api)
    val yearReview = YearReviewStore(api)
    val contentReports = ContentReportStore(api)
    val customWords = CustomWordStore(api, AudioClipPlayer(context), appScope)
    /** The Practice Lab plays bundled tasks on its own session store, on the offline API: nothing reaches the backend. */
    val lab = TemplateSandboxStore(
        loadTemplates = {
            val text = context.assets.open("practice_lab.json").bufferedReader().use { it.readText() }
            LabLibrary.decode(com.syll.network.ApiJson, text).also { it.validate() }.templates
        },
        session = PracticeSessionStore(OfflineVocabApi(), AudioClipPlayer(context), VoiceRecorder(microphone), haptics, appScope, sounds = sounds),
    )

    /** Attached by `MainActivity`, which hosts Google Play's purchase sheet. */
    val billing = LivePlayBilling(context)
    val purchases = PurchaseStore(billing, api, learner, appScope)
    /** Attached by `MainActivity`, which hosts the consent form and the ads. */
    val adProvider = AdMobInterstitials(context, BuildConfig.ADMOB_INTERSTITIAL_UNIT_ID)
    val ads = AdStore(adProvider, learner, appScope, storage)
    /** The live Puzzle Challenge. */
    val puzzle = DailyChallengeStore(
        LivePuzzleSource(api), haptics, sounds, speech, appScope,
        ads = AdMobRewardedAds(context, BuildConfig.ADMOB_REWARDED_UNIT_ID, adProvider),
        audio = AudioClipPlayer(context),
        storage = storage,
    )
    /** The Practice Lab's trial of it: bundled sets, on the device. */
    val labPuzzle = DailyChallengeStore(
        LabPuzzleSource(
            sets = runCatching {
                DailyChallengeLibrary.decode(context.assets.open("daily_challenge.json").bufferedReader().use { it.readText() }).sets
            }.getOrDefault(emptyList()),
            puzzle = runCatching {
                PuzzleSet.decode(context.assets.open("puzzle_set.json").bufferedReader().use { it.readText() })
            }.getOrDefault(PuzzleSet(id = "", pictures = emptyList())),
            storage = storage,
        ),
        haptics, sounds, speech, appScope,
        storage = storage,
    )

    init {
        // Renewals, pending payments completing and purchases from elsewhere arrive from launch on.
        purchases.listen()
        practice.onSessionFinished = { ads.sessionFinished() }
        // A finished session can open the next turn.
        practice.onCommitted = {
            journey.invalidate()
            appScope.launch { puzzle.refresh() }
        }
        apiClient.setSessionEndedHandler {
            withContext(Dispatchers.Main) { auth.sessionEnded() }
        }
        CatalogState.install()
        placement.onPlaced = { learner.reloadProfile() }
        challengeRun.onSettled = { challengeMap.refresh() }
        ranking.onProfileChanged = { learner.reloadProfile() }
        customWords.onRoadmapChanged = { learner.refresh() }
        // Free learners are scored on the device; read per session, since the plan can change in between.
        practice.scoringForSession = { learner.recordingScoring() }
        practice.onSpeechQuotaUsedUp = { learner.markSpeechQuotaUsedUp(it) }
        auth.onSignedOut = {
            journey.reset()
            yearReview.reset()
            contentReports.reset()
            placement.cancel()
            practice.close()
            ranking.reset()
            customWords.reset()
            lab.closeLab()
            challengeRun.reset()
            challengeMap.reset()
            learner.reset()
            onboarding.reset()
        }
        auth.onAccountDeleted = {
            plan.erase()
        }
    }
}

val LocalAuthStore = staticCompositionLocalOf<AuthStore> { error("AuthStore not provided") }
val LocalAppSettingsStore = staticCompositionLocalOf<AppSettingsStore> { error("AppSettingsStore not provided") }
val LocalLearningPlanStore = staticCompositionLocalOf<LearningPlanStore> { error("LearningPlanStore not provided") }
val LocalLearnerStore = staticCompositionLocalOf<LearnerStore> { error("LearnerStore not provided") }
val LocalOnboardingStore = staticCompositionLocalOf<OnboardingStore> { error("OnboardingStore not provided") }
/**
 * Work that changes the route must outlive the screen that started it (starting a session swaps Home out), so it
 * runs here rather than in a screen's `rememberCoroutineScope()`.
 */
val LocalAppScope = staticCompositionLocalOf<CoroutineScope> { error("App scope not provided") }
val LocalPracticeSessionStore = staticCompositionLocalOf<PracticeSessionStore> { error("PracticeSessionStore not provided") }
/** iOS `@Environment(\.soundEffects)`: for views that play cues themselves (the end-of-session celebration). */
/** iOS `@Environment(SpeechPlayer.self)`: speaks a word that has no recorded clip. Null in previews. */
val LocalSpeechPlayer = staticCompositionLocalOf<SpeechPlayer?> { null }
val LocalSoundEffects = staticCompositionLocalOf<SoundEffectsPlaying> { SilentSoundEffects }
val LocalChallengeMapStore = staticCompositionLocalOf<ChallengeMapStore> { error("ChallengeMapStore not provided") }
val LocalChallengeRunStore = staticCompositionLocalOf<ChallengeRunStore> { error("ChallengeRunStore not provided") }
val LocalCustomWordStore = staticCompositionLocalOf<CustomWordStore> { error("CustomWordStore not provided") }
val LocalTemplateSandboxStore = staticCompositionLocalOf<TemplateSandboxStore?> { null }
val LocalRankingStore = staticCompositionLocalOf<RankingStore> { error("RankingStore not provided") }
val LocalLearningJourneyStore = staticCompositionLocalOf<LearningJourneyStore> { error("LearningJourneyStore not provided") }
val LocalYearReviewStore = staticCompositionLocalOf<YearReviewStore> { error("YearReviewStore not provided") }
val LocalContentReportStore = staticCompositionLocalOf<ContentReportStore> { error("ContentReportStore not provided") }
val LocalPurchaseStore = staticCompositionLocalOf<PurchaseStore> { error("PurchaseStore not provided") }
val LocalAdStore = staticCompositionLocalOf<AdStore> { error("AdStore not provided") }
val LocalDailyChallengeStore = staticCompositionLocalOf<DailyChallengeStore> { error("DailyChallengeStore not provided") }
/** iOS `\.labPuzzle`: the Practice Lab's trial of the Puzzle Challenge. Null in previews. */
val LocalLabPuzzle = staticCompositionLocalOf<DailyChallengeStore?> { null }
val LocalPlacementTestStore = staticCompositionLocalOf<PlacementTestStore> { error("PlacementTestStore not provided") }

@Composable
fun ProvideStores(container: AppContainer, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalAuthStore provides container.auth,
        LocalAppSettingsStore provides container.settings,
        LocalLearningPlanStore provides container.plan,
        LocalLearnerStore provides container.learner,
        LocalOnboardingStore provides container.onboarding,
        LocalPlacementTestStore provides container.placement,
        LocalPracticeSessionStore provides container.practice,
        LocalChallengeMapStore provides container.challengeMap,
        LocalChallengeRunStore provides container.challengeRun,
        LocalRankingStore provides container.ranking,
        LocalLearningJourneyStore provides container.journey,
        LocalYearReviewStore provides container.yearReview,
        LocalContentReportStore provides container.contentReports,
        LocalCustomWordStore provides container.customWords,
        LocalTemplateSandboxStore provides container.lab,
        LocalPurchaseStore provides container.purchases,
        LocalAdStore provides container.ads,
        LocalDailyChallengeStore provides container.puzzle,
        LocalLabPuzzle provides container.labPuzzle,
        LocalAppScope provides container.appScope,
        LocalSoundEffects provides container.sounds,
        LocalSpeechPlayer provides container.speech,
        content = content,
    )
}
