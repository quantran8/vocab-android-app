package com.syll.features.dailychallenge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.data.KeyValueStore
import com.syll.designsystem.motion.MotionTokens
import com.syll.domain.dailychallenge.DailyChallengeRun
import com.syll.domain.dailychallenge.DailyChallengeRun.Phase
import com.syll.domain.dailychallenge.DailyChallengeSet
import com.syll.domain.dailychallenge.PuzzleAttemptPlan
import com.syll.domain.dailychallenge.PuzzleBoard
import com.syll.domain.dailychallenge.PuzzleCommitBody
import com.syll.domain.dailychallenge.PuzzleState
import com.syll.features.ads.NoRewardedAds
import com.syll.features.ads.RewardedAdProviding
import com.syll.features.ads.RewardedAdResult
import com.syll.network.asApiError
import com.syll.platform.AudioClipPlaying
import com.syll.platform.FeedbackProviding
import com.syll.platform.SoundEffectsPlaying
import com.syll.platform.SpeechProviding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.util.logging.Logger

/**
 * iOS `DailyChallengeStore`: the Puzzle Challenge (ios_app docs/daily-challenge.md; flow 10 of docs/ui-mockup.html).
 * The rules of a run are in [DailyChallengeRun]; turns, commits and pieces come from a [PuzzleSource]: the server, or
 * the Practice Lab's on-device trial. This adds the screens, pacing, sound and speech, and keeps an unfinished run and
 * an unsent commit on the device.
 *
 * [scope] outlives every screen (the app's scope): commits, placements and the timed steps run there.
 */
class DailyChallengeStore(
    private val source: PuzzleSource,
    private val haptics: FeedbackProviding,
    private val sounds: SoundEffectsPlaying,
    private val speech: SpeechProviding,
    private val scope: CoroutineScope,
    ads: RewardedAdProviding? = null,
    /** The server's recordings of each word; the device's voice when there is none or it fails. */
    private val audio: AudioClipPlaying? = null,
    private val storage: KeyValueStore? = null,
    private val now: () -> Instant = Instant::now,
) {
    enum class Screen {
        /** [COLLECTION] is a screen only when the game opens on it (from the Profile); from the main screen it is a sheet. */
        HOME, PLAYING, SAVING, PLACING, SET_COMPLETE, RESULTS, COLLECTION
    }

    /** What the learner can do next, most urgent first. */
    sealed interface Status {
        data object Hidden : Status
        data class Locked(val wordsNeeded: Int) : Status
        data object PlacePiece : Status
        data object InProgress : Status
        data object Ready : Status
        data class Replay(val needsAd: Boolean) : Status
        /** [days] is null when nothing is counted (the challenge turned off). */
        data class Waiting(val days: Int?, val studyTodayCounts: Boolean) : Status
    }

    /** [NOT_SAVED]: the server refused a piece shown as placed, which is back in the tray. */
    enum class PlacingHint { WRONG_PLACE, SHOWN_PLACE, NOT_SAVED }

    /** A finished run whose result hasn't reached the server yet. */
    enum class Saving { SENDING, FAILED }

    /** A piece placed on screen whose placement hasn't reached the server yet. */
    @Serializable
    private data class Placement(
        val setId: String,
        /** From 0, as on screen. */
        val picture: Int,
        val piece: Int,
    )

    /** One finished run, kept for the Lab trial's log. */
    @Serializable
    data class Entry(
        val setId: Int,
        val isReplay: Boolean,
        /** ISO 8601. */
        val date: String,
        val outcome: DailyChallengeRun.Outcome,
        val pieces: Int,
        val heartsLeft: Int,
        /** Letters that were wrong in the wagered word; null when it wasn't played. */
        val wagerErrors: Int? = null,
        val missed: List<DailyChallengeSet.Missed>,
        val segmentSeconds: Map<String, Double>,
    )

    @Serializable
    private data class ActiveRun(val run: DailyChallengeRun, val attemptId: String, val segmentSeconds: Map<String, Double> = emptyMap())

    /** Encoded once: a retry sends the same bytes (kept as the UTF-8 text they are). */
    @Serializable
    private data class Pending(val attemptId: String, val body: String, val run: DailyChallengeRun)

    @Serializable
    private data class Saved(
        val active: ActiveRun? = null,
        val pending: Pending? = null,
        val entries: List<Entry> = emptyList(),
        /** Kept until the server answers, so a placement is never undone by a lost connection. */
        val unsentPlacements: List<Placement> = emptyList(),
    )

    /** How long an answer stays on screen, in seconds (docs/daily-challenge.md §2). */
    private class Pace(run: DailyChallengeRun, correct: Boolean) {
        /** Read after the answer's sound has faded; null when hearing it adds nothing. */
        var word: String? = null
        var readAfter = 0.0
        val hold: Double

        init {
            when {
                run.phase is Phase.WagerAnswered -> {
                    word = run.content.wager?.word
                    readAfter = if (correct) 0.9 else 0.35
                    hold = 1.9
                }
                run.phase == Phase.WagerSpelled -> hold = 0.9
                else -> when (val question = run.question) {
                    is DailyChallengeRun.Question.Stress -> {
                        word = if (correct && run.isHeardFirst) null else question.item.word
                        hold = if (correct) (if (run.isHeardFirst) 0.6 else 1.1) else 1.9
                        readAfter = 0.35
                    }
                    is DailyChallengeRun.Question.Spelling -> {
                        word = if (correct) null else question.item.word
                        hold = if (correct) 0.75 else 1.9
                        readAfter = 0.35
                    }
                    null -> hold = 0.7
                }
            }
        }
    }

    private val ads: RewardedAdProviding = ads ?: NoRewardedAds
    val isLab: Boolean = source is LabPuzzleSource
    private val key = if (source is LabPuzzleSource) "puzzleChallenge.trial" else "puzzleChallenge.live"

    private var saved by mutableStateOf(
        storage?.getString(key)?.let { runCatching { json.decodeFromString(Saved.serializer(), it) }.getOrNull() } ?: Saved(),
    )

    var screen by mutableStateOf(Screen.HOME)
        private set
    /** Null until the first load answers. */
    var snapshot by mutableStateOf<PuzzleSnapshot?>(null)
        private set
    var loadFailed by mutableStateOf(false)
        private set
    /** The questions of the ready turn, fetched when the main screen opens (that freezes them on the server). */
    var prepared by mutableStateOf<PuzzleTurnPlan?>(null)
        private set
    var isOpening by mutableStateOf(false)
        private set
    var openFailed by mutableStateOf(false)
        private set
    var saving by mutableStateOf<Saving?>(null)
        private set
    /** Every set begun, newest first, for the collection. */
    var collection by mutableStateOf<List<PuzzleBoard>?>(null)
        private set
    var collectionFailed by mutableStateOf(false)
        private set
    /** The collection's year chip; null shows the newest set. */
    var collectionYear by mutableStateOf<String?>(null)
    /** The collection as a full-screen dialog over the main screen ("See all"). */
    var isCollectionPresented by mutableStateOf(false)
    /** The run behind the results screen. */
    var finishedRun by mutableStateOf<DailyChallengeRun?>(null)
        private set
    /** A first try that ran out of hearts, its last answer still on screen while the result is saved and the replay offered (10.8a). */
    var frozenRun by mutableStateOf<DailyChallengeRun?>(null)
        private set
    /** The replay sheet over the last answer: shown once, right after the first try runs out of hearts. */
    var offersReplay by mutableStateOf(false)
        private set
    /** The run as shown before its last [advance], which may finish it. */
    private var lastShownRun: DailyChallengeRun? = null
    /** The Lab's stand-in for the rewarded ad. */
    var isShowingAd by mutableStateOf(false)
        private set
    /** Bumped when the stressed syllable should swell: with the word being read, or at once if it was heard before. */
    var stressCueCount by mutableIntStateOf(0)
        private set

    // Placing
    /** Face-down pieces where they lie; null is a place freed by the last piece, until the next one arrives. */
    var tray by mutableStateOf<List<Int?>>(emptyList())
        private set
    var hint by mutableStateOf<PlacingHint?>(null)
        private set
    /** The piece turning over, or the last one that did. */
    var freshPiece by mutableStateOf<Int?>(null)
        private set
    /** A picture just finished, on screen until "Continue". */
    var completedPicture by mutableStateOf<Int?>(null)
        private set
    var celebratesPicture by mutableStateOf(false)
        private set
    var placedCount by mutableIntStateOf(0)
        private set
    private var lastPicture = 0
    private var misses by mutableStateOf<Map<Int, Int>>(emptyMap())
    private var isSendingPlacements = false
    /** The last word read, so only its own sound button moves. */
    private var spokenWord by mutableStateOf<String?>(null)
    /**
     * Bumped by [say] and [stopVoice]: a recording called off while it loads also answers "not played", which is no
     * reason to read the word with the device's voice.
     */
    private var voiceRequest = 0

    private var segmentStartedAt: Instant? = null
    /** The timed step in progress (intro, reading a word, the wager's pulse). At most one. */
    private var flow: Job? = null

    // State

    val lab: LabPuzzleSource? get() = source as? LabPuzzleSource
    val run: DailyChallengeRun? get() = saved.active?.run
    val board: PuzzleBoard? get() = snapshot?.board
    val entries: List<Entry> get() = saved.entries
    val canSpeak: Boolean get() = speech.isAvailable || audio?.canPlay == true

    /** Whether this word is heard right now, read by the game itself or after a tap. */
    fun isSpeaking(word: String): Boolean = spokenWord == word && (speech.isSpeaking || audio?.isPlaying == true)

    val status: Status
        get() {
            val snapshot = snapshot ?: return if (saved.active == null) Status.Hidden else Status.InProgress
            if (snapshot.waitingPieces > 0) return Status.PlacePiece
            if (saved.active != null) return Status.InProgress
            return when (snapshot.state) {
                PuzzleState.HIDDEN -> Status.Hidden
                // The last piece was just placed here and the server's next state hasn't arrived yet: nothing is left to place.
                PuzzleState.PIECE -> if (snapshot.studyDaysNeeded == 0) {
                    Status.Ready
                } else {
                    Status.Waiting(snapshot.studyDaysNeeded, snapshot.studyTodayCounts)
                }
                PuzzleState.READY -> if (snapshot.turnId == null) Status.Ready else Status.InProgress
                PuzzleState.REPLAY -> Status.Replay(snapshot.replayRequiresAd)
                PuzzleState.LOCKED -> Status.Locked(snapshot.wordsNeeded)
                PuzzleState.WAITING -> Status.Waiting(snapshot.studyDaysNeeded, snapshot.studyTodayCounts)
            }
        }

    val isSetComplete: Boolean get() = board?.isComplete ?: false

    /** The picture on the main screen: the one in progress, or the last once the set is complete. */
    val currentPicture: Int get() = board?.current ?: maxOf(0, (board?.pictures?.size ?: 1) - 1)

    /** The picture on the placing screen: it stays after its last piece, until the learner goes on. */
    val shownPicture: Int get() = completedPicture ?: if ((snapshot?.waitingPieces ?: 0) == 0) lastPicture else currentPicture

    /** The questions of the turn in progress, or of the ready one. */
    val upcoming: DailyChallengeSet? get() = saved.active?.run?.content ?: prepared?.content

    val upcomingHasWager: Boolean
        get() {
            saved.active?.run?.let { return it.content.wager != null && it.reward.wagerPieces > 0 && !it.isReplay }
            return prepared?.let { it.content.wager != null && it.reward.wagerPieces > 0 } ?: false
        }

    val notice: PuzzleAttemptPlan.Notice? get() = prepared?.notice

    /** The round a replay starts at; null when the whole turn is replayed (an older backend). */
    val replaySegment: DailyChallengeSet.Segment?
        get() = if (status is Status.Replay) snapshot?.replaySegment else null

    /** The place to light up: the learner has missed with this piece often enough. */
    val shownPlace: Int? get() = tray.filterNotNull().firstOrNull { (misses[it] ?: 0) >= MISSES_BEFORE_HELP }

    var isPremium: Boolean
        get() = lab?.isPremium ?: false
        set(value) {
            lab?.isPremium = value
            scope.launch { refresh() }
        }

    /** Plain JSON for a tester to send back; it holds no account data. */
    val trialLog: String get() = prettyJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), saved.entries)

    // Loading

    /** For Home and the Profile: sends a waiting result first, then reads the state. A failed load keeps what was shown. */
    suspend fun refresh() {
        if (saved.pending != null && saving == null) sendPending()
        sendPlacements()
        try {
            val next = source.snapshot()
            apply(withUnsentPlacements(next))
            loadFailed = false
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            loadFailed = snapshot == null
        }
    }

    private fun apply(next: PuzzleSnapshot) {
        val pictureChanged = next.board?.current != snapshot?.board?.current || next.board?.id != snapshot?.board?.id
        snapshot = next
        tray = if (pictureChanged) next.board?.tray ?: emptyList() else steady(tray, next.board?.tray ?: emptyList())
    }

    // Opening and leaving

    /** The main screen opened: a ready turn is fetched now, which freezes its questions. */
    suspend fun open(at: Screen = Screen.HOME) {
        sounds.prepareCues(Cue.all)
        goHome()
        if (at == Screen.COLLECTION) showCollection()
        refresh()
        // Only the main screen freezes a turn; looking at the collection doesn't.
        if (at == Screen.HOME) prepare()
    }

    private suspend fun prepare() {
        if (!(status == Status.Ready || (status == Status.InProgress && saved.active == null)) || prepared != null) return
        try {
            prepared = source.openTurn()
            openFailed = false
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            handle(error)
        }
    }

    fun show(screen: Screen) {
        this.screen = screen
    }

    fun goHome() {
        stopFlow()
        finishedRun = null
        frozenRun = null
        offersReplay = false
        celebratesPicture = false
        screen = Screen.HOME
    }

    /** "See all" on the main screen: the collection as a full-screen dialog over it. */
    fun presentCollection() {
        isCollectionPresented = true
        loadCollection()
    }

    /** The game opened on the collection (from the Profile). */
    fun showCollection() {
        screen = Screen.COLLECTION
        loadCollection()
    }

    /** Opens on the newest set. */
    private fun loadCollection() {
        collectionYear = null
        scope.launch {
            try {
                collection = source.collection()
                collectionFailed = false
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                collectionFailed = collection == null
            }
        }
    }

    /** The main screen's action when there is something to play. */
    suspend fun play() {
        if (status != Status.Ready && status != Status.InProgress) return
        isOpening = true
        try {
            val plan = prepared ?: source.openTurn()
            prepared = null
            val active = saved.active
            saved = if (active != null && active.attemptId == plan.attemptId) {
                // Answers already given are counted, so a run left on one goes on to what follows.
                val run = active.run.copy().also { it.advance() }
                saved.copy(active = active.copy(run = run))
            } else {
                saved.copy(active = ActiveRun(run(plan), plan.attemptId))
            }
            openFailed = false
            startPlaying()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            handle(error)
        } finally {
            isOpening = false
        }
    }

    /** The word's own recording when there is one, else the device's voice. */
    private fun say(word: String) {
        spokenWord = word
        voiceRequest += 1
        val request = voiceRequest
        val content = saved.active?.run?.content ?: finishedRun?.content
        val url = content?.audioUrl(word)
        val audio = audio
        if (url == null || audio == null || !audio.canPlay) {
            speech.speak(word)
            return
        }
        scope.launch {
            if (request != voiceRequest) return@launch
            val played = audio.play(url)
            if (!played && request == voiceRequest) speech.speak(word)
        }
    }

    private fun stopVoice() {
        voiceRequest += 1
        speech.stop()
        audio?.stop()
    }

    private fun startPlaying() {
        val urls = saved.active?.run?.content?.audioUrls.orEmpty()
        val audio = audio
        if (urls.isNotEmpty() && audio != null) scope.launch { audio.preload(urls) }
        finishedRun = null
        frozenRun = null
        offersReplay = false
        save()
        screen = Screen.PLAYING
        enterPhase()
    }

    /** Keeps the place. */
    fun leave() {
        stopSegmentClock()
        save()
        goHome()
    }

    /** The server said no: its state moved on (another device, a new day), so read it again. */
    private suspend fun handle(error: Throwable) {
        val api = error.asApiError
        if (api.code == "PUZZLE_NOT_FOUND") saved = saved.copy(active = null)
        openFailed = api.code == null
        prepared = null
        if (api.code != null) refresh()
    }

    // A second try

    suspend fun askForReplay() {
        val status = status as? Status.Replay ?: return
        if (!status.needsAd) return replay(grant = null)
        if (isLab) {
            isShowingAd = true
            return
        }
        when (ads.present()) {
            RewardedAdResult.EARNED -> replay(PuzzleReplayGrant.AD)
            RewardedAdResult.UNAVAILABLE -> replay(PuzzleReplayGrant.AD_UNAVAILABLE)
            RewardedAdResult.DISMISSED -> return
        }
    }

    /** The Lab's sample ad is over. */
    suspend fun closeAd() {
        if (!isShowingAd) return
        isShowingAd = false
        replay(PuzzleReplayGrant.AD)
    }

    private suspend fun replay(grant: PuzzleReplayGrant?) {
        val turnId = snapshot?.turnId ?: return
        isOpening = true
        try {
            val plan = source.replay(turnId, grant)
            saved = saved.copy(active = ActiveRun(run(plan), plan.attemptId))
            startPlaying()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            handle(error)
        } finally {
            isOpening = false
        }
    }

    /** "Later" on the replay sheet, or swiping it away: the results, which keep the offer. */
    fun declineReplay() {
        if (!offersReplay) return
        offersReplay = false
        frozenRun = null
        screen = Screen.RESULTS
    }

    /** Lab only: lets the second try go, and the next turn opens. */
    suspend fun skipReplay() {
        lab?.skipReplay()
        offersReplay = false
        frozenRun = null
        refresh()
        prepare()
    }

    // Lab tools

    /** One place left in the current picture, or in the whole set, and a piece to put there. */
    suspend fun skipAhead(wholeSet: Boolean) {
        lab?.skipAhead(wholeSet)
        // The turn prepared before was rewarded for the pieces left then: with fewer left now it may promise a wager of
        // two pieces when one is all there is room for. Plan it again.
        prepared = null
        refresh()
        prepare()
    }

    /** Clears pieces, turns and the log. */
    suspend fun startOver() {
        lab?.startOver()
        saved = Saved()
        prepared = null
        save()
        goHome()
        refresh()
        prepare()
    }

    // Playing

    fun picked() {
        haptics.selectionChanged()
        sounds.playClick()
    }

    fun skipIntro() {
        if (run?.phase != Phase.Intro) return
        stopFlow()
        beginSegment()
    }

    fun match(wordSlot: Int, meaningSlot: Int): Boolean? = answer { it.match(wordSlot, meaningSlot) }

    fun answerStress(index: Int) {
        answer { it.answerStress(index) }
    }

    fun tapLetter(index: Int) {
        answer { it.tapLetter(index) }
    }

    fun pickFix(fix: String) {
        answer { it.pickFix(fix) }
    }

    fun tapWagerLetter(index: Int) {
        answer { it.tapWagerLetter(index) }
    }

    fun pickWagerFix(fix: String) {
        answer { it.pickWagerFix(fix) }
    }

    fun confirmWagerWord() {
        answer { it.confirmWagerWord() }
    }

    /** Takes back the wagered word's latest change. Returns the letter's index, for the screen to light it up. */
    fun undoWagerEdit(): Int? {
        val run = run?.copy() ?: return null
        val index = run.undoWagerEdit() ?: return null
        saved = saved.copy(active = saved.active?.copy(run = run))
        save()
        picked()
        return index
    }

    fun decideWager(plays: Boolean) {
        if (run?.phase != Phase.WagerOffer) return
        stopFlow()
        picked()
        updateRun { it.decideWager(plays) }
        save()
        enterPhase()
    }

    fun hear(word: String) {
        stopVoice()
        say(word)
    }

    private fun updateRun(change: (DailyChallengeRun) -> Unit) {
        val active = saved.active ?: return
        val run = active.run.copy().also(change)
        saved = saved.copy(active = active.copy(run = run))
    }

    private fun answer(apply: (DailyChallengeRun) -> Boolean?): Boolean? {
        val before = run ?: return null
        val run = before.copy()
        val correct = apply(run) ?: return null
        saved = saved.copy(active = saved.active?.copy(run = run))
        save()

        // A wrong letter found, the fix still to come; or a letter of the wagered word changed, which is judged only at the end.
        if ((run.foundLetter && !before.foundLetter && run.phase == Phase.Question) || run.phase == Phase.WagerSpelling) {
            picked()
            return correct
        }
        if (correct) {
            haptics.success()
            if (run.phase == Phase.WagerAnswered(correct = true)) sounds.playCue(Cue.WAGER_WIN) else sounds.playCorrect()
        } else {
            haptics.error()
            sounds.playWrong()
        }
        if (isSettled(run.phase)) settle(run, correct)
        return correct
    }

    private fun isSettled(phase: Phase?): Boolean = phase is Phase.Answered || phase == Phase.WagerSpelled || phase is Phase.WagerAnswered

    /** Every answer moves on by itself: a right one almost at once, a wrong one once the right answer has been seen. */
    private fun settle(run: DailyChallengeRun, correct: Boolean) {
        val pace = Pace(run, correct)
        // The word was heard before answering, so the syllable swells without another reading.
        if (correct && run.isHeardFirst) stressCueCount += 1
        startFlow {
            val word = pace.word
            if (word != null) {
                delay(seconds(pace.readAfter))
                read(word)
            }
            delay(seconds(pace.hold - if (word == null) 0.0 else pace.readAfter))
            advance()
        }
    }

    private fun read(word: String) {
        stopVoice()
        say(word)
        if (isSettled(run?.phase)) stressCueCount += 1
    }

    fun advance() {
        val before = run ?: return
        lastShownRun = before
        // A recording still loading would be heard over the next question; one already playing may finish.
        if (!speech.isSpeaking && audio?.isPlaying != true) stopVoice()
        updateRun { it.advance() }
        if (run?.phase != Phase.Question) stopSegmentClock(before.segment)
        save()
        enterPhase()
    }

    private fun beginSegment() {
        updateRun { it.beginSegment() }
        save()
        enterPhase()
    }

    private fun enterPhase() {
        val run = run ?: return
        when (run.phase) {
            Phase.Intro -> {
                sounds.playCue(Cue.SEGMENT)
                startFlow {
                    delay(1_400)
                    beginSegment()
                }
            }
            Phase.Question -> {
                if (segmentStartedAt == null) segmentStartedAt = now()
                val item = (run.question as? DailyChallengeRun.Question.Stress)?.item
                if (!run.isHeardFirst || item == null) return
                startFlow {
                    delay(400)
                    read(item.word)
                }
            }
            Phase.WagerOffer -> startFlow {
                while (true) {
                    sounds.playCue(Cue.PULSE)
                    delay(seconds(MotionTokens.wagerPulse))
                }
            }
            Phase.Finished -> finish()
            else -> {}
        }
    }

    private fun finish() {
        val active = saved.active ?: return
        val run = active.run
        val outcome = run.outcome ?: return
        finishedRun = run
        segmentStartedAt = null
        var next = saved.copy(active = null)
        if (isLab) {
            next = next.copy(
                entries = next.entries + Entry(
                    setId = run.content.id, isReplay = run.isReplay, date = now().toString(), outcome = outcome, pieces = run.pieces,
                    heartsLeft = run.hearts,
                    wagerErrors = if (outcome == DailyChallengeRun.Outcome.WAGER_WON || outcome == DailyChallengeRun.Outcome.WAGER_LOST) {
                        run.content.wager?.errors?.size
                    } else {
                        null
                    },
                    missed = run.missed, segmentSeconds = active.segmentSeconds,
                ),
            )
        }
        val body = PuzzleCommitBody(now(), active.segmentSeconds, run.events).encoded().toString(Charsets.UTF_8)
        saved = next.copy(pending = Pending(active.attemptId, body, run))
        save()
        stopFlow()
        // A first try out of hearts keeps its last answer on screen: the replay is offered over it once the result is saved.
        val shown = lastShownRun
        if (outcome == DailyChallengeRun.Outcome.OUT_OF_HEARTS && !run.isReplay && run.earnsPieces && shown != null) {
            frozenRun = shown
        } else {
            screen = Screen.SAVING
        }
        lastShownRun = null
        scope.launch { sendPending() }
    }

    /** Sends the waiting result; on a network failure it stays on the device for the next try. */
    suspend fun sendPending() {
        val pending = saved.pending ?: return
        if (saving == Saving.SENDING) return
        saving = Saving.SENDING
        try {
            val result = source.commit(pending.attemptId, pending.body.toByteArray(Charsets.UTF_8), pending.run)
            saved = saved.copy(pending = null)
            save()
            saving = null
            refresh()
            if (frozenRun != null && screen == Screen.PLAYING) {
                if (result.canReplay && status is Status.Replay) {
                    offersReplay = true
                } else {
                    frozenRun = null
                    screen = Screen.RESULTS
                }
                return
            }
            if (screen != Screen.SAVING) return
            if (result.waitingPieces > 0) startPlacing() else screen = Screen.RESULTS
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val code = error.asApiError.code
            if (code != "PUZZLE_INVALID_EVENTS" && code != "PUZZLE_COMMIT_CONFLICT" && code != "PUZZLE_NOT_FOUND") {
                saving = Saving.FAILED
                // Not saved: the saving screen offers to try again; its results keep the replay offer.
                if (frozenRun != null && screen == Screen.PLAYING) {
                    frozenRun = null
                    screen = Screen.SAVING
                }
                return
            }
            // The server won't take this result again; it already settled the turn.
            saved = saved.copy(pending = null)
            save()
            saving = null
            refresh()
            if (frozenRun != null && screen == Screen.PLAYING) {
                frozenRun = null
                screen = Screen.RESULTS
            }
            if (screen == Screen.SAVING) screen = Screen.RESULTS
        }
    }

    // Placing pieces

    fun startPlacing() {
        if ((snapshot?.waitingPieces ?: 0) <= 0) return
        misses = emptyMap()
        hint = null
        freshPiece = null
        completedPicture = null
        placedCount = 0
        screen = Screen.PLACING
    }

    /** False when the piece doesn't fit: it goes back to the tray and nothing is lost. */
    fun place(piece: Int, at: Int): Boolean {
        val snapshot = snapshot ?: return false
        val board = snapshot.board ?: return false
        val picture = board.current ?: return false
        val slot = tray.indexOf(piece)
        if (completedPicture != null || snapshot.waitingPieces <= 0 || slot < 0 || at in board.pictures[picture].placed) return false
        if (piece != at) {
            misses = misses + (piece to (misses[piece] ?: 0) + 1)
            hint = if (shownPlace == null) PlacingHint.WRONG_PLACE else PlacingHint.SHOWN_PLACE
            haptics.selectionChanged()
            return false
        }
        // At once on screen; the server is told in the background.
        val pictures = board.pictures.toMutableList()
        pictures[picture] = pictures[picture].copy(placed = pictures[picture].placed + piece)
        val placedBoard = board.copy(pictures = pictures, tray = board.tray - piece)
        this.snapshot = snapshot.copy(board = placedBoard, waitingPieces = snapshot.waitingPieces - 1)
        tray = tray.toMutableList().also { it[slot] = null }
        misses = emptyMap()
        hint = null
        freshPiece = piece
        lastPicture = picture
        placedCount += 1
        haptics.success()
        sounds.playCue(Cue.PIECE)
        if (placedBoard.pictures[picture].isComplete) {
            completedPicture = picture
            tray = emptyList()
            celebratePicture()
        }
        // Saved first: until the server has it, the piece stays placed here and is sent again on the next refresh.
        saved = saved.copy(unsentPlacements = saved.unsentPlacements + Placement(placedBoard.id, picture, piece))
        save()
        scope.launch {
            sendPlacements()
            // The learner may already be back on the main screen, which shows what a ready turn holds.
            if (screen == Screen.HOME) prepare()
        }
        return true
    }

    /**
     * Sends the placements the server hasn't confirmed, in order. A lost connection or a server failure keeps them for
     * the next refresh; a refusal drops the piece back into the tray and says so, rather than undoing it silently.
     */
    private suspend fun sendPlacements() {
        if (isSendingPlacements) return
        isSendingPlacements = true
        try {
            while (true) {
                val placement = saved.unsentPlacements.firstOrNull() ?: break
                try {
                    val next = source.place(placement.setId, placement.picture, placement.piece)
                    saved = saved.copy(unsentPlacements = saved.unsentPlacements.drop(1))
                    save()
                    applyTray(next, placement.setId, placement.picture)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    val apiError = error.asApiError
                    log.warning("Placing piece ${placement.piece} of picture ${placement.picture} failed: $apiError")
                    if (apiError.isRetryable) return
                    saved = saved.copy(unsentPlacements = saved.unsentPlacements.drop(1))
                    save()
                    try {
                        apply(withUnsentPlacements(source.snapshot()))
                        if ((snapshot?.waitingPieces ?: 0) > 0) {
                            completedPicture = null
                            hint = PlacingHint.NOT_SAVED
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                    }
                    return
                }
            }
            // Every piece is down: the cached state still says there is one to place, so read what comes next.
            val current = snapshot
            if (current != null && current.state == PuzzleState.PIECE && current.waitingPieces == 0) {
                try {
                    apply(withUnsentPlacements(source.snapshot()))
                } catch (error: CancellationException) {
                    throw error
                } catch (_: Exception) {
                }
            }
        } finally {
            isSendingPlacements = false
        }
    }

    /** The server's tray after a placement; pieces still lying keep their places. */
    private fun applyTray(next: List<Int>, setId: String, picture: Int) {
        val current = snapshot ?: return
        val board = current.board ?: return
        if (board.id != setId) return
        if (board.current == picture) {
            tray = steady(tray, next)
        } else if (completedPicture == null) {
            tray = next
        }
        snapshot = current.copy(board = board.copy(tray = next))
    }

    /** The server's state with the placements it hasn't confirmed yet laid over it, so they don't come back to the tray. */
    private fun withUnsentPlacements(next: PuzzleSnapshot): PuzzleSnapshot {
        val unsent = saved.unsentPlacements
        var board = next.board ?: return next
        if (unsent.isEmpty()) return next
        var waiting = next.waitingPieces
        for (placement in unsent) {
            if (placement.setId != board.id || placement.picture !in board.pictures.indices) continue
            if (placement.piece in board.pictures[placement.picture].placed) continue
            val pictures = board.pictures.toMutableList()
            pictures[placement.picture] = pictures[placement.picture].copy(placed = pictures[placement.picture].placed + placement.piece)
            board = board.copy(pictures = pictures, tray = board.tray - placement.piece)
            waiting = maxOf(0, waiting - 1)
        }
        return next.copy(board = board, waitingPieces = waiting)
    }

    private fun celebratePicture() {
        startFlow {
            delay(seconds(MotionTokens.pieceFlip + 0.3))
            celebratesPicture = true
            sounds.playCue(Cue.PICTURE)
            delay(seconds(MotionTokens.challengeCelebrationHold))
            celebratesPicture = false
        }
    }

    /** From the placing screen: the next piece, the finished set, or the results. */
    fun continueAfterPlacing() {
        stopFlow()
        celebratesPicture = false
        if ((snapshot?.waitingPieces ?: 0) > 0) {
            completedPicture = null
            freshPiece = null
            tray = board?.tray ?: emptyList()
        } else if (completedPicture != null && isSetComplete) {
            completedPicture = null
            sounds.playCue(Cue.PICTURE)
            screen = Screen.SET_COMPLETE
        } else {
            showResults()
        }
    }

    /** The results of the turn behind the pieces; there are none when old pieces were placed from the main screen. */
    fun showResults() {
        completedPicture = null
        if (finishedRun == null || (screen == Screen.SET_COMPLETE && finishedRun?.missed?.isEmpty() == true)) {
            goHome()
            scope.launch { prepare() }
        } else {
            screen = Screen.RESULTS
        }
    }

    /** The results screen's "Next turn" (the Lab plays on). */
    suspend fun playNext() {
        goHome()
        prepare()
        play()
    }

    // Timing and storage

    private fun startFlow(body: suspend () -> Unit) {
        flow?.cancel()
        flow = scope.launch { body() }
    }

    private fun stopFlow() {
        flow?.cancel()
        flow = null
        stopVoice()
        sounds.stopCue(Cue.PULSE)
    }

    private fun stopSegmentClock(segment: DailyChallengeSet.Segment? = null) {
        val start = segmentStartedAt ?: return
        val name = (segment ?: run?.segment)?.raw ?: return
        val active = saved.active
        if (active != null) {
            val seconds = (now().toEpochMilli() - start.toEpochMilli()) / 1000.0
            val total = active.segmentSeconds + (name to (active.segmentSeconds[name] ?: 0.0) + seconds)
            saved = saved.copy(active = active.copy(segmentSeconds = total))
        }
        segmentStartedAt = null
    }

    private fun save() {
        storage?.putString(key, json.encodeToString(Saved.serializer(), saved))
    }

    private object Cue {
        const val SEGMENT = "challenge_segment"
        const val PULSE = "challenge_pulse"
        const val WAGER_WIN = "challenge_wager_win"
        const val PIECE = "challenge_piece"
        const val PICTURE = "challenge_picture"
        val all = listOf(SEGMENT, PULSE, WAGER_WIN, PIECE, PICTURE)
    }

    companion object {
        private const val MISSES_BEFORE_HELP = 3
        private val log: Logger = Logger.getLogger("Puzzle")
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        private val prettyJson = Json { prettyPrint = true; encodeDefaults = true }

        private fun seconds(value: Double): Long = (value * 1000).toLong()

        private fun run(plan: PuzzleTurnPlan) = DailyChallengeRun(
            content = plan.content, rules = plan.rules, reward = plan.reward, isReplay = plan.isReplay, startSegment = plan.startSegment,
        )

        /** Pieces stay where they lie; a new one takes the first free place. */
        private fun steady(old: List<Int?>, new: List<Int>): List<Int?> {
            val tray = old.map { piece -> piece?.takeIf { it in new } }.toMutableList()
            for (piece in new) {
                if (piece in tray) continue
                val free = tray.indexOf(null)
                if (free >= 0) tray[free] = piece else tray += piece
            }
            while (tray.isNotEmpty() && tray.last() == null) tray.removeAt(tray.size - 1)
            return tray
        }
    }
}
