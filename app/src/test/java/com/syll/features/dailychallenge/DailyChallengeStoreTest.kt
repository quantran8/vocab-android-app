package com.syll.features.dailychallenge

import com.syll.data.InMemoryKeyValueStore
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeRun.Phase
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.domain.dailychallenge.PuzzleEvent
import com.syll.features.dailychallenge.DailyChallengeStore.Screen
import com.syll.features.dailychallenge.DailyChallengeStore.Status
import com.syll.platform.NoOpFeedback
import com.syll.platform.SilentSoundEffects
import com.syll.platform.SilentSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** iOS `DailyChallengeStoreTests`, on the Lab's source. */
class DailyChallengeStoreTest {
    private val storage = InMemoryKeyValueStore()

    /** The store's background work runs on the test's thread; cancelled at the end, so its timers never hold the test. */
    private fun test(body: suspend CoroutineScope.(CoroutineScope) -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            kotlinx.coroutines.withTimeout(20_000) { body(scope) }
        } finally {
            scope.cancel()
        }
    }

    private fun makeStore(scope: CoroutineScope): DailyChallengeStore {
        val source = LabPuzzleSource(PuzzleAssets.library.sets, PuzzleAssets.puzzle, storage)
        return DailyChallengeStore(source, NoOpFeedback, SilentSoundEffects, SilentSpeech, scope, storage = storage)
    }

    /** Lets the store's background work (the commit, a placement) run. */
    private suspend fun settle() = repeat(20) { yield() }

    /** Right answers to the end of the run; the wager is turned down. */
    private suspend fun clear(store: DailyChallengeStore) {
        repeat(200) {
            if (store.screen != Screen.PLAYING) return@repeat
            val run = store.run ?: return@repeat
            when (run.phase) {
                Phase.Intro -> store.skipIntro()
                Phase.Question, Phase.WagerStress -> when (val question = run.question) {
                    is DailyChallengeRun.Question.Stress -> store.answerStress(question.item.stressedIndex)
                    is DailyChallengeRun.Question.Spelling ->
                        if (run.foundLetter) store.pickFix(question.item.correctFix) else store.tapLetter(question.item.wrongIndex)
                    null -> {
                        val pair = run.matchableSlots
                        store.match(pair?.first ?: 0, pair?.second ?: 0)
                    }
                }
                is Phase.Answered, Phase.WagerSpelled, is Phase.WagerAnswered -> store.advance()
                Phase.WagerOffer -> store.decideWager(false)
                Phase.WagerSpelling, Phase.Finished -> {}
            }
        }
        settle()
    }

    /** Three wrong pairs: a set that opens on matching. */
    private suspend fun runOutOfHearts(store: DailyChallengeStore) {
        store.skipIntro()
        repeat(3) {
            val run = store.run!!
            store.match(0, run.meaningSlots.indexOfFirst { it != run.wordSlots[0] })
        }
        store.advance()
        settle()
    }

    @Test
    fun aClearedTurnIsSavedThenPlacedThenTheLabPlaysOn() = test { scope ->
        val store = makeStore(scope)
        store.open()
        assertEquals(Status.Ready, store.status)
        assertEquals("The main screen fetches the ready turn", 1, store.upcoming?.id)
        store.play()
        clear(store)
        assertEquals(Screen.PLACING, store.screen)
        assertEquals(Status.PlacePiece, store.status)
        assertEquals(listOf(3, 2, 4), store.tray)

        assertFalse(store.place(3, 2))
        assertEquals(DailyChallengeStore.PlacingHint.WRONG_PLACE, store.hint)
        assertTrue(store.place(3, 3))
        assertNull(store.hint)
        settle()
        // The next piece lies where the placed one was.
        assertEquals(listOf(0, 2, 4), store.tray)
        store.continueAfterPlacing()
        assertEquals(Screen.RESULTS, store.screen)
        assertEquals(Status.Ready, store.status)

        store.playNext()
        assertEquals(Screen.PLAYING, store.screen)
        assertEquals(2, store.run?.content?.id)
    }

    @Test
    fun theRightPlaceLightsUpAfterThreeMissesWithAPiece() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        clear(store)
        repeat(2) { store.place(2, 0) }
        store.place(3, 0)
        assertNull(store.shownPlace)
        store.place(2, 0)
        assertEquals(2, store.shownPlace)
        assertEquals(DailyChallengeStore.PlacingHint.SHOWN_PLACE, store.hint)
        assertEquals(1, store.snapshot?.waitingPieces)
    }

    @Test
    fun oneReplayForAnAdAfterRunningOutOfHearts() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        runOutOfHearts(store)
        // Offered at once, over the last answer.
        assertEquals(Screen.PLAYING, store.screen)
        assertTrue(store.offersReplay)
        assertNotNull(store.frozenRun)
        assertEquals(Status.Replay(needsAd = true), store.status)
        assertEquals(DailyChallengeSet.Segment.MATCH, store.replaySegment)

        store.askForReplay()
        assertTrue(store.isShowingAd)
        store.closeAd()
        assertEquals(true, store.run?.isReplay)
        assertEquals(3, store.run?.hearts)
        assertNull(store.run?.content?.wager)
        assertFalse(store.offersReplay)
        assertNull(store.frozenRun)
        clear(store)
        assertEquals(1, store.snapshot?.waitingPieces)
        assertEquals(listOf(DailyChallengeRun.Outcome.OUT_OF_HEARTS, DailyChallengeRun.Outcome.CLEARED), store.entries.map { it.outcome })
        assertEquals(listOf(false, true), store.entries.map { it.isReplay })
        store.place(3, 3)
        settle()
        assertEquals(Status.Ready, store.status)
    }

    /** "Later" leads to the results, which keep the same offer; the replay starts at the round the hearts ran out in. */
    @Test
    fun laterKeepsTheOfferAndTheReplayStartsAtTheLostRound() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        store.skipIntro()
        for (step in 0 until 100) {
            if (store.run?.segment != DailyChallengeSet.Segment.MATCH) break
            val run = store.run ?: break
            when (run.phase) {
                Phase.Intro -> store.skipIntro()
                is Phase.Answered -> store.advance()
                else -> {
                    val (word, meaning) = run.matchableSlots!!
                    store.match(word, meaning)
                }
            }
        }
        repeat(20) {
            val run = store.run ?: return@repeat
            when (run.phase) {
                Phase.Intro -> store.skipIntro()
                is Phase.Answered -> store.advance()
                Phase.Question -> {
                    val item = (run.question as? DailyChallengeRun.Question.Stress)?.item ?: return@test fail("Expected a stress question")
                    store.answerStress((item.stressedIndex + 1) % item.syllables.size)
                }
                else -> {}
            }
        }
        settle()
        assertTrue(store.offersReplay)
        assertEquals(DailyChallengeSet.Segment.STRESS, store.replaySegment)

        store.declineReplay()
        assertFalse(store.offersReplay)
        assertEquals(Screen.RESULTS, store.screen)
        assertEquals(Status.Replay(needsAd = true), store.status)

        store.askForReplay()
        store.closeAd()
        assertEquals(DailyChallengeSet.Segment.STRESS, store.run?.segment)
        assertEquals(3, store.run?.hearts)
    }

    @Test
    fun premiumReplaysWithoutAnAdAndTheNextTurnEndsTheOffer() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        runOutOfHearts(store)
        store.skipReplay()
        assertEquals(Status.Ready, store.status)
        assertEquals(2, store.upcoming?.id)

        store.startOver()
        store.isPremium = true
        settle()
        store.play()
        runOutOfHearts(store)
        assertEquals(Status.Replay(needsAd = false), store.status)
        store.askForReplay()
        assertFalse(store.isShowingAd)
        assertEquals(true, store.run?.isReplay)
    }

    @Test
    fun aRunAndAnUnplacedPieceSurviveARelaunch() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        store.skipIntro()
        val run = store.run!!
        store.match(0, run.meaningSlots.indexOf(run.wordSlots[0]))
        store.leave()

        val relaunched = makeStore(scope)
        relaunched.open()
        assertEquals(Status.InProgress, relaunched.status)
        relaunched.play()
        assertEquals(1, relaunched.run?.matchedCount)
        clear(relaunched)
        relaunched.goHome()

        val again = makeStore(scope)
        again.open()
        assertEquals(Status.PlacePiece, again.status)
        again.startPlacing()
        assertTrue(again.place(3, 3))
        again.continueAfterPlacing()
        assertEquals("No results to go back to", Screen.HOME, again.screen)
    }

    @Test
    fun theLastPieceCompletesTheSetAndLaterTurnsEarnNothing() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.skipAhead(wholeSet = true)
        store.startPlacing()
        val last = store.tray.filterNotNull().first()
        assertTrue(store.place(last, last))
        assertEquals(11, store.completedPicture)
        store.continueAfterPlacing()
        assertEquals(Screen.SET_COMPLETE, store.screen)
        assertTrue(store.isSetComplete)
        store.showResults()
        settle()
        assertEquals(Screen.HOME, store.screen)

        assertFalse(store.upcomingHasWager)
        store.play()
        clear(store)
        assertEquals(Screen.RESULTS, store.screen)
        assertEquals(0, store.finishedRun?.pieces)
        // On to a set that opens on matching, so three wrong pairs end it.
        var opensOnMatching = false
        for (turn in 0 until 10) {
            store.playNext()
            if (store.run?.content?.order?.first() == DailyChallengeSet.Segment.MATCH) {
                opensOnMatching = true
                break
            }
            clear(store)
            assertEquals("turn $turn", Screen.RESULTS, store.screen)
        }
        assertTrue(opensOnMatching)
        runOutOfHearts(store)
        assertEquals("Nothing to win, so no second try", Status.Ready, store.status)
    }

    @Test
    fun theCommitBodyCarriesEveryAnswer() = test { scope ->
        val store = makeStore(scope)
        store.open()
        store.play()
        clear(store)
        val run = store.finishedRun!!
        // 6 pairs, 4 stress, 3 spelling, and the wager turned down.
        assertEquals(6 + 4 + 3 + 1, run.events.size)
        assertEquals(PuzzleEvent.Wager(accepted = false), run.events.last())
    }
}
