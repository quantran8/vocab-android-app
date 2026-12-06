package com.syll.domain.dailychallenge

import com.syll.domain.AppLanguage
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * iOS `PuzzleSet`: a year's set of 12 pictures. The Lab's copy is bundled (`puzzle_set.json`) and every picture is a
 * crop of one demo painting; the real ones come from the server.
 */
@Serializable
data class PuzzleSet(val id: String, val pictures: List<Picture>) {
    @Serializable
    data class Crop(val x: Double, val y: Double, val side: Double)

    @Serializable
    data class Picture(
        /** 5, 8, 10 or 15. */
        val pieces: Int,
        /** The part of the demo painting this picture shows, as shares of its side. */
        val crop: Crop,
        /** The order pieces come to the tray: background first, the subject last. */
        val order: List<Int>,
        val names: Map<String, String>,
    ) {
        fun name(language: AppLanguage): String = names[language.tag] ?: names["en"] ?: ""
    }

    val pieceCount: Int get() = pictures.sumOf { it.pieces }

    fun validate(): List<String> {
        val issues = mutableListOf<String>()
        if (pictures.size != 12) issues += "A set has 12 pictures"
        pictures.forEachIndexed { index, picture ->
            if (picture.pieces !in PuzzleCut.counts) issues += "Picture ${index + 1}: no cut into ${picture.pieces}"
            if (picture.order.sorted() != (0 until picture.pieces).toList()) issues += "Picture ${index + 1}: order must list each piece once"
        }
        return issues
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): PuzzleSet = json.decodeFromString(serializer(), text)
    }
}

/** iOS `PuzzleProgress`: the pieces a learner has placed, and those still to place. Lab only. */
@Serializable
class PuzzleProgress private constructor(
    /** Placed pieces of each picture that has any, in the order they were placed. */
    private var placed: Map<Int, List<Int>> = emptyMap(),
) {
    /** Earned but not placed yet. They never expire. */
    var waiting: Int = 0
        private set
    /** Face-down pieces of the current picture. A placed one is replaced where it lay. */
    var tray: List<Int> = emptyList()
        private set

    fun placed(picture: Int): List<Int> = placed[picture] ?: emptyList()

    fun isComplete(picture: Int, set: PuzzleSet): Boolean = placed(picture).size == set.pictures[picture].pieces

    /** Pictures are finished one after another; null once all are. */
    fun current(set: PuzzleSet): Int? = set.pictures.indices.firstOrNull { !isComplete(it, set) }

    fun completedCount(set: PuzzleSet): Int = current(set) ?: set.pictures.size

    /** Places nothing has been earned for yet. */
    fun remaining(set: PuzzleSet): Int = set.pieceCount - placed.values.sumOf { it.size } - waiting

    fun earn(pieces: Int, set: PuzzleSet) {
        waiting += minOf(pieces, remaining(set))
    }

    /** Null when there is nothing to place or the piece isn't in the tray; false when it doesn't fit there. */
    fun place(piece: Int, at: Int, set: PuzzleSet): Boolean? {
        val picture = current(set) ?: return null
        val slot = tray.indexOf(piece)
        if (waiting <= 0 || slot < 0 || at in placed(picture)) return null
        if (piece != at) return false
        placed = placed + (picture to placed(picture) + piece)
        waiting -= 1
        if (isComplete(picture, set)) {
            refillTray(set)
        } else {
            val next = set.pictures[picture].order.firstOrNull { it !in placed(picture) && it !in tray }
            tray = if (next != null) tray.toMutableList().also { it[slot] = next } else tray.toMutableList().also { it.removeAt(slot) }
        }
        return true
    }

    /** Lab only: everything placed but the last [open] pieces of the current picture (or of the whole set), with one to place. */
    fun skipAhead(open: Int = 1, wholeSet: Boolean, set: PuzzleSet) {
        val current = current(set) ?: return
        val last = if (wholeSet) set.pictures.size - 1 else current
        val next = placed.toMutableMap()
        for (picture in current..last) {
            val order = set.pictures[picture].order
            next[picture] = order.take(if (picture == last) order.size - open else order.size)
        }
        placed = next
        waiting = 1
        refillTray(set)
    }

    private fun refillTray(set: PuzzleSet) {
        val picture = current(set)
        tray = if (picture == null) emptyList() else set.pictures[picture].order.filter { it !in placed(picture) }.take(TRAY_SIZE)
    }

    override fun equals(other: Any?): Boolean =
        other is PuzzleProgress && placed == other.placed && waiting == other.waiting && tray == other.tray

    override fun hashCode(): Int = listOf(placed, waiting, tray).hashCode()

    companion object {
        const val TRAY_SIZE = 3

        operator fun invoke(set: PuzzleSet): PuzzleProgress = PuzzleProgress().also { it.refillTray(set) }
    }
}
