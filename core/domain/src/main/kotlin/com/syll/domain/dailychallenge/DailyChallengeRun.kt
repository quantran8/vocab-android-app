package com.syll.domain.dailychallenge

import com.syll.domain.dailychallenge.DailyChallengeSet.Segment
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.abs

/**
 * iOS `DailyChallengeRun`: the rules of one run as a pure value (ios_app docs/daily-challenge.md §1). Saved after
 * every answer, so a run can be picked up at the same question. Swift copies the struct on assignment; here the
 * mutating calls change this object, so take a [copy] before trying an answer on the side.
 */
@Serializable
class DailyChallengeRun private constructor(
    val content: DailyChallengeSet,
    /** The second try after running out of hearts: one piece at most, no wager. */
    val isReplay: Boolean,
    /** The round a replay starts at: the one the hearts ran out in. Rounds before it stay cleared. Null (older saves) is 0. */
    val startSegment: Int? = null,
    val rules: Rules,
    val reward: Reward,
) {
    /** One change to the wagered word: the letter's place and its edit before it (null: the letter as shown). */
    @Serializable
    data class WagerChange(val index: Int, val previous: String? = null)

    /** Read from the server's plan; the Lab uses the defaults. */
    @Serializable
    data class Rules(
        val hearts: Int = 3,
        val visiblePairs: Int = 4,
        /** Stress questions heard before answering, from the first. */
        val heardFirst: Int = 4,
    )

    /** Pieces for clearing the turn and for winning the wager; both 0 once there is nothing left to win. */
    @Serializable
    data class Reward(val pieces: Int = 1, val wagerPieces: Int = 2)

    @Serializable
    sealed interface Phase {
        @Serializable @SerialName("intro") data object Intro : Phase
        @Serializable @SerialName("question") data object Question : Phase
        /** The question is settled (for matching: the whole board). Waits for [advance]. */
        @Serializable @SerialName("answered") data class Answered(val correct: Boolean) : Phase
        @Serializable @SerialName("wagerOffer") data object WagerOffer : Phase
        @Serializable @SerialName("wagerSpelling") data object WagerSpelling : Phase
        /** Every letter is right; the word becomes syllables. Waits for [advance]. */
        @Serializable @SerialName("wagerSpelled") data object WagerSpelled : Phase
        @Serializable @SerialName("wagerStress") data object WagerStress : Phase
        @Serializable @SerialName("wagerAnswered") data class WagerAnswered(val correct: Boolean) : Phase
        @Serializable @SerialName("finished") data object Finished : Phase
    }

    @Serializable
    enum class Outcome(val wire: String) {
        @SerialName("outOfHearts") OUT_OF_HEARTS("out_of_hearts"),
        @SerialName("cleared") CLEARED("cleared"),
        @SerialName("wagerWon") WAGER_WON("wager_won"),
        @SerialName("wagerLost") WAGER_LOST("wager_lost"),
    }

    sealed interface Question {
        data class Stress(val item: DailyChallengeSet.StressItem) : Question
        data class Spelling(val item: DailyChallengeSet.SpellingItem) : Question
    }

    var phase: Phase = Phase.Intro
        private set
    var segmentIndex: Int = 0
        private set
    var questionIndex: Int = 0
        private set
    var hearts: Int = rules.hearts
        private set
    var missed: List<DailyChallengeSet.Missed> = emptyList()
        private set
    var outcome: Outcome? = null
        private set
    /** Letters of the wagered word the learner has replaced, by index; "" removes the letter. Judged only when the learner says the word is right. */
    var wagerEdits: Map<Int, String> = emptyMap()
        private set
    /** The letter whose replacement is being picked. */
    var wagerPick: Int? = null
        private set
    /** The wagered word's changes, oldest first, for "Undo": each one's place and what it showed before. Empty in older saves. */
    var wagerHistory: List<WagerChange> = emptyList()
        private set
    /** The wrong letter has been found; the fix is still to be picked. */
    var foundLetter: Boolean = false
        private set
    /** The letter found, for the server: with a doubled letter either one counts. */
    private var foundIndex: Int? = null
    /** Every answer, for the server to grade. */
    var events: List<PuzzleEvent> = emptyList()
        private set
    /**
     * Pair index per board slot; null once no pair is left for it. After the first board a new pair comes on one tile
     * at a time ([refill]), so the two columns may differ by one pair each.
     */
    var wordSlots: List<Int?> = emptyList()
        private set
    var meaningSlots: List<Int?> = emptyList()
        private set
    var matchedCount: Int = 0
        private set

    val segment: Segment get() = content.order[segmentIndex]
    val isOutOfHearts: Boolean get() = hearts == 0
    /** The round the hearts ran out in, where a replay would start. */
    val lostSegment: Segment? get() = if (outcome == Outcome.OUT_OF_HEARTS) segment else null
    private val offersWager: Boolean get() = !isReplay && reward.wagerPieces > 0 && content.wager != null
    /** Something to win: false once the set is complete. */
    val earnsPieces: Boolean get() = reward.pieces > 0

    /** Picture pieces earned. */
    val pieces: Int
        get() = when (outcome) {
            Outcome.CLEARED -> reward.pieces
            Outcome.WAGER_WON -> reward.wagerPieces
            Outcome.OUT_OF_HEARTS, Outcome.WAGER_LOST, null -> 0
        }

    /** The stress or spelling question on screen; null while matching and between questions. */
    val question: Question?
        get() = when (phase) {
            Phase.Question, is Phase.Answered -> when (segment) {
                Segment.MATCH -> null
                Segment.STRESS -> Question.Stress(content.stress[questionIndex])
                Segment.SPELLING -> Question.Spelling(content.spelling[questionIndex])
            }
            Phase.WagerStress -> content.wager?.let { Question.Stress(it.stress) }
            else -> null
        }

    /** Any part of the wagered word is on screen. */
    val isWager: Boolean
        get() = phase == Phase.WagerSpelling || phase == Phase.WagerSpelled || phase == Phase.WagerStress || phase is Phase.WagerAnswered

    /** A stress question whose prompt is the word's sound: every one but the wager's, which shows the word. */
    val isHeardFirst: Boolean
        get() = question != null && !isWager && segment == Segment.STRESS && questionIndex < rules.heardFirst

    /** The wagered word as the learner has it now. */
    val wagerLetters: List<String>
        get() {
            val wager = content.wager ?: return emptyList()
            return wager.letters.indices.map { wagerEdits[it] ?: wager.letters[it] }
        }

    /** Share of the three segments already behind. */
    val progress: Double
        get() {
            val total = content.order.sumOf { content.questionCount(it) }
            var done = content.order.take(segmentIndex).sumOf { content.questionCount(it) }
            when (phase) {
                Phase.Intro -> {}
                Phase.Question -> done += if (segment == Segment.MATCH) matchedCount else questionIndex
                is Phase.Answered -> done += if (segment == Segment.MATCH) matchedCount else questionIndex + 1
                else -> return 1.0
            }
            return done.toDouble() / total
        }

    // Playing

    fun beginSegment() {
        if (phase != Phase.Intro) return
        phase = Phase.Question
    }

    /** Null when the tiles aren't on the board. */
    fun match(wordSlot: Int, meaningSlot: Int): Boolean? {
        if (phase != Phase.Question || segment != Segment.MATCH) return null
        val word = wordSlots.getOrNull(wordSlot) ?: return null
        val meaning = meaningSlots.getOrNull(meaningSlot) ?: return null
        events = events + PuzzleEvent.Match(
            wordQuestionId = questionId(content.pairs[word].id, "m", word),
            meaningQuestionId = questionId(content.pairs[meaning].id, "m", meaning),
        )
        if (word != meaning) {
            miss(content.pairs[word].word, DailyChallengeSet.Missed.Answer.MEANING)
            if (isOutOfHearts) phase = Phase.Answered(correct = false)
            return false
        }
        wordSlots = wordSlots.toMutableList().also { it[wordSlot] = null }
        meaningSlots = meaningSlots.toMutableList().also { it[meaningSlot] = null }
        matchedCount += 1
        refill(wordSlot, meaningSlot)
        if (matchedCount == content.pairs.size) phase = Phase.Answered(correct = true)
        return true
    }

    /**
     * Fills the two slots a match freed so that the tiles that appear never pair with each other (the same rule as
     * Match Madness `staggered`, backend FRONTEND_FLOW §12.3): first the missing tile of a pair that has only one on
     * the board, then one tile of a different new pair per column. A board left empty takes the next pair whole. The
     * next pair is derived from the board, not stored, so a run saved before this rule still loads.
     */
    private fun refill(wordSlot: Int, meaningSlot: Int) {
        val words = wordSlots.filterNotNull().toSet()
        val meanings = meaningSlots.filterNotNull().toSet()
        val pairCount = content.pairs.size
        var next = matchedCount + (words + meanings).size
        fun take(): Int? {
            if (next >= pairCount) return null
            return next++
        }
        val wordColumn = wordSlots.toMutableList()
        val meaningColumn = meaningSlots.toMutableList()
        (words - meanings).minOrNull()?.let { meaningColumn[meaningSlot] = it }
        (meanings - words).minOrNull()?.let { wordColumn[wordSlot] = it }
        if (wordColumn.all { it == null }) {
            val pair = take()
            wordColumn[wordSlot] = pair
            meaningColumn[meaningSlot] = pair
        } else {
            if (wordColumn[wordSlot] == null) wordColumn[wordSlot] = take()
            if (meaningColumn[meaningSlot] == null) meaningColumn[meaningSlot] = take()
        }
        wordSlots = wordColumn
        meaningSlots = meaningColumn
    }

    fun answerStress(index: Int): Boolean? {
        if (!isAsking) return null
        val item = (question as? Question.Stress)?.item ?: return null
        if (index !in item.syllables.indices) return null
        val correct = index == item.stressedIndex
        if (phase != Phase.WagerStress) {
            events = events + PuzzleEvent.Stress(questionId(item.id, "s", questionIndex), index)
            return settle(correct, item.word, DailyChallengeSet.Missed.Answer.STRESS)
        }
        events = events + PuzzleEvent.WagerStress(index)
        return endWager(correct)
    }

    /** A wrong letter settles the question; the right one leads to the fixes. */
    fun tapLetter(index: Int): Boolean? {
        if (!isAsking || foundLetter) return null
        val item = (question as? Question.Spelling)?.item ?: return null
        if (index !in item.letters.indices) return null
        if (index !in item.acceptedIndices) {
            events = events + PuzzleEvent.Spelling(questionId(item.id, "w", questionIndex), index, fix = null)
            return settle(false, item.word, DailyChallengeSet.Missed.Answer.MEANING)
        }
        foundLetter = true
        foundIndex = index
        return true
    }

    fun pickFix(fix: String): Boolean? {
        if (!isAsking || !foundLetter) return null
        val item = (question as? Question.Spelling)?.item ?: return null
        if (fix !in item.fixes) return null
        events = events + PuzzleEvent.Spelling(questionId(item.id, "w", questionIndex), foundIndex ?: item.wrongIndex, fix)
        return settle(fix == item.correctFix, item.word, DailyChallengeSet.Missed.Answer.MEANING)
    }

    // The wagered word

    /** Any letter opens its choices, so a tap never tells whether the letter is wrong. Tapping it again closes them. */
    fun tapWagerLetter(index: Int): Boolean? {
        val wager = content.wager
        if (phase != Phase.WagerSpelling || wager == null || index !in wager.letters.indices) return null
        wagerPick = if (wagerPick == index) null else index
        return true
    }

    /** Replaces the letter with any letter, removes it (""), or puts the original back. Right or wrong is not told yet. */
    fun pickWagerFix(fix: String): Boolean? {
        val pick = wagerPick
        val wager = content.wager
        if (phase != Phase.WagerSpelling || pick == null || wager == null) return null
        if (!DailyChallengeSet.Wager.isFix(fix)) return null
        if (fix != wagerLetters[pick]) wagerHistory = wagerHistory + WagerChange(pick, wagerEdits[pick])
        wagerEdits = if (fix == wager.letters[pick]) wagerEdits - pick else wagerEdits + (pick to fix)
        wagerPick = null
        events = events + PuzzleEvent.WagerLetter(pick, fix)
        return true
    }

    val canUndoWagerEdit: Boolean get() = phase == Phase.WagerSpelling && wagerHistory.isNotEmpty()

    /**
     * Takes back the latest change: the letter shows what it did before, a removed one comes back in its place. Sent
     * like typing that letter, which the server accepts on a removed letter too. Returns the letter's index.
     */
    fun undoWagerEdit(): Int? {
        val wager = content.wager
        val last = wagerHistory.lastOrNull()
        if (!canUndoWagerEdit || wager == null || last == null) return null
        wagerHistory = wagerHistory.dropLast(1)
        wagerEdits = if (last.previous == null) wagerEdits - last.index else wagerEdits + (last.index to last.previous)
        wagerPick = null
        events = events + PuzzleEvent.WagerLetter(last.index, last.previous ?: wager.letters[last.index])
        return last.index
    }

    /**
     * The learner says the word is right: the only moment the spelling is judged. Allowed with a letter picked too: the
     * keyboard stays on screen, so nothing has to be closed first.
     */
    val canConfirmWagerWord: Boolean get() = phase == Phase.WagerSpelling

    fun confirmWagerWord(): Boolean? {
        val wager = content.wager
        if (!canConfirmWagerWord || wager == null) return null
        wagerPick = null
        events = events + PuzzleEvent.WagerWordDone
        if (wagerLetters.joinToString("") != wager.word) return endWager(false)
        phase = Phase.WagerSpelled
        return true
    }

    fun advance() {
        when (val current = phase) {
            is Phase.Answered -> {
                foundLetter = false
                foundIndex = null
                when {
                    isOutOfHearts -> finish(Outcome.OUT_OF_HEARTS)
                    segment != Segment.MATCH && questionIndex + 1 < content.questionCount(segment) -> {
                        questionIndex += 1
                        phase = Phase.Question
                    }
                    segmentIndex + 1 < content.order.size -> {
                        segmentIndex += 1
                        questionIndex = 0
                        phase = Phase.Intro
                    }
                    offersWager -> phase = Phase.WagerOffer
                    else -> finish(Outcome.CLEARED)
                }
            }
            Phase.WagerSpelled -> phase = Phase.WagerStress
            is Phase.WagerAnswered -> finish(if (current.correct) Outcome.WAGER_WON else Outcome.WAGER_LOST)
            else -> {}
        }
    }

    fun decideWager(plays: Boolean) {
        if (phase != Phase.WagerOffer) return
        events = events + PuzzleEvent.Wager(plays)
        if (plays) phase = Phase.WagerSpelling else finish(Outcome.CLEARED)
    }

    /** The server's id, or one made up for the Lab's sets, which have none. */
    private fun questionId(id: String?, kind: String, index: Int): String = id ?: "$kind$index"

    private val isAsking: Boolean get() = phase == Phase.Question || phase == Phase.WagerStress

    private fun finish(outcome: Outcome) {
        this.outcome = outcome
        phase = Phase.Finished
    }

    private fun settle(correct: Boolean, word: String, answer: DailyChallengeSet.Missed.Answer): Boolean {
        if (!correct) miss(word, answer)
        phase = Phase.Answered(correct)
        return correct
    }

    private fun endWager(correct: Boolean): Boolean {
        if (!correct) content.wager?.word?.let { remember(it, DailyChallengeSet.Missed.Answer.STRESS) }
        phase = Phase.WagerAnswered(correct)
        return correct
    }

    private fun miss(word: String, answer: DailyChallengeSet.Missed.Answer) {
        hearts -= 1
        remember(word, answer)
    }

    private fun remember(word: String, answer: DailyChallengeSet.Missed.Answer) {
        val entry = DailyChallengeSet.Missed(word, answer)
        if (entry !in missed) missed = missed + entry
    }

    /** Swift's value copy: every state field is immutable or replaced on change, so a shallow copy is enough. */
    fun copy(): DailyChallengeRun = DailyChallengeRun(content, isReplay, startSegment, rules, reward).also {
        it.phase = phase
        it.segmentIndex = segmentIndex
        it.questionIndex = questionIndex
        it.hearts = hearts
        it.missed = missed
        it.outcome = outcome
        it.wagerEdits = wagerEdits
        it.wagerPick = wagerPick
        it.wagerHistory = wagerHistory
        it.foundLetter = foundLetter
        it.foundIndex = foundIndex
        it.events = events
        it.wordSlots = wordSlots
        it.meaningSlots = meaningSlots
        it.matchedCount = matchedCount
    }

    private fun state(): List<Any?> = listOf(
        content, isReplay, startSegment, rules, reward, phase, segmentIndex, questionIndex, hearts, missed, outcome, wagerEdits,
        wagerPick, wagerHistory, foundLetter, foundIndex, events, wordSlots, meaningSlots, matchedCount,
    )

    override fun equals(other: Any?): Boolean = other is DailyChallengeRun && state() == other.state()

    override fun hashCode(): Int = state().hashCode()

    companion object {
        /** Where the meanings of the first four pairs sit, so no meaning starts beside its word. */
        private val meaningLayouts = listOf(listOf(2, 0, 3, 1), listOf(1, 3, 0, 2), listOf(3, 2, 1, 0), listOf(1, 2, 3, 0))

        operator fun invoke(
            content: DailyChallengeSet,
            rules: Rules = Rules(),
            reward: Reward = Reward(),
            isReplay: Boolean = false,
            startSegment: Int = 0,
        ): DailyChallengeRun {
            val start = minOf(maxOf(0, startSegment), maxOf(0, content.order.size - 1))
            return DailyChallengeRun(content, isReplay, start, rules, reward).apply {
                segmentIndex = start
                hearts = rules.hearts
                val visible = minOf(rules.visiblePairs, content.pairs.size)
                wordSlots = (0 until visible).toList()
                val layouts = meaningLayouts.filter { it.size == visible }
                meaningSlots = if (layouts.isEmpty()) (0 until visible).reversed().toList() else layouts[abs(content.id) % layouts.size]
            }
        }
    }
}
