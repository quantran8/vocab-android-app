package com.syll.features.placement

import com.syll.app.UserMessage
import com.syll.domain.AppLanguage
import com.syll.domain.CefrLevel
import com.syll.features.auth.StubVocabApi
import com.syll.network.ApiError
import com.syll.network.PlacementQuestion
import com.syll.network.PlacementResult
import com.syll.platform.NoOpFeedback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of iOS `PlacementTestStoreTests` (decoding is in core/network). */
class PlacementTestStoreTest {
    private val api = StubVocabApi()

    /** Option "a" is the right one. */
    private fun question(id: String, level: CefrLevel) = PlacementQuestion(
        id = id,
        prompt = PlacementQuestion.Prompt("word-$id"),
        question = "?",
        level = level,
        correctOptionId = "$id-a",
        options = listOf(PlacementQuestion.Option("$id-a", "a"), PlacementQuestion.Option("$id-b", "b")),
    )

    private fun level(level: CefrLevel) = (1..4).map { question("${level.name}-$it", level) }

    private fun CoroutineScope.makeStore() = PlacementTestStore(api, NoOpFeedback, this, language = { AppLanguage.JAPANESE })

    private suspend fun CoroutineScope.startedStore(savesLevel: Boolean = true): PlacementTestStore {
        api.placementQuestions = Result.success(listOf(CefrLevel.A1, CefrLevel.A2, CefrLevel.B1).flatMap(::level))
        val store = makeStore()
        store.start(savesLevel).join()
        return store
    }

    private suspend fun answer(store: PlacementTestStore, vararg answers: Boolean) {
        for (isRight in answers) {
            val question = store.currentQuestion ?: return
            store.select(if (isRight) question.correctOptionId else "${question.id}-b")
            store.confirmAnswer()
        }
    }

    private fun finished(level: CefrLevel, correct: Int, total: Int) =
        PlacementTestStore.Stage.Finished(PlacementResult(level, correct, total))

    @Test
    fun startShowsLoadingRightAway() = runBlocking {
        val store = makeStore()
        store.start()
        assertEquals(PlacementTestStore.Stage.Loading, store.stage)
    }

    @Test
    fun noQuestionsMeansNoContent() = runBlocking {
        val store = makeStore()
        store.start().join()
        assertEquals(PlacementTestStore.Stage.NoContent, store.stage)
    }

    @Test
    fun loadFailureIsReported() = runBlocking {
        api.placementQuestions = Result.failure(ApiError.Transport)
        val store = makeStore()
        store.start().join()
        assertEquals(PlacementTestStore.Stage.LoadFailed(UserMessage.Api(ApiError.Transport)), store.stage)
    }

    @Test
    fun retryingAFailedLoadInOnboardingStaysOnThePublicRoute() = runBlocking {
        api.placementQuestions = Result.failure(ApiError.Transport)
        val store = makeStore()
        store.start(savesLevel = false).join()
        api.placementQuestions = Result.success(level(CefrLevel.A1))
        store.retryLoad().join()
        assertEquals(PlacementTestStore.Stage.Answering, store.stage)
        assertEquals(2, api.publicPlacementCalls)
        answer(store, false, false)
        assertTrue(api.levelUpdates.isEmpty())
    }

    @Test
    fun cannotConfirmWithoutAChoice() = runBlocking {
        val store = startedStore()
        store.confirmAnswer()
        assertEquals(0, store.index)
        assertEquals(PlacementTestStore.Stage.Answering, store.stage)
    }

    @Test
    fun aSecondConfirmDoesNotAnswerTheNextQuestion() = runBlocking {
        val store = startedStore()
        store.select("A1-1-a")
        store.confirmAnswer()
        store.confirmAnswer()
        assertEquals(1, store.index)
        assertNull(store.selectedOptionId)
    }

    @Test
    fun theSecondMissInALevelEndsTheTest() = runBlocking {
        val store = startedStore()
        answer(store, true, true, true, true)
        answer(store, false)
        assertEquals(PlacementTestStore.Stage.Answering, store.stage)
        answer(store, false)
        assertEquals(finished(CefrLevel.A1, 4, total = 6), store.stage)
    }

    @Test
    fun oneMissStillPassesALevel() = runBlocking {
        val store = startedStore()
        answer(store, true, true, true, false)
        answer(store, false, false)
        assertEquals(finished(CefrLevel.A1, 3, total = 6), store.stage)
    }

    @Test
    fun skippingCountsAsAMiss() = runBlocking {
        val store = startedStore()
        store.select("A1-1-a")
        store.skipQuestion()
        assertNull(store.selectedOptionId)
        store.skipQuestion()
        assertEquals(finished(CefrLevel.A1, 0, total = 2), store.stage)
    }

    @Test
    fun passingEveryLevelGivesTheTopOne() = runBlocking {
        val store = startedStore()
        answer(store, *BooleanArray(12) { true })
        assertEquals(finished(CefrLevel.B1, 12, total = 12), store.stage)
        assertEquals(listOf(CefrLevel.B1), api.levelUpdates)
    }

    @Test
    fun finishingTellsTheAppALevelWasSaved() = runBlocking {
        val store = startedStore()
        var notified = false
        store.onPlaced = { notified = true }
        answer(store, false, false)
        assertTrue(notified)
    }

    @Test
    fun onboardingRunsOnThePublicRouteAndSavesNothing() = runBlocking {
        val store = startedStore(savesLevel = false)
        var notified = false
        store.onPlaced = { notified = true }
        answer(store, false, false)
        assertEquals(finished(CefrLevel.A1, 0, total = 2), store.stage)
        assertEquals(listOf("ja-JP"), api.publicPlacementLocales)
        assertTrue(api.levelUpdates.isEmpty())
        assertFalse("Nothing was saved, so nothing has to catch up", notified)
    }

    @Test
    fun aFailedSaveCanBeRetried() = runBlocking {
        api.levelError = ApiError.Transport
        val store = startedStore()
        answer(store, false, false)
        assertEquals(PlacementTestStore.Stage.SaveFailed(UserMessage.Api(ApiError.Transport), canRetry = true), store.stage)
        api.levelError = null
        store.retrySave()
        assertEquals(finished(CefrLevel.A1, 0, total = 2), store.stage)
        assertEquals(listOf(CefrLevel.A1), api.levelUpdates)
    }

    @Test
    fun aRejectedSaveCannotBeRetried() = runBlocking {
        val rejected = ApiError.Server(400, "VALIDATION_FAILED", "No", retryable = false, requestId = null)
        api.levelError = rejected
        val store = startedStore()
        answer(store, false, false)
        assertEquals(PlacementTestStore.Stage.SaveFailed(UserMessage.Api(rejected), canRetry = false), store.stage)
        api.levelError = null
        store.retrySave()
        assertTrue(api.levelUpdates.isEmpty())
    }

    @Test
    fun retakingStartsFresh() = runBlocking {
        val store = startedStore()
        answer(store, true, true, true, true, false, false)
        store.start().join()
        assertEquals(0, store.index)
        answer(store, false, false)
        assertEquals(finished(CefrLevel.A1, 0, total = 2), store.stage)
    }

    @Test
    fun anAnswerForACancelledTestIsIgnored() = runBlocking {
        api.placementQuestions = Result.success(level(CefrLevel.A1))
        val release = CompletableDeferred<Unit>()
        api.onPlacementTest = { release.await() }
        val store = makeStore()
        val load = store.start()
        store.cancel()
        release.complete(Unit)
        load.join()
        assertEquals(PlacementTestStore.Stage.Loading, store.stage)
        assertTrue(store.questions.isEmpty())
    }
}
