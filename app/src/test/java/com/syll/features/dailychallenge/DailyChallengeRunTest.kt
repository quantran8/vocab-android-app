package com.syll.features.dailychallenge

import com.syll.domain.dailychallenge.DailyChallengeLibrary
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeRun.Phase
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.domain.dailychallenge.PuzzleCut
import com.syll.domain.dailychallenge.PuzzleEvent
import com.syll.domain.dailychallenge.PuzzleProgress
import com.syll.domain.dailychallenge.PuzzleSet
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The bundled Lab content, as the app reads it. */
internal object PuzzleAssets {
    private fun asset(name: String) = File("src/main/assets/$name").readText()
    val library: DailyChallengeLibrary by lazy { DailyChallengeLibrary.decode(asset("daily_challenge.json")) }
    val puzzle: PuzzleSet by lazy { PuzzleSet.decode(asset("puzzle_set.json")) }
}

/** The slots of the first pair, top down, whose two tiles are both on the board. */
internal val DailyChallengeRun.matchableSlots: Pair<Int, Int>?
    get() {
        wordSlots.forEachIndexed { word, pair ->
            if (pair != null) {
                val meaning = meaningSlots.indexOf(pair)
                if (meaning >= 0) return word to meaning
            }
        }
        return null
    }

/** iOS `DailyChallengeDriver`: plays the right answer for whatever is on screen. */
internal object DailyChallengeDriver {
    fun step(run: DailyChallengeRun) {
        when (run.phase) {
            Phase.Intro -> run.beginSegment()
            Phase.Question, Phase.WagerStress -> when (val question = run.question) {
                is DailyChallengeRun.Question.Stress -> run.answerStress(question.item.stressedIndex)
                is DailyChallengeRun.Question.Spelling ->
                    if (run.foundLetter) run.pickFix(question.item.correctFix) else run.tapLetter(question.item.wrongIndex)
                null -> run.matchableSlots?.let { (word, meaning) -> run.match(word, meaning) }
            }
            Phase.WagerSpelling -> {
                val errors = run.content.wager?.errors ?: return
                val pick = run.wagerPick
                val picked = errors.firstOrNull { it.wrongIndex == pick }
                val next = errors.firstOrNull { run.wagerEdits[it.wrongIndex] == null }
                when {
                    pick != null && picked != null -> run.pickWagerFix(picked.correctFix)
                    next != null -> run.tapWagerLetter(next.wrongIndex)
                    else -> run.confirmWagerWord()
                }
            }
            is Phase.Answered, Phase.WagerSpelled, is Phase.WagerAnswered -> run.advance()
            Phase.WagerOffer, Phase.Finished -> {}
        }
    }
}

/** iOS `DailyChallengeRunTests`. */
class DailyChallengeRunTest {
    private val sets get() = PuzzleAssets.library.sets

    private fun atWager(set: DailyChallengeSet): DailyChallengeRun {
        val run = DailyChallengeRun(set)
        while (run.phase != Phase.WagerOffer) DailyChallengeDriver.step(run)
        return run
    }

    @Test
    fun bundledSetsAreValid() {
        val library = PuzzleAssets.library
        assertEquals(7, library.sets.size)
        assertEquals(emptyList<String>(), library.validate())
        assertEquals(listOf(2, 1, 2, 3, 2, 2, 1), library.sets.map { it.wager?.errors?.size })
    }

    @Test
    fun aWonWagerEarnsTwoPieces() {
        for (set in sets) {
            val run = atWager(set)
            assertEquals(3, run.hearts)
            run.decideWager(true)
            while (run.phase != Phase.Finished) DailyChallengeDriver.step(run)
            assertEquals(DailyChallengeRun.Outcome.WAGER_WON, run.outcome)
            assertEquals(2, run.pieces)
            assertEquals(emptyList<DailyChallengeSet.Missed>(), run.missed)
        }
    }

    @Test
    fun stoppingKeepsOnePiece() {
        val run = atWager(sets[0])
        run.decideWager(false)
        assertEquals(Phase.Finished, run.phase)
        assertEquals(DailyChallengeRun.Outcome.CLEARED, run.outcome)
        assertEquals(1, run.pieces)
    }

    @Test
    fun theWageredWordIsJudgedOnlyWhenTheLearnerSaysItIsRight() {
        val set = sets[5]
        val wager = set.wager!!
        val run = atWager(set)
        run.decideWager(true)
        assertTrue("From the start: showing it later would be a hint", run.canConfirmWagerWord)

        // A right letter opens the keyboard too, and replacing it is not judged yet.
        assertEquals(true, run.tapWagerLetter(0))
        assertEquals(true, run.pickWagerFix("b"))
        assertEquals(Phase.WagerSpelling, run.phase)
        assertEquals("b", run.wagerLetters[0])
        // Typing its original puts it back.
        assertEquals(true, run.tapWagerLetter(0))
        assertEquals(true, run.pickWagerFix("p"))
        assertEquals(emptyMap<Int, String>(), run.wagerEdits)

        val fault = wager.errors[0]
        val wrongFix = run.copy()
        assertEquals(true, wrongFix.tapWagerLetter(fault.wrongIndex))
        assertEquals(true, wrongFix.pickWagerFix(fault.fixes.first { it != fault.correctFix }))
        assertEquals(Phase.WagerSpelling, wrongFix.phase)

        val oneLeft = run.copy()
        assertEquals(true, oneLeft.tapWagerLetter(fault.wrongIndex))
        assertEquals(true, oneLeft.pickWagerFix(fault.correctFix))

        // Confirmed with a wrong fix, with a letter still wrong, or untouched.
        val lostSpelling = listOf(wrongFix, oneLeft, run.copy())
        for (lost in lostSpelling) assertEquals(false, lost.confirmWagerWord())
        val syllable = run.copy()
        while (syllable.phase != Phase.WagerStress) DailyChallengeDriver.step(syllable)
        assertEquals(false, syllable.answerStress(if (wager.stressedIndex == 0) 1 else 0))

        for (lost in lostSpelling + syllable) {
            assertEquals(Phase.WagerAnswered(false), lost.phase)
            lost.advance()
            assertEquals(DailyChallengeRun.Outcome.WAGER_LOST, lost.outcome)
            assertEquals(0, lost.pieces)
            assertEquals(3, lost.hearts)
            assertEquals(listOf(DailyChallengeSet.Missed("prescription", DailyChallengeSet.Missed.Answer.STRESS)), lost.missed)
        }

        // Every letter right, then the stress.
        val won = run.copy()
        for (error in wager.errors) {
            assertEquals(true, won.tapWagerLetter(error.wrongIndex))
            assertEquals(true, won.pickWagerFix(error.correctFix))
        }
        assertEquals(true, won.confirmWagerWord())
        assertEquals(Phase.WagerSpelled, won.phase)
    }

    @Test
    fun aWageredLetterTakesAnyLetterOrRemoveAndNothingElse() {
        val run = atWager(sets[5])
        run.decideWager(true)
        assertEquals(true, run.tapWagerLetter(2))
        for (bad in listOf("E", "ab", "1", "é")) assertNull(bad, run.pickWagerFix(bad))
        assertEquals(true, run.pickWagerFix("z"))
        assertEquals(true, run.tapWagerLetter(2))
        assertEquals(true, run.pickWagerFix(""))
    }

    @Test
    fun undoTakesTheWageredWordBackOneChangeAtATime() {
        val wager = sets[5].wager!!
        val run = atWager(sets[5])
        run.decideWager(true)
        assertFalse("Nothing to take back yet", run.canUndoWagerEdit)

        // Remove a letter, then replace another.
        assertEquals(true, run.tapWagerLetter(0))
        assertEquals(true, run.pickWagerFix(""))
        assertEquals(true, run.tapWagerLetter(3))
        assertEquals(true, run.pickWagerFix("z"))
        assertEquals("", run.wagerLetters[0])
        val sent = run.events.size

        // The latest change goes first, then the removed letter comes back in its place.
        assertEquals(3, run.undoWagerEdit())
        assertEquals(wager.letters[3], run.wagerLetters[3])
        assertEquals(0, run.undoWagerEdit())
        assertEquals(wager.letters[0], run.wagerLetters[0])
        assertEquals(emptyMap<Int, String>(), run.wagerEdits)
        assertFalse(run.canUndoWagerEdit)
        assertNull(run.undoWagerEdit())
        // Each undo is sent like typing the letter back, which the server accepts on a removed letter too.
        assertEquals(
            listOf(PuzzleEvent.WagerLetter(3, wager.letters[3]), PuzzleEvent.WagerLetter(0, wager.letters[0])),
            run.events.drop(sent),
        )
    }

    @Test
    fun undoBringsBackAnEarlierReplacementAndSkipsNoChange() {
        val run = atWager(sets[5])
        run.decideWager(true)
        assertEquals(true, run.tapWagerLetter(4))
        assertEquals(true, run.pickWagerFix("k"))
        assertEquals(true, run.tapWagerLetter(4))
        assertEquals(true, run.pickWagerFix("x"))
        // Typing what is already there changes nothing, so there is nothing to undo for it.
        assertEquals(true, run.tapWagerLetter(4))
        assertEquals(true, run.pickWagerFix("x"))
        assertEquals(4, run.undoWagerEdit())
        assertEquals("k", run.wagerLetters[4])
    }

    @Test
    fun theWordCanBeConfirmedWithALetterPicked() {
        val run = atWager(sets[5])
        run.decideWager(true)
        assertEquals(true, run.tapWagerLetter(1))
        assertTrue("The keyboard stays on screen, so nothing has to be closed first", run.canConfirmWagerWord)
        assertEquals(false, run.confirmWagerWord())
        assertNull(run.wagerPick)
        assertFalse("Judged: nothing left to undo", run.canUndoWagerEdit)
    }

    @Test
    fun everyStressQuestionButTheWagersIsHeardFirst() {
        val run = DailyChallengeRun(sets[0])
        val heard = mutableListOf<Boolean>()
        while (run.phase != Phase.WagerOffer) {
            if (run.phase == Phase.Question && run.question is DailyChallengeRun.Question.Stress) heard += run.isHeardFirst
            DailyChallengeDriver.step(run)
        }
        assertEquals(listOf(true, true, true, true), heard)
        run.decideWager(true)
        while (run.phase != Phase.WagerStress) DailyChallengeDriver.step(run)
        assertFalse(run.isHeardFirst)
    }

    /** Six pairs on a four-pair board: a new pair comes on one tile at a time, so the tiles that just appeared never pair with each other. */
    @Test
    fun theMatchBoardBringsNewPairsInOneTileAtATime() {
        val run = DailyChallengeRun(sets[0])
        run.beginSegment()
        assertEquals(6, run.content.pairs.size)
        assertEquals(setOf(0, 1, 2, 3), run.wordSlots.filterNotNull().toSet())
        assertEquals(setOf(0, 1, 2, 3), run.meaningSlots.filterNotNull().toSet())

        fun matchFirst(): Pair<List<Int>, List<Int>> {
            val (word, meaning) = run.matchableSlots!!
            val words = run.wordSlots.filterNotNull().toSet()
            val meanings = run.meaningSlots.filterNotNull().toSet()
            assertEquals(true, run.match(word, meaning))
            return run.wordSlots.filterNotNull().filter { it !in words } to run.meaningSlots.filterNotNull().filter { it !in meanings }
        }

        val first = matchFirst()
        assertEquals(listOf(4), first.first)
        assertEquals("the new word and the new meaning are not a pair", listOf(5), first.second)
        val second = matchFirst()
        assertEquals(listOf(5), second.first)
        assertEquals(listOf(4), second.second)
        repeat(4) { matchFirst() }
        assertTrue(run.wordSlots.all { it == null })
        assertTrue(run.meaningSlots.all { it == null })
        assertEquals(Phase.Answered(true), run.phase)
        assertEquals(3, run.hearts)
    }

    @Test
    fun aWordWhoseMeaningIsNotOnTheBoardYetIsAWrongPair() {
        val run = DailyChallengeRun(sets[0])
        run.beginSegment()
        val (word, meaning) = run.matchableSlots!!
        run.match(word, meaning)
        val lone = run.wordSlots.indexOf(4)
        assertTrue(lone >= 0)
        assertEquals(-1, run.meaningSlots.indexOf(4))
        assertEquals(false, run.match(lone, run.meaningSlots.indexOf(5)))
        assertEquals(2, run.hearts)
    }

    @Test
    fun threeWrongPairsEndTheRunWithoutAPiece() {
        val run = DailyChallengeRun(sets[0])
        run.beginSegment()
        for (heartsLeft in listOf(2, 1, 0)) {
            assertEquals(false, run.match(0, run.meaningSlots.indexOfFirst { it != run.wordSlots[0] }))
            assertEquals(heartsLeft, run.hearts)
        }
        assertEquals(Phase.Answered(false), run.phase)
        run.advance()
        assertEquals(DailyChallengeRun.Outcome.OUT_OF_HEARTS, run.outcome)
        assertEquals(0, run.pieces)
        assertEquals(listOf(DailyChallengeSet.Missed("nurse", DailyChallengeSet.Missed.Answer.MEANING)), run.missed)
    }

    @Test
    fun noWagerOnAReplayOrWithOnePlaceLeft() {
        val set = sets[0]
        for (run in listOf(
            DailyChallengeRun(set.reordered(), reward = DailyChallengeRun.Reward(1, 0), isReplay = true),
            DailyChallengeRun(set, reward = DailyChallengeRun.Reward(1, 0)),
        )) {
            while (run.phase != Phase.Finished) DailyChallengeDriver.step(run)
            assertEquals(DailyChallengeRun.Outcome.CLEARED, run.outcome)
            assertEquals(1, run.pieces)
        }
        val practice = DailyChallengeRun(set, reward = DailyChallengeRun.Reward(0, 0))
        while (practice.phase != Phase.Finished) DailyChallengeDriver.step(practice)
        assertEquals(0, practice.pieces)
    }

    /** A replay starts at the round the hearts ran out in; the rounds before it count as cleared. */
    @Test
    fun aReplayStartsAtTheRoundTheHeartsRanOutIn() {
        val set = sets[0]
        val first = DailyChallengeRun(set)
        while (first.segment == DailyChallengeSet.Segment.MATCH) DailyChallengeDriver.step(first)
        first.beginSegment()
        while (first.phase != Phase.Finished) {
            val item = (first.question as? DailyChallengeRun.Question.Stress)?.item
            if (item == null || first.phase != Phase.Question) {
                first.advance()
                continue
            }
            first.answerStress((item.stressedIndex + 1) % item.syllables.size)
        }
        assertEquals(DailyChallengeRun.Outcome.OUT_OF_HEARTS, first.outcome)
        assertEquals(DailyChallengeSet.Segment.STRESS, first.lostSegment)

        val start = set.order.indexOf(DailyChallengeSet.Segment.STRESS)
        val replay = DailyChallengeRun(set.reordered(), reward = DailyChallengeRun.Reward(1, 0), isReplay = true, startSegment = start)
        assertEquals(DailyChallengeSet.Segment.STRESS, replay.segment)
        assertEquals(Phase.Intro, replay.phase)
        assertEquals(3, replay.hearts)
        val matched = set.questionCount(DailyChallengeSet.Segment.MATCH).toDouble()
        val total = set.order.sumOf { set.questionCount(it) }.toDouble()
        assertEquals(matched / total, replay.progress, 0.0001)
        while (replay.phase != Phase.Finished) DailyChallengeDriver.step(replay)
        assertEquals(DailyChallengeRun.Outcome.CLEARED, replay.outcome)
        assertEquals(1, replay.pieces)
        assertFalse(replay.events.any { it is PuzzleEvent.Match })
    }

    @Test
    fun aReplayAsksTheSameQuestionsInAnotherOrder() {
        for (set in sets) {
            val again = set.reordered()
            assertEquals(set.pairs.map { it.word }.toSet(), again.pairs.map { it.word }.toSet())
            assertEquals(set.stress.reversed(), again.stress)
            assertNotEquals(set.spelling, again.spelling)
            assertNull(again.wager)
            assertEquals(emptyList<String>(), DailyChallengeLibrary(listOf(again)).validate())
        }
    }

    @Test
    fun aMissedWordShowsTheAnswerToItsOwnQuestion() {
        val set = sets[0]
        val both = DailyChallengeSet(
            1, set.order, listOf(DailyChallengeSet.Pair(word = "fever", meaning = "sốt")) + set.pairs.drop(1), set.stress, set.spelling, null,
        )
        assertEquals("FE · ver", both.answer(DailyChallengeSet.Missed("fever", DailyChallengeSet.Missed.Answer.STRESS)))
        assertEquals("sốt", both.answer(DailyChallengeSet.Missed("fever", DailyChallengeSet.Missed.Answer.MEANING)))
    }

    @Test
    fun theServersRecordingIsFoundForAnyQuestionOfTheWord() {
        val json = """{"id":"q4","word":"expensive","audioUrl":"https://cdn.example.com/expensive.mp3","ipa":"/ɪkˈspensɪv/","syllables":["ex","pen","sive"],"stressedIndex":1}"""
        val item = Json.decodeFromString(DailyChallengeSet.StressItem.serializer(), json)
        val set = DailyChallengeSet(1, listOf(DailyChallengeSet.Segment.STRESS), emptyList(), listOf(item), emptyList(), null)
        assertEquals("https://cdn.example.com/expensive.mp3", set.audioUrl("expensive"))
        assertNull(set.audioUrl("salary"))
        assertEquals(1, set.audioUrls.size)
        // The Lab's sets have none: the device speaks.
        assertTrue(sets.all { it.audioUrls.isEmpty() })
    }

    @Test
    fun aStressQuestionNamesItsMeaningAndTheWagerOnlyHintsAtIt() {
        val stress = """{"id":"q4","word":"record","audioUrl":null,"meaning":"thu âm","partOfSpeech":"verb","ipa":"/rɪˈkɔːrd/","syllables":["rec","ord"],"stressedIndex":1}"""
        val item = Json.decodeFromString(DailyChallengeSet.StressItem.serializer(), stress)
        assertEquals(listOf("thu âm", "verb"), listOf(item.meaning, item.partOfSpeech))

        val wager = """{"id":"q7","word":"prescription","audioUrl":null,"ipa":"/prɪˈskrɪpʃn/","syllables":["pre","scrip","tion"],"stressedIndex":1,"shown":"prescribtion","errors":[{"wrongIndex":7,"fixes":["p","d","t"],"correctFix":"p"}],"context":{"text":"The doctor gave me a prescription.","start":21,"end":33}}"""
        val decoded = Json.decodeFromString(DailyChallengeSet.Wager.serializer(), wager)
        // The stress step marks the word in the sentence (UTF-16 offsets).
        val context = decoded.context!!
        assertEquals("prescription", context.locator.substring(context.text))
        assertNull(decoded.stress.meaning)
        // Older plans and the Lab's sets have neither.
        assertTrue(sets.all { set -> set.stress.all { it.meaning == null } && set.wager?.context == null })
    }

    @Test
    fun eitherLetterOfAnExtraDoubleIsAccepted() {
        val item = sets.flatMap { it.spelling }.first { it.shown == "proffit" }
        assertEquals(setOf(3, 4), item.acceptedIndices)
        val swapped = sets.flatMap { it.spelling }.first { it.shown == "affort" }
        assertEquals(setOf(5), swapped.acceptedIndices)
    }

    @Test
    fun aFixThatAddsALetterIsInvalid() {
        val set = sets[0]
        val missingLetter = DailyChallengeSet.SpellingItem(
            word = "afford", meaning = "đủ tiền mua", shown = "aford", wrongIndex = 1, fixes = listOf("v", "b", "d", "ff", ""), correctFix = "ff",
        )
        val invalid = set.copy(spelling = listOf(missingLetter) + set.spelling.drop(1))
        assertEquals(1, DailyChallengeLibrary(listOf(invalid)).validate().size)
    }

    @Test
    fun aRunSurvivesBeingSavedMidWay() {
        val run = DailyChallengeRun(sets[0])
        repeat(5) { DailyChallengeDriver.step(run) }
        val text = Json.encodeToString(DailyChallengeRun.serializer(), run)
        assertEquals(run, Json.decodeFromString(DailyChallengeRun.serializer(), text))
    }
}

/** iOS `PuzzleTests`. */
class PuzzleTest {
    @Test
    fun theBundledSetIsValid() {
        val set = PuzzleAssets.puzzle
        assertEquals(emptyList<String>(), set.validate())
        assertEquals(114, set.pieceCount)
        assertEquals(listOf(5, 5, 5, 8, 8, 8, 10, 10, 10, 15, 15, 15), set.pictures.map { it.pieces })
    }

    @Test
    fun piecesCoverThePictureOnceAndEachHasItsOwnShape() {
        for (count in PuzzleCut.counts) {
            val cut = PuzzleCut.cut(count)
            assertEquals((0 until count).toList(), cut.pieces.map { it.id })
            var x = 3.3
            while (x < PuzzleCut.SIDE) {
                var y = 3.7
                while (y < PuzzleCut.SIDE) {
                    val owners = cut.pieces.count { it.contains(PuzzleCut.Point(x, y)) }
                    assertEquals("$count pieces at $x, $y", 1, owners)
                    y += 7.3
                }
                x += 7.1
            }
            for (a in cut.pieces) {
                for (b in cut.pieces) {
                    if (b.id <= a.id) continue
                    assertTrue("$count pieces: ${a.id} and ${b.id} look alike", difference(a, b) > 60)
                }
                assertEquals(a.id, cut.place(a.center, emptyList()))
                assertNotEquals(a.id, cut.place(a.center, listOf(a.id)))
            }
        }
    }

    /** Area that only one of the two covers, laid over each other by their cells. */
    private fun difference(a: PuzzleCut.Piece, b: PuzzleCut.Piece): Double {
        val step = 4.0
        var count = 0
        var dx = -80.0
        while (dx <= 80) {
            var dy = -80.0
            while (dy <= 80) {
                val inA = a.contains(PuzzleCut.Point(a.center.x + dx, a.center.y + dy))
                if (inA != b.contains(PuzzleCut.Point(b.center.x + dx, b.center.y + dy))) count += 1
                dy += step
            }
            dx += step
        }
        return count * step * step
    }

    @Test
    fun onlyTrayPiecesFitAndTheSubjectComesLast() {
        val set = PuzzleAssets.puzzle
        val progress = PuzzleProgress(set)
        assertEquals(listOf(3, 2, 4), progress.tray)
        assertNull("Nothing earned yet", progress.place(3, 3, set))

        progress.earn(2, set)
        assertNull("Not in the tray", progress.place(1, 1, set))
        assertEquals(false, progress.place(2, 3, set))
        assertEquals(2, progress.waiting)
        assertEquals(true, progress.place(2, 2, set))
        // The new piece lies where the placed one was; the others stay.
        assertEquals(listOf(3, 0, 4), progress.tray)
        assertEquals(true, progress.place(4, 4, set))
        assertEquals(listOf(3, 0, 1), progress.tray)
        assertEquals(0, progress.waiting)
    }

    @Test
    fun twoPiecesCanFinishOnePictureAndBeginTheNext() {
        val set = PuzzleAssets.puzzle
        val progress = PuzzleProgress(set)
        progress.skipAhead(wholeSet = false, set = set)
        progress.earn(1, set)
        assertEquals(2, progress.waiting)
        assertEquals(true, progress.place(1, 1, set))
        assertEquals(1, progress.completedCount(set))
        assertEquals(1, progress.current(set))
        assertEquals(true, progress.place(3, 3, set))
        assertEquals(listOf(3), progress.placed(1))
    }

    @Test
    fun noMorePiecesThanPlaces() {
        val set = PuzzleAssets.puzzle
        val progress = PuzzleProgress(set)
        progress.skipAhead(wholeSet = true, set = set)
        assertEquals(0, progress.remaining(set))
        progress.earn(2, set)
        assertEquals(1, progress.waiting)
        val last = progress.tray.first()
        assertEquals(true, progress.place(last, last, set))
        assertNull(progress.current(set))
        assertEquals(emptyList<Int>(), progress.tray)
        assertNotNull(progress)
    }
}
