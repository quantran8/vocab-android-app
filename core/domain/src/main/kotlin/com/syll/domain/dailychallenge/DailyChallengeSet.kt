package com.syll.domain.dailychallenge

import com.syll.domain.customwords.TargetLocator
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** iOS `DailyChallengeSet`: the questions of one turn. Rules: ios_app docs/daily-challenge.md §1, word rules §4. */
@Serializable
data class DailyChallengeSet(
    val id: Int,
    val order: List<Segment>,
    val pairs: List<Pair>,
    val stress: List<StressItem>,
    val spelling: List<SpellingItem>,
    val wager: Wager? = null,
) {
    @Serializable
    enum class Segment(val raw: String) {
        @SerialName("match") MATCH("match"),
        @SerialName("stress") STRESS("stress"),
        @SerialName("spelling") SPELLING("spelling"),
    }

    @Serializable
    data class Pair(
        /** The server's question id; null in the Lab's sets. */
        val id: String? = null,
        val word: String,
        val meaning: String,
        /** The word read by a real voice; null in the Lab's sets, where the device speaks instead. */
        val audioUrl: String? = null,
    )

    @Serializable
    data class StressItem(
        val id: String? = null,
        val word: String,
        val audioUrl: String? = null,
        val ipa: String,
        val syllables: List<String>,
        val stressedIndex: Int,
        /**
         * The meaning asked about, sent only when the word's meanings stress differently (REC·ord, re·CORD). Null
         * otherwise, in the Lab's sets, and in the wager, which hints at it with [Wager.context] instead.
         */
        val meaning: String? = null,
        val partOfSpeech: String? = null,
    ) {
        /** "ex · PEN · sive" */
        val marked: String
            get() = syllables.mapIndexed { index, syllable -> if (index == stressedIndex) syllable.uppercase() else syllable }
                .joinToString(" · ")
    }

    @Serializable
    data class SpellingItem(
        val id: String? = null,
        val word: String,
        val audioUrl: String? = null,
        val meaning: String,
        val shown: String,
        val wrongIndex: Int,
        /** Replacements for the wrong letter, one letter each; "" removes it and comes last. */
        val fixes: List<String>,
        val correctFix: String,
    ) {
        val letters: List<String> get() = shown.letters()

        val acceptedIndices: Set<Int> get() = acceptedIndices(wrongIndex, correctFix, letters)

        fun applying(fix: String): String = letters.toMutableList().also { it[wrongIndex] = fix }.joinToString("")
    }

    /** One letter of a wagered word to swap or remove. Indices are always those of `shown`. */
    @Serializable
    data class Fault(val wrongIndex: Int, val fixes: List<String>, val correctFix: String)

    /**
     * A sentence using the wagered word in the meaning whose stress is asked, so the learner works the meaning out.
     * Shown only on the stress step, once the word is spelled.
     */
    @Serializable
    data class Context(
        val text: String,
        /** UTF-16 offsets of the word in [text], marked on screen. */
        val start: Int,
        val end: Int,
    ) {
        val locator: TargetLocator get() = TargetLocator(start, end)
    }

    /** One long word in two steps: fix the spelling, then find the stress. How many letters are wrong is never shown. */
    @Serializable
    data class Wager(
        val id: String? = null,
        val word: String,
        val audioUrl: String? = null,
        val ipa: String,
        val syllables: List<String>,
        val stressedIndex: Int,
        val shown: String,
        val errors: List<Fault>,
        /** Only when the word's meanings stress differently; null in the Lab's sets. */
        val context: Context? = null,
    ) {
        val letters: List<String> get() = shown.letters()
        val stress: StressItem
            get() = StressItem(id = id, word = word, audioUrl = audioUrl, ipa = ipa, syllables = syllables, stressedIndex = stressedIndex)

        /** The fault a tap on this letter finds. */
        fun fault(index: Int): Int? = errors.indexOfFirst { index in acceptedIndices(it.wrongIndex, it.correctFix, letters) }
            .takeIf { it >= 0 }

        /**
         * Three replacements for any letter, so the choices never tell whether it is wrong: a wrong letter offers its
         * fixes, a right one letters that look or sound alike. A letter already replaced offers its original back
         * instead of what it shows now.
         */
        fun options(index: Int, showing: String): List<String> {
            val original = letters[index]
            val options = (fault(index)?.let { errors[it].fixes } ?: lookalikes(original, index)).toMutableList()
            if (showing != original) {
                val slot = options.indexOf(showing).takeIf { it >= 0 }
                    ?: options.indexOfLast { it.isNotEmpty() }.takeIf { it >= 0 }
                    ?: 0
                options[slot] = original
            }
            return options
        }

        fun applying(faults: Iterable<Int>): String {
            val letters = letters.toMutableList()
            for (fault in faults) letters[errors[fault].wrongIndex] = errors[fault].correctFix
            return letters.joinToString("")
        }

        companion object {
            private val lookalikeGroups = listOf("aeiouy", "ckqsxz", "bpdt", "mn", "fvwh", "gjk", "lr")

            /** Fixed for each place in the word, so the same letter shows the same choices every time. */
            private fun lookalikes(letter: String, index: Int): List<String> {
                val group = lookalikeGroups.firstOrNull { it.contains(letter) } ?: ""
                var pool = group.map { it.toString() }.filter { it != letter }
                val shift = if (pool.isEmpty()) 0 else index % pool.size
                pool = pool.drop(shift) + pool.take(shift)
                val result = pool.toMutableList()
                for (filler in "eaiostnrl".map { it.toString() }) {
                    if (result.size < 3 && filler != letter && filler !in result) result += filler
                }
                return result.take(3)
            }
        }
    }

    /** A word answered wrong, and what to show beside it on the results screen. */
    @Serializable
    data class Missed(val word: String, val answer: Answer) {
        @Serializable
        enum class Answer {
            @SerialName("meaning") MEANING,
            @SerialName("stress") STRESS,
        }
    }

    /** The meaning, or the syllables with the stressed one in capitals: whatever the question was about. */
    fun answer(missed: Missed): String = when (missed.answer) {
        Missed.Answer.MEANING ->
            pairs.firstOrNull { it.word == missed.word }?.meaning ?: spelling.firstOrNull { it.word == missed.word }?.meaning ?: ""
        Missed.Answer.STRESS -> (stress + listOfNotNull(wager?.stress)).firstOrNull { it.word == missed.word }?.marked ?: ""
    }

    /** The same questions for a second try: other places within each segment, "remove" still last, no wager. */
    fun reordered(): DailyChallengeSet = DailyChallengeSet(
        id = id + 1,
        order = order,
        pairs = pairs.reversed(),
        stress = stress.reversed(),
        spelling = spelling.reversed().map { item ->
            val letters = item.fixes.filter { it.isNotEmpty() }
            val turned = letters.drop(1) + letters.take(1) + item.fixes.filter { it.isEmpty() }
            item.copy(fixes = turned)
        },
        wager = null,
    )

    /** The word's recording, if the server sent one with any question. */
    fun audioUrl(word: String): String? {
        val urls = pairs.filter { it.word == word }.map { it.audioUrl } + stress.filter { it.word == word }.map { it.audioUrl } +
            spelling.filter { it.word == word }.map { it.audioUrl } + listOf(wager?.takeIf { it.word == word }?.audioUrl)
        return urls.firstNotNullOfOrNull { it }
    }

    /** Every recording of the set, to load before they're needed. */
    val audioUrls: List<String>
        get() = (pairs.map { it.audioUrl } + stress.map { it.audioUrl } + spelling.map { it.audioUrl } + listOf(wager?.audioUrl))
            .filterNotNull().distinct()

    fun questionCount(segment: Segment): Int = when (segment) {
        Segment.MATCH -> pairs.size
        Segment.STRESS -> stress.size
        Segment.SPELLING -> spelling.size
    }

    companion object {
        /** With one letter too many in a double, either of the two is the wrong one. */
        internal fun acceptedIndices(wrongIndex: Int, fix: String, letters: List<String>): Set<Int> {
            val accepted = mutableSetOf(wrongIndex)
            if (fix.isNotEmpty()) return accepted
            for (neighbor in listOf(wrongIndex - 1, wrongIndex + 1)) {
                if (neighbor in letters.indices && wrongIndex in letters.indices && letters[neighbor] == letters[wrongIndex]) {
                    accepted += neighbor
                }
            }
            return accepted
        }
    }
}

/** A word's letters as Swift's `String.map(String.init)` sees them: one entry per user-perceived character. */
internal fun String.letters(): List<String> {
    val iterator = java.text.BreakIterator.getCharacterInstance()
    iterator.setText(this)
    val result = mutableListOf<String>()
    var start = iterator.first()
    var end = iterator.next()
    while (end != java.text.BreakIterator.DONE) {
        result += substring(start, end)
        start = end
        end = iterator.next()
    }
    return result
}

/** iOS `DailyChallengeLibrary`: the Practice Lab's bundled sets (`daily_challenge.json`). */
@Serializable
data class DailyChallengeLibrary(val sets: List<DailyChallengeSet>) {
    /** Problems that would make a set unplayable or unfair; empty when all sets are valid. */
    fun validate(): List<String> = sets.flatMap { set ->
        val issues = mutableListOf<String>()
        fun check(condition: Boolean, message: String) {
            if (!condition) issues += "Set ${set.id}: $message"
        }
        check(set.order.toSet() == DailyChallengeSet.Segment.entries.toSet() && set.order.size == 3, "order must list each segment once")
        check(set.pairs.size >= DailyChallengeRun.Rules().visiblePairs, "too few pairs")
        check(set.pairs.map { it.meaning }.toSet().size == set.pairs.size, "two pairs share a meaning")

        val stress = set.stress + listOfNotNull(set.wager?.stress)
        for (item in stress) {
            check(item.syllables.joinToString("") == item.word, "${item.word}: syllables don't spell the word")
            check(item.syllables.size > 1 && item.stressedIndex in item.syllables.indices, "${item.word}: bad stress")
        }
        for (item in set.spelling) {
            if (item.wrongIndex !in item.letters.indices) {
                check(false, "${item.word}: bad wrong index")
                continue
            }
            check(item.fixes.all { it.length <= 1 }, "${item.word}: a fix swaps or removes one letter, never adds one")
            check("" !in item.fixes.dropLast(1), "${item.word}: removing comes last")
            check(item.fixes.filter { item.applying(it) == item.word } == listOf(item.correctFix), "${item.word}: needs one right fix")
        }
        set.wager?.let { wager ->
            val found = wager.errors.map { it.wrongIndex }
            check(found.size in 1..3 && found.all { it in wager.letters.indices }, "${wager.word}: bad wager errors")
            check(found.zipWithNext().all { (a, b) -> b - a > 1 }, "${wager.word}: errors need a right letter between them")
            check(wager.errors.all { error -> error.fixes.count { it == error.correctFix } == 1 }, "${wager.word}: needs one right fix")
            check(wager.applying(wager.errors.indices) == wager.word, "${wager.word}: the fixes don't spell the word")
        }
        val words = set.pairs.map { it.word } + stress.map { it.word } + set.spelling.map { it.word }
        check(words.toSet().size == words.size, "a word appears twice")
        issues
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): DailyChallengeLibrary = json.decodeFromString(serializer(), text)
    }
}
