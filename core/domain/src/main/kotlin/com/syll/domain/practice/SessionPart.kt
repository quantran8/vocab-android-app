package com.syll.domain.practice

/**
 * iOS `SessionPart`: a stretch of a plan with its own progress and, for the daily parts, its own opening screen
 * (ios_app docs/DESIGN_SYSTEM.md 6.1).
 */
data class SessionPart(val kind: Kind, val range: IntRange) {
    enum class Kind {
        REVIEW, NEW_WORDS, NEW_MEANINGS,
        /** Random, Weak, Speaking, a checkpoint: no parts to tell apart, so no opening screen. */
        PRACTICE,
    }

    companion object {
        /** Review, then new words, then further meanings of known words. */
        fun split(steps: List<PlanStep>): List<SessionPart> {
            val reviewEnd = steps.takeWhile { it.isDueReview }.size
            val review = if (reviewEnd > 0) listOf(SessionPart(Kind.REVIEW, 0 until reviewEnd)) else emptyList()
            if (reviewEnd == steps.size) return review
            if (steps.none { it is PlanStep.Learn }) {
                return review + SessionPart(if (reviewEnd > 0) Kind.NEW_WORDS else Kind.PRACTICE, reviewEnd until steps.size)
            }
            return review + when (val start = meaningsStart(steps)) {
                null -> listOf(SessionPart(Kind.NEW_WORDS, reviewEnd until steps.size))
                reviewEnd -> listOf(SessionPart(Kind.NEW_MEANINGS, reviewEnd until steps.size))
                else -> listOf(SessionPart(Kind.NEW_WORDS, reviewEnd until start), SessionPart(Kind.NEW_MEANINGS, start until steps.size))
            }
        }

        /**
         * Where the new meanings begin, or null when there are none or they share a batch with new words (older
         * backend): a batch shows its cards back to back, so a new word's card right before the first meaning means
         * one batch.
         */
        private fun meaningsStart(steps: List<PlanStep>): Int? {
            var start = steps.indexOfFirst { it.isExpansionCard }
            if (start < 0 || steps.drop(start).any { it is PlanStep.Learn && !it.isExpansionCard }) return null
            while (start > 0 && (steps[start - 1] as? PlanStep.Practice)?.phase == TaskPhase.KNOWN_CHECK) start -= 1
            if (start > 0 && steps[start - 1] is PlanStep.Learn) return null
            return start
        }

        private val PlanStep.isExpansionCard: Boolean get() = this is PlanStep.Learn && card.isExpansion
    }
}

/** iOS `ReviewWord`: one word the session reviews. */
data class ReviewWord(val id: String, val lemma: String, val topic: String? = null)

/** iOS `FinishedPart`: a part just gone through, counted on the next part's opening screen. It says "done", never "right". */
data class FinishedPart(
    val kind: SessionPart.Kind,
    /** Reviewed or learned in it; empty when they aren't known (older backend, failed lookup) or all were passed. */
    val words: List<String> = emptyList(),
    /** New words passed with "I know this meaning", so not learned here. */
    val knownCount: Int = 0,
)

/** iOS `PartOpening`: what a part's opening screen shows. */
data class PartOpening(
    /** The part just finished, in this plan or in the one saved right before it. */
    val finished: FinishedPart?,
    /** One group, except in an older backend's plan that mixes new words and new meanings. */
    val groups: List<Group>,
) {
    /** [topic] is set for a reviewed word. */
    data class Word(val text: String, val topic: String? = null)

    data class Group(val kind: SessionPart.Kind, val words: List<Word>)

    companion object {
        /** Null when there is nothing to list, so the part starts straight away. */
        fun of(part: SessionPart, finished: FinishedPart?, steps: List<PlanStep>, reviewWords: List<ReviewWord>): PartOpening? {
            val cards = steps.slice(part.range).mapNotNull { (it as? PlanStep.Learn)?.card }
            val groups = when (part.kind) {
                SessionPart.Kind.REVIEW -> listOf(Group(part.kind, reviewWords.map { Word(it.lemma, it.topic) }))
                SessionPart.Kind.NEW_WORDS, SessionPart.Kind.NEW_MEANINGS -> {
                    val (meanings, words) = cards.partition { it.isExpansion }
                    listOf(
                        Group(SessionPart.Kind.NEW_WORDS, words.map { Word(it.word) }),
                        Group(SessionPart.Kind.NEW_MEANINGS, meanings.map { Word(it.word) }),
                    )
                }
                SessionPart.Kind.PRACTICE -> emptyList()
            }.filter { it.words.isNotEmpty() }
            return if (groups.isEmpty()) null else PartOpening(finished, groups)
        }
    }
}
