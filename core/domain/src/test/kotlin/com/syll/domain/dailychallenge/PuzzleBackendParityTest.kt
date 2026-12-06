package com.syll.domain.dailychallenge

import com.syll.domain.dailychallenge.DailyChallengeRun.Phase
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.Instant

/**
 * iOS `PuzzleBackendParityTests`: cross-checks [DailyChallengeRun] against the backend's `replayEvents`
 * (`src/modules/puzzle/domain/replay-events.ts`): every accepted case of `test/fixtures/puzzle-replay.json` is played
 * through the run, which must end the same way and send the same events. Copy the fixture (`puzzle_replay.json`) again
 * whenever the backend's rules change.
 */
class PuzzleBackendParityTest {
    @Serializable
    private data class Plan(
        val rules: DailyChallengeRun.Rules,
        val reward: DailyChallengeRun.Reward,
        val order: List<DailyChallengeSet.Segment>,
        val match: List<DailyChallengeSet.Pair>,
        val stress: List<DailyChallengeSet.StressItem>,
        val spelling: List<DailyChallengeSet.SpellingItem>,
        val wager: DailyChallengeSet.Wager? = null,
        /** A replay's first round; the rounds before it stay cleared. */
        val startSegment: DailyChallengeSet.Segment? = null,
    )

    @Serializable
    private data class Case(val name: String, val result: Result? = null) {
        @Serializable
        data class Result(val outcome: String, val heartsLeft: Int, val pieces: Int)
    }

    @Serializable
    private data class Replay(val plan: Plan, val cases: List<Case>)

    @Serializable
    private data class Fixture(val plan: Plan, val cases: List<Case>, val replay: Replay)

    private val json = Json { ignoreUnknownKeys = true }
    private val text = checkNotNull(javaClass.classLoader.getResource("puzzle_replay.json")).readText()
    private val fixture = json.decodeFromString(Fixture.serializer(), text)
    private val raw = json.parseToJsonElement(text).jsonObject

    @Test
    fun theRunEndsLikeTheServerAndSendsTheSameEvents() {
        val played = check(fixture.plan, fixture.cases, raw.getValue("cases").jsonArray, isReplay = false)
        assertTrue(played > 5)
    }

    /** The replay starts at the round the hearts ran out in, with full hearts; events of the rounds before it are refused. */
    @Test
    fun aReplayStartsAtTheLostRoundLikeTheServer() {
        assertNotNull(fixture.replay.plan.startSegment)
        val rawCases = raw.getValue("replay").jsonObject.getValue("cases").jsonArray
        assertEquals(2, check(fixture.replay.plan, fixture.replay.cases, rawCases, isReplay = true))
    }

    private fun check(plan: Plan, cases: List<Case>, rawCases: JsonArray, isReplay: Boolean): Int {
        val content = DailyChallengeSet(0, plan.order, plan.match, plan.stress, plan.spelling, plan.wager)
        val start = plan.startSegment?.let { plan.order.indexOf(it) } ?: 0
        var played = 0
        cases.forEachIndexed { index, item ->
            val expected = item.result ?: return@forEachIndexed
            val events = rawCases[index].jsonObject.getValue("events").jsonArray.map { it.jsonObject }
            val run = DailyChallengeRun(content, plan.rules, plan.reward, isReplay = isReplay, startSegment = start)
            for (event in events) play(event, run, item.name)
            settle(run)
            while (run.phase != Phase.Finished && run.phase is Phase.Answered) run.advance()
            if (run.phase is Phase.WagerAnswered) run.advance()
            assertEquals(item.name, Phase.Finished, run.phase)
            assertEquals(item.name, expected.outcome, run.outcome?.wire)
            assertEquals(item.name, expected.heartsLeft, run.hearts)
            assertEquals(item.name, expected.pieces, run.pieces)

            val body = PuzzleCommitBody(Instant.EPOCH, emptyMap(), run.events).encoded()
            val sent = json.parseToJsonElement(body.toString(Charsets.UTF_8)).jsonObject.getValue("events").jsonArray
            assertEquals(item.name, JsonArray(events), sent)
            played += 1
        }
        return played
    }

    /** Moves past the moments that wait for time: segment intros and answers on screen. */
    private fun settle(run: DailyChallengeRun) {
        repeat(20) {
            when (val phase = run.phase) {
                Phase.Intro -> run.beginSegment()
                is Phase.Answered -> if (!run.isOutOfHearts) run.advance() else return
                Phase.WagerSpelled -> run.advance()
                else -> return
            }
        }
    }

    private fun play(event: JsonObject, run: DailyChallengeRun, name: String) {
        settle(run)
        val index = (event["letterIndex"] ?: event["syllableIndex"])?.jsonPrimitive?.int ?: 0
        when (event["type"]?.jsonPrimitive?.content) {
            "match" -> {
                val wordId = event.getValue("wordQuestionId").jsonPrimitive.content
                val meaningId = event.getValue("meaningQuestionId").jsonPrimitive.content
                val word = run.wordSlots.indexOfFirst { slot -> slot?.let { run.content.pairs[it].id } == wordId }
                val meaning = run.meaningSlots.indexOfFirst { slot -> slot?.let { run.content.pairs[it].id } == meaningId }
                assertTrue(name, word >= 0 && meaning >= 0)
                assertNotNull(name, run.match(word, meaning))
            }
            "stress", "wager_stress" -> assertNotNull(name, run.answerStress(index))
            "spelling" -> {
                assertNotNull(name, run.tapLetter(index))
                event["fix"]?.jsonPrimitive?.content?.let { assertNotNull(name, run.pickFix(it)) }
            }
            "wager" -> {
                if (run.phase is Phase.Answered) run.advance()
                run.decideWager(event["accepted"]?.jsonPrimitive?.boolean ?: false)
            }
            "wager_letter" -> {
                assertNotNull(name, run.tapWagerLetter(index))
                assertNotNull(name, run.pickWagerFix(event["fix"]?.jsonPrimitive?.content ?: ""))
            }
            "wager_word_done" -> assertNotNull(name, run.confirmWagerWord())
            else -> fail("Unknown event in $name")
        }
    }
}
