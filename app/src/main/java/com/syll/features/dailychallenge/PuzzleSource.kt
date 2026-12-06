package com.syll.features.dailychallenge

import com.syll.data.KeyValueStore
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.dailychallenge.PuzzleAttemptPlan
import com.syll.domain.dailychallenge.PuzzleBoard
import com.syll.domain.dailychallenge.PuzzleProgress
import com.syll.domain.dailychallenge.PuzzleSet
import com.syll.domain.dailychallenge.PuzzleState
import com.syll.network.ApiError
import com.syll.network.VocabApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** iOS `PuzzleSnapshot`: the state the main screen and the cards start from. */
data class PuzzleSnapshot(
    val state: PuzzleState,
    val wordsNeeded: Int = 0,
    /** Null when nothing is counted. */
    val studyDaysNeeded: Int? = null,
    val studyTodayCounts: Boolean = false,
    val turnId: String? = null,
    val replayRequiresAd: Boolean = false,
    /** The round a replay would start at; null when the whole turn is replayed (an older backend). */
    val replaySegment: DailyChallengeSet.Segment? = null,
    val waitingPieces: Int = 0,
    /** The set shown; null until one is released. */
    val board: PuzzleBoard? = null,
)

/** iOS `PuzzleTurnPlan`: the questions of one attempt. */
data class PuzzleTurnPlan(
    val turnId: String,
    val attemptId: String,
    val isReplay: Boolean,
    val content: DailyChallengeSet,
    val rules: DailyChallengeRun.Rules,
    val reward: DailyChallengeRun.Reward,
    val notice: PuzzleAttemptPlan.Notice = PuzzleAttemptPlan.Notice(repeatsWords = false, isShort = false),
    /** A replay's first round, as an index into the content's order. */
    val startSegment: Int = 0,
)

data class PuzzleCommitResult(val pieces: Int, val waitingPieces: Int, val canReplay: Boolean)

enum class PuzzleReplayGrant(val raw: String) {
    AD("ad"),
    AD_UNAVAILABLE("ad_unavailable"),
}

/** iOS `PuzzleSource`: where turns, commits and pieces come from: the Lab's own on-device rules, or the server. */
interface PuzzleSource {
    suspend fun snapshot(): PuzzleSnapshot
    /** Opens the ready turn, or returns the attempt still open. */
    suspend fun openTurn(): PuzzleTurnPlan
    suspend fun replay(turnId: String, grant: PuzzleReplayGrant?): PuzzleTurnPlan
    /** [body] is sent as is: a retry repeats the first bytes. [run] is the Lab's only source of truth. */
    suspend fun commit(attemptId: String, body: ByteArray, run: DailyChallengeRun): PuzzleCommitResult
    /** The tray of the current picture afterwards. */
    suspend fun place(setId: String, picture: Int, piece: Int): List<Int>
    /** Every set begun, newest first. */
    suspend fun collection(): List<PuzzleBoard>
}

/** iOS `LivePuzzleSource`: the server. */
class LivePuzzleSource(private val api: VocabApi) : PuzzleSource {
    override suspend fun snapshot(): PuzzleSnapshot {
        val overview = api.puzzleOverview()
        return PuzzleSnapshot(
            state = overview.state,
            wordsNeeded = overview.wordsNeeded ?: 0,
            studyDaysNeeded = overview.studyDaysNeeded,
            studyTodayCounts = overview.studyTodayCounts ?: false,
            turnId = overview.turnId,
            replayRequiresAd = overview.replayRequiresAd ?: false,
            replaySegment = if (overview.state == PuzzleState.REPLAY) overview.replaySegment else null,
            waitingPieces = overview.waitingPieces ?: 0,
            board = overview.set?.let { PuzzleBoard.from(it) },
        )
    }

    override suspend fun openTurn(): PuzzleTurnPlan = plan(api.openPuzzleTurn())

    override suspend fun replay(turnId: String, grant: PuzzleReplayGrant?): PuzzleTurnPlan =
        plan(api.replayPuzzleTurn(turnId, grant?.raw))

    override suspend fun commit(attemptId: String, body: ByteArray, run: DailyChallengeRun): PuzzleCommitResult {
        val result = api.commitPuzzleAttempt(attemptId, body).result
        return PuzzleCommitResult(result.pieces, result.waitingPieces, result.canReplay)
    }

    override suspend fun place(setId: String, picture: Int, piece: Int): List<Int> =
        api.placePuzzlePiece(setId, picture + 1, piece).current?.tray ?: emptyList()

    override suspend fun collection(): List<PuzzleBoard> = api.puzzleCollection().sets.map { PuzzleBoard.from(it) }

    private fun plan(plan: PuzzleAttemptPlan) = PuzzleTurnPlan(
        turnId = plan.turnId, attemptId = plan.attemptId, isReplay = plan.isReplay, content = plan.content,
        rules = plan.rules, reward = plan.reward, notice = plan.notice, startSegment = plan.startIndex,
    )
}

/**
 * iOS `LabPuzzleSource`: the Practice Lab's trial: the bundled sets one after another, no study days, a sample ad,
 * and one demo painting cut into the set's pictures.
 */
class LabPuzzleSource(
    private val sets: List<DailyChallengeSet>,
    val puzzle: PuzzleSet,
    private val storage: KeyValueStore? = null,
) : PuzzleSource {
    @Serializable
    private data class Saved(
        val turnsPlayed: Int = 0,
        val canReplay: Boolean = false,
        /** The round the last first try ran out of hearts in. Optional: older saves lack it. */
        val replaySegment: DailyChallengeSet.Segment? = null,
        val isPremium: Boolean = false,
        val openAttempt: String? = null,
        val progress: PuzzleProgress,
    )

    private var saved: Saved = storage?.getString(KEY)?.let { runCatching { json.decodeFromString(Saved.serializer(), it) }.getOrNull() }
        ?: Saved(progress = PuzzleProgress(puzzle))

    val isAvailable: Boolean get() = sets.isNotEmpty() && puzzle.pictures.isNotEmpty()

    var isPremium: Boolean
        get() = saved.isPremium
        set(value) {
            saved = saved.copy(isPremium = value)
            save()
        }

    val board: PuzzleBoard
        get() = PuzzleBoard(
            id = puzzle.id,
            pictures = puzzle.pictures.mapIndexed { index, picture ->
                val placed = saved.progress.placed(index)
                val reached = index <= saved.progress.completedCount(puzzle)
                PuzzleBoard.Picture(
                    pieces = picture.pieces, placed = placed, art = if (reached) PuzzleArt.Demo(picture.crop) else null,
                    names = if (placed.size == picture.pieces) picture.names else null,
                )
            },
            tray = saved.progress.tray,
        )

    override suspend fun snapshot(): PuzzleSnapshot {
        val state = when {
            saved.progress.waiting > 0 -> PuzzleState.PIECE
            saved.canReplay -> PuzzleState.REPLAY
            else -> PuzzleState.READY
        }
        return PuzzleSnapshot(
            // Like the server: a turn id only for an attempt still open or a turn to replay, so a fresh turn reads as ready.
            state = state,
            turnId = if (saved.canReplay || saved.openAttempt != null) "lab-${saved.turnsPlayed - if (saved.canReplay) 1 else 0}" else null,
            replayRequiresAd = !saved.isPremium,
            replaySegment = if (saved.canReplay) saved.replaySegment else null, waitingPieces = saved.progress.waiting, board = board,
        )
    }

    override suspend fun openTurn(): PuzzleTurnPlan {
        val content = content(saved.turnsPlayed) ?: throw ApiError.InvalidResponse
        saved = saved.copy(canReplay = false, openAttempt = "lab-${saved.turnsPlayed}-first")
        save()
        return PuzzleTurnPlan(
            turnId = "lab-${saved.turnsPlayed}", attemptId = saved.openAttempt ?: "", isReplay = false, content = content,
            rules = DailyChallengeRun.Rules(), reward = reward(first = true),
        )
    }

    override suspend fun replay(turnId: String, grant: PuzzleReplayGrant?): PuzzleTurnPlan {
        val content = content(saved.turnsPlayed - 1)?.reordered()
        if (!saved.canReplay || content == null) throw ApiError.InvalidResponse
        saved = saved.copy(canReplay = false, openAttempt = "lab-${saved.turnsPlayed - 1}-replay")
        save()
        // From the round the hearts ran out in; the rounds before it stay cleared.
        return PuzzleTurnPlan(
            turnId = turnId, attemptId = saved.openAttempt ?: "", isReplay = true, content = content,
            rules = DailyChallengeRun.Rules(), reward = reward(first = false),
            startSegment = saved.replaySegment?.let { content.order.indexOf(it).takeIf { index -> index >= 0 } } ?: 0,
        )
    }

    override suspend fun commit(attemptId: String, body: ByteArray, run: DailyChallengeRun): PuzzleCommitResult {
        if (saved.openAttempt != attemptId) throw ApiError.InvalidResponse
        saved.progress.earn(run.pieces, puzzle)
        saved = saved.copy(openAttempt = null)
        if (!run.isReplay) {
            val canReplay = run.outcome == DailyChallengeRun.Outcome.OUT_OF_HEARTS && run.earnsPieces
            saved = saved.copy(
                turnsPlayed = saved.turnsPlayed + 1, canReplay = canReplay, replaySegment = if (canReplay) run.lostSegment else null,
            )
        }
        save()
        return PuzzleCommitResult(run.pieces, saved.progress.waiting, saved.canReplay)
    }

    override suspend fun place(setId: String, picture: Int, piece: Int): List<Int> {
        if (saved.progress.place(piece, piece, puzzle) != true) throw ApiError.InvalidResponse
        save()
        return saved.progress.tray
    }

    override suspend fun collection(): List<PuzzleBoard> = listOf(board)

    /** Lets the second try go: the next turn is open at once. */
    fun skipReplay() {
        saved = saved.copy(canReplay = false)
        save()
    }

    /** One place left in the current picture, or in the whole set, and a piece to put there. */
    fun skipAhead(wholeSet: Boolean) {
        saved.progress.skipAhead(wholeSet = wholeSet, set = puzzle)
        save()
    }

    /** Clears pieces and turns. */
    fun startOver() {
        saved = Saved(isPremium = saved.isPremium, progress = PuzzleProgress(puzzle))
        save()
    }

    fun content(turn: Int): DailyChallengeSet? = if (sets.isEmpty()) null else sets[turn % sets.size]

    private fun reward(first: Boolean): DailyChallengeRun.Reward {
        val left = saved.progress.remaining(puzzle)
        return DailyChallengeRun.Reward(pieces = minOf(1, left), wagerPieces = if (first && left >= 2) 2 else 0)
    }

    private fun save() {
        storage?.putString(KEY, json.encodeToString(Saved.serializer(), saved))
    }

    private companion object {
        const val KEY = "puzzleChallenge.lab"
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    }
}
