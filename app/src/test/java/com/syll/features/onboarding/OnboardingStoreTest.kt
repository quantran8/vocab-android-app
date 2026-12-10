package com.syll.features.onboarding

import com.syll.domain.AppLanguage
import com.syll.domain.CefrLevel
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import com.syll.features.auth.StubVocabApi
import com.syll.features.plan.InMemoryPreferencesStore
import com.syll.features.plan.LearningPlanStore
import com.syll.features.plan.NoReminders
import com.syll.features.plan.PendingOnboarding
import com.syll.network.CatalogCollection
import com.syll.network.CatalogTopic
import com.syll.network.LearningScope
import com.syll.network.PlacementResult
import com.syll.network.UserSettings
import com.syll.platform.NoOpFeedback
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Port of iOS `OnboardingStoreTests` (store part; the `LearningPreferences` part is in core/domain). */
class OnboardingStoreTest {
    private val placed = PlacementResult(CefrLevel.B1, correctCount = 9, totalCount = 18)

    @Before
    fun bundledCatalog() {
        TopicCatalog.resetToBundled()
    }

    private fun makeStore(
        storage: InMemoryPreferencesStore = InMemoryPreferencesStore(),
        api: StubVocabApi = StubVocabApi(),
    ): Pair<OnboardingStore, LearningPlanStore> {
        val plan = LearningPlanStore(storage, NoReminders)
        return OnboardingStore(plan, api, NoOpFeedback) to plan
    }

    /** iOS `makeStore(api:)`: a one-collection catalog, divided by level. */
    private fun storeWithSmallCatalog(api: StubVocabApi): OnboardingStore {
        api.catalogCollections = listOf(
            CatalogCollection("c", "c", "C", null, listOf(CatalogTopic("ct", "ct", "CT")), organizedBy = "level"),
        )
        return makeStore(api = api).first
    }

    @Test
    fun walksForwardAndBackByLevel() = runBlocking {
        val (store, _) = makeStore()
        assertEquals(OnboardingStore.Step.WELCOME, store.step)
        store.begin()
        assertEquals(OnboardingStore.Step.COLLECTION, store.step)
        store.loadCatalog()
        assertTrue(store.canContinueFromCollection)
        // Everyday is divided by level: a level question follows, never topics.
        store.continueFromCollection()
        assertEquals(OnboardingStore.Step.LEVEL, store.step)
        assertFalse(store.canContinueFromLevel)
        store.selectLevel(CefrLevel.B1)
        store.continueFromLevel()
        assertEquals(OnboardingStore.Step.ROUTINE, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.LEVEL, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.COLLECTION, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.WELCOME, store.step)
    }

    @Test
    fun walksForwardAndBackByTopic() = runBlocking {
        val (store, _) = makeStore()
        store.begin()
        store.loadCatalog()
        store.selectCollection("toeic")
        store.continueFromCollection()
        assertEquals("A topic collection has no level", OnboardingStore.Step.TOPICS, store.step)
        assertFalse(store.asksLevel)
        store.toggleTopic("toeic-office")
        store.continueToRoutine()
        assertEquals(OnboardingStore.Step.ROUTINE, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.TOPICS, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.COLLECTION, store.step)
    }

    @Test
    fun nothingIsSavedBeforeTheAccountStep() = runBlocking {
        val api = StubVocabApi()
        val store = storeWithSmallCatalog(api)
        store.begin()
        store.loadCatalog()
        store.openPlacementTest()
        assertEquals(OnboardingStore.Step.PLACEMENT, store.step)
        store.acceptPlacement(placed)
        assertEquals(OnboardingStore.Step.ROUTINE, store.step)
        assertEquals(CefrLevel.B1, store.level)
        assertEquals(emptyList<CefrLevel>(), api.levelUpdates)
        assertEquals(listOf(AppLanguage.ENGLISH.uiLocale), api.publicCatalogLocales)
    }

    @Test
    fun theCatalogLoadsWhenTheCollectionStepOpens() = runBlocking {
        val store = storeWithSmallCatalog(StubVocabApi())
        store.begin()
        assertFalse("Only the backend's collections can be chosen", store.isCatalogReady)
        assertFalse(store.canContinueFromCollection)
        store.loadCatalog()
        assertTrue(store.isCatalogReady)
        assertEquals("c", store.draft.collectionId)
    }

    @Test
    fun theCollectionDecidesWhetherALevelIsAsked() = runBlocking {
        val api = StubVocabApi().apply {
            catalogCollections = listOf(
                CatalogCollection("topics", "ielts", "IELTS", null, listOf(CatalogTopic("t", "t", "T"))),
                CatalogCollection("levels", "plain", "Plain", null, listOf(CatalogTopic("l", "l", "L")), organizedBy = "level"),
            )
        }
        val (store, _) = makeStore(api = api)
        store.loadCatalog()
        assertEquals("The level collection leads and starts chosen", "levels", store.draft.collectionId)
        assertTrue(store.asksLevel)
        assertEquals("A level collection is learned whole", setOf("l"), store.draft.topicIds)
        store.selectCollection("topics")
        assertFalse(store.asksLevel)
        assertTrue("Topics start unchosen", store.draft.topicIds.isEmpty())
    }

    @Test
    fun backFromTheLevelStepAfterTheTestReturnsToLevel() = runBlocking {
        val store = storeWithSmallCatalog(StubVocabApi())
        store.begin()
        store.loadCatalog()
        store.openPlacementTest()
        store.back()
        assertEquals(OnboardingStore.Step.LEVEL, store.step)
    }

    @Test
    fun stepChangesRememberTheirDirection() {
        val store = storeWithSmallCatalog(StubVocabApi())
        store.begin()
        assertFalse(store.isMovingBack)
        store.openPlacementTest()
        assertFalse(store.isMovingBack)
        store.back()
        assertTrue(store.isMovingBack)
        store.openPlacementTest()
        assertFalse(store.isMovingBack)
    }

    @Test
    fun disagreeingWithAPlacementKeepsTheNewLevel() {
        val store = storeWithSmallCatalog(StubVocabApi())
        store.begin()
        store.openPlacementTest()
        store.chooseLevelByHand(after = placed)
        assertEquals(OnboardingStore.Step.LEVEL, store.step)
        assertEquals(CefrLevel.B1, store.level)
        store.selectLevel(CefrLevel.C1)
        assertEquals(CefrLevel.C1, store.level)
    }

    @Test
    fun cannotLeaveCollectionBeforeTheCatalogLoads() {
        val (store, _) = makeStore()
        store.begin()
        store.continueFromCollection()
        assertEquals(OnboardingStore.Step.COLLECTION, store.step)
    }

    @Test
    fun cannotLeaveLevelWithoutAChoice() = runBlocking {
        val (store, _) = makeStore()
        store.begin()
        store.loadCatalog()
        store.continueFromCollection()
        store.continueFromLevel()
        assertEquals(OnboardingStore.Step.LEVEL, store.step)
    }

    @Test
    fun anEmptyCatalogKeepsTheCollectionStepWithAnError() = runBlocking {
        val api = StubVocabApi().apply { catalogCollections = emptyList() }
        val (store, _) = makeStore(api = api)
        store.begin()
        store.loadCatalog()
        assertEquals(OnboardingStore.Step.COLLECTION, store.step)
        assertTrue(store.catalogFailed)
        assertTrue(store.errorMessage != null)
    }

    @Test
    fun cannotLeaveTopicsWithoutASelection() = runBlocking {
        val (store, _) = makeStore()
        store.begin()
        store.loadCatalog()
        store.selectCollection("business")
        store.continueFromCollection()
        assertEquals(OnboardingStore.Step.TOPICS, store.step)
        assertFalse(store.canContinueFromTopics)
        store.continueToRoutine()
        assertEquals(OnboardingStore.Step.TOPICS, store.step)
    }

    /** Collection, level and routine on the bundled catalog, whose Everyday is divided by level. */
    private suspend fun walkToRoutine(store: OnboardingStore) {
        store.begin()
        store.loadCatalog()
        store.continueFromCollection()
        store.selectLevel(CefrLevel.B2)
        store.continueFromLevel()
        store.toggleDay(1)
    }

    private fun pendingStore(
        api: StubVocabApi,
        storage: InMemoryPreferencesStore = InMemoryPreferencesStore(),
    ): Pair<OnboardingStore, LearningPlanStore> {
        storage.pendingOnboarding = PendingOnboarding(CefrLevel.B2, LearningPreferences.DEFAULT)
        return makeStore(storage, api)
    }

    @Test
    fun createFlowSignedInSavesThenFinishCompletes() = runBlocking {
        val storage = InMemoryPreferencesStore()
        val api = StubVocabApi()
        val (store, plan) = makeStore(storage, api)
        walkToRoutine(store)
        store.createFlow(isSignedIn = true)
        assertEquals(OnboardingStore.Step.READY, store.step)
        assertEquals(true, storage.preferences?.learningDays?.contains(1))
        assertNull(storage.pendingOnboarding)
        assertFalse(plan.hasCompletedOnboarding)
        assertEquals(listOf(CefrLevel.B2), api.levelUpdates)
        // The session length and days went up (auto mode: no word goal); reviews and speaking were left out (defaults).
        val settings = api.settingsUpdates.single()
        assertEquals(LearningPreferences.DEFAULT_SESSION_MINUTES, settings.sessionMinutes)
        assertNull(settings.dailyNewWordGoal)
        assertEquals(6, settings.weeklySessionGoal)
        assertFalse(settings.sendsReviewsPerSession)
        assertNull(settings.dailySpeaking)

        store.finish()
        assertTrue(plan.hasCompletedOnboarding)
        assertTrue(storage.hasCompletedOnboarding)
    }

    @Test
    fun signedOutTheRoutineShowsReadyThenTheAccountStepAndKeepsTheChoices() = runBlocking {
        val storage = InMemoryPreferencesStore()
        val api = StubVocabApi()
        val (store, plan) = makeStore(storage, api)
        walkToRoutine(store)
        store.createFlow(isSignedIn = false)
        assertEquals(OnboardingStore.Step.READY, store.step)
        store.continueToAccount()
        assertEquals(OnboardingStore.Step.ACCOUNT, store.step)
        store.back()
        assertEquals(OnboardingStore.Step.READY, store.step)
        assertEquals(CefrLevel.B2, plan.pendingOnboarding?.level)
        assertEquals(true, storage.pendingOnboarding?.preferences?.learningDays?.contains(1))
        assertNull("Saving the plan schedules reminders, which waits for the account", storage.preferences)
        assertEquals(emptyList<CefrLevel>(), api.levelUpdates)
    }

    @Test
    fun submittingSendsLevelScopeAndSettingsThenClearsThePendingPlan() = runBlocking {
        val api = StubVocabApi()
        val storage = InMemoryPreferencesStore()
        val (store, plan) = pendingStore(api, storage)
        assertTrue(store.submitPlan())
        assertEquals(listOf(CefrLevel.B2), api.levelUpdates)
        assertEquals(listOf(LearningPreferences.DEFAULT.collectionId), api.scopeUpdates.map { it.collectionId })
        assertEquals(1, api.settingsUpdates.size)
        assertEquals("The account step starts the first lesson itself", OnboardingStore.Step.ACCOUNT, store.step)
        assertNull(plan.pendingOnboarding)
        assertNull(storage.pendingOnboarding)
        assertEquals(LearningPreferences.DEFAULT, storage.preferences)
    }

    @Test
    fun aTopicCollectionSendsNoLevel() = runBlocking {
        val api = StubVocabApi()
        val storage = InMemoryPreferencesStore()
        val topics = LearningPreferences.DEFAULT.selectCollection("toeic").toggleTopic("toeic-office")
        storage.pendingOnboarding = PendingOnboarding(null, topics)
        val (store, _) = makeStore(storage, api)
        assertTrue(store.submitPlan())
        assertEquals(emptyList<CefrLevel>(), api.levelUpdates)
        assertEquals(listOf("toeic"), api.scopeUpdates.map { it.collectionId })
    }

    @Test
    fun aPendingPlanResumesAtTheAccountStep() {
        val (store, _) = pendingStore(StubVocabApi())
        assertEquals(OnboardingStore.Step.ACCOUNT, store.step)
        assertEquals(CefrLevel.B2, store.level)
        assertEquals(LearningPreferences.DEFAULT, store.draft)
    }

    @Test
    fun resetForgetsThePendingPlan() {
        val (store, plan) = pendingStore(StubVocabApi())
        store.openSignIn()
        store.reset()
        assertEquals(OnboardingStore.Step.WELCOME, store.step)
        assertFalse(store.isSigningIn)
        assertNull(plan.pendingOnboarding)
    }

    @Test
    fun anAccountWithAPlanReplacesThePendingOne() {
        val (_, plan) = pendingStore(StubVocabApi())
        plan.adopt(LearningScope("ielts", topicIds = listOf("ielts-science")), UserSettings("vi", "en-US", "UTC", dailyNewWordGoal = 5))
        assertNull(plan.pendingOnboarding)
        assertTrue(plan.hasCompletedOnboarding)
    }

    @Test
    fun createFlowRequiresALearningDay() = runBlocking {
        val storage = InMemoryPreferencesStore()
        val (store, plan) = makeStore(storage)
        store.draft = store.draft.copy(learningDays = emptySet())
        store.createFlow(isSignedIn = true)
        assertNull(storage.preferences)
        assertNull(storage.pendingOnboarding)
        assertNotEquals(OnboardingStore.Step.READY, store.step)
        store.finish()
        assertFalse("Finishing without a saved plan is ignored", plan.hasCompletedOnboarding)
    }

    @Test
    fun resumesFromSavedPreferences() {
        val saved = LearningPreferences.DEFAULT.selectCollection("ielts").toggleTopic("ielts-science")
        val (store, _) = makeStore(InMemoryPreferencesStore(preferences = saved))
        assertEquals("ielts", store.draft.collectionId)
        assertEquals(setOf("ielts-science"), store.draft.topicIds)
    }

    @Test
    fun planIgnoresIncompleteSaves() {
        val storage = InMemoryPreferencesStore(preferences = LearningPreferences.DEFAULT)
        val plan = LearningPlanStore(storage, NoReminders)
        plan.save(LearningPreferences.DEFAULT.copy(topicIds = emptySet()))
        assertEquals(LearningPreferences.DEFAULT, plan.current)
        assertEquals(LearningPreferences.DEFAULT, storage.preferences)
    }

    @Test
    fun switchingCollectionClearsTopics() {
        val (store, _) = makeStore()
        store.selectCollection("toeic")
        assertEquals("toeic", store.draft.collectionId)
        assertTrue(store.draft.topicIds.isEmpty())
        assertFalse(store.canContinueFromTopics)

        store.toggleTopic("toeic-office")
        store.selectCollection("toeic")
        assertEquals("Re-selecting the same collection keeps topics", setOf("toeic-office"), store.draft.topicIds)
    }
}
