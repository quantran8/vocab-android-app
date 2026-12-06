package com.syll.network

import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.domain.dailychallenge.PuzzleState
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Puzzle Challenge endpoints (FRONTEND_FLOW §19) and their lenient decoding. */
class LiveVocabApiPuzzleTest {
    private lateinit var server: MockWebServer
    private lateinit var api: LiveVocabApi

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val tokens = InMemoryTokenStore(AuthTokens("access", "refresh", System.currentTimeMillis() + 3_600_000))
        api = LiveVocabApi(ApiClient(baseUrl = server.url("/").toString(), tokens = tokens, pause = {}))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun enqueue(body: String) {
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))
    }

    @Test
    fun everyPuzzleCallUsesItsRoute() = runBlocking {
        enqueue(
            """{"state":"replay","turnId":"t1","replayRequiresAd":true,"replaySegment":"stress","waitingPieces":0,
               "set":{"id":"2027","isComplete":false,"pictures":[{"picture":1,"pieces":5,"placed":[3],"imageUrl":"https://cdn/p1.jpg"}],
                      "current":{"picture":1,"tray":[2,4,0]}}}""",
        )
        enqueue("""{"state":"sparkly"}""")
        val plan = """{"turnId":"t1","attemptId":"a1","kind":"replay","rules":{"hearts":3,"visiblePairs":4,"heardFirst":4},
               "reward":{"pieces":1,"wagerPieces":0},"order":["match","stress","spelling"],"match":[],"stress":[],"spelling":[],
               "wager":null,"notice":{"repeatsWords":false,"isShort":true},"startSegment":"stress"}"""
        enqueue(plan)
        enqueue(plan)
        enqueue("""{"result":{"outcome":"cleared","heartsLeft":2,"pieces":1,"waitingPieces":1,"canReplay":false}}""")
        enqueue("""{"waitingPieces":0,"pictureCompleted":false,"setCompleted":false,"current":{"picture":1,"tray":[2,4]}}""")
        enqueue("""{"sets":[]}""")

        val overview = api.puzzleOverview()
        assertEquals(PuzzleState.REPLAY, overview.state)
        assertEquals(DailyChallengeSet.Segment.STRESS, overview.replaySegment)
        assertEquals(listOf(2, 4, 0), overview.set?.current?.tray)
        assertEquals("an unknown state hides the game", PuzzleState.HIDDEN, api.puzzleOverview().state)
        val opened = api.openPuzzleTurn()
        assertEquals(1, opened.startIndex)
        api.replayPuzzleTurn("t1", grant = null)
        val body = """{"endedAt":"2026-12-06T00:00:00.000Z","events":[]}""".toByteArray()
        assertEquals(1, api.commitPuzzleAttempt("a1", body).result.waitingPieces)
        assertEquals(listOf(2, 4), api.placePuzzlePiece("2027", picture = 1, piece = 3).current?.tray)
        assertEquals(0, api.puzzleCollection().sets.size)

        assertEquals("GET /v1/me/puzzle", server.takeRequest().let { "${it.method} ${it.path}" })
        server.takeRequest()
        server.takeRequest().let {
            assertEquals("POST /v1/puzzle/turns", "${it.method} ${it.path}")
            assertEquals("{}", it.body.readUtf8())
        }
        server.takeRequest().let {
            assertEquals("POST /v1/puzzle/turns/t1/replay", "${it.method} ${it.path}")
            assertEquals("{}", it.body.readUtf8())
        }
        server.takeRequest().let {
            assertEquals("POST /v1/puzzle/attempts/a1/commit", "${it.method} ${it.path}")
            assertArrayEquals(body, it.body.readByteArray())
        }
        server.takeRequest().let {
            assertEquals("POST /v1/puzzle/placements", "${it.method} ${it.path}")
            assertEquals("""{"setId":"2027","picture":1,"piece":3}""", it.body.readUtf8())
        }
        assertEquals("GET /v1/me/puzzle/collection", server.takeRequest().let { "${it.method} ${it.path}" })
        assertNull(opened.wager)
    }
}
