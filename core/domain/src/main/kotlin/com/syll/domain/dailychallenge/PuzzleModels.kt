package com.syll.domain.dailychallenge

import com.syll.domain.AppLanguage
import com.syll.domain.LenientEnumSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

// Wire (backend FRONTEND_FLOW §19, backend docs/daily-challenge.md §7)

@Serializable(with = PuzzleState.Serializer::class)
enum class PuzzleState(val raw: String) {
    HIDDEN("hidden"),
    PIECE("piece"),
    READY("ready"),
    REPLAY("replay"),
    LOCKED("locked"),
    WAITING("waiting");

    object Serializer : LenientEnumSerializer<PuzzleState>("PuzzleState", entries.toTypedArray(), { it.raw }, HIDDEN)
}

/** `GET /me/puzzle`. */
@Serializable
data class PuzzleOverview(
    val state: PuzzleState,
    val wordsNeeded: Int? = null,
    /** Null when nothing is being counted. */
    val studyDaysNeeded: Int? = null,
    val studyTodayCounts: Boolean? = null,
    /** The turn with an attempt still open, or the one that can be replayed. */
    val turnId: String? = null,
    val replayRequiresAd: Boolean? = null,
    /** The round a replay starts at (the one the hearts ran out in); null from a backend that replays the whole turn. */
    val replaySegment: DailyChallengeSet.Segment? = null,
    val waitingPieces: Int? = null,
    /** Null until a set is released. */
    val set: PuzzleSetInfo? = null,
)

@Serializable
data class PuzzleSetInfo(
    val id: String,
    val isComplete: Boolean,
    val pictures: List<Picture>,
    val current: Current? = null,
) {
    @Serializable
    data class Picture(
        /** From 1. */
        val picture: Int,
        val pieces: Int,
        val placed: List<Int>,
        /** Only for finished pictures and the current one. */
        val imageUrl: String? = null,
        /** By language code (`vi`, `pt`, `zh`…); only once the picture is finished. */
        val names: Map<String, String>? = null,
    )

    @Serializable
    data class Current(
        /** From 1. */
        val picture: Int,
        val tray: List<Int>,
    )
}

@Serializable
data class PuzzleCollectionResponse(val sets: List<PuzzleSetInfo>)

/** The questions of one attempt, as `POST /puzzle/turns` and `…/replay` send them. */
@Serializable
data class PuzzleAttemptPlan(
    val turnId: String,
    val attemptId: String,
    val kind: String,
    val rules: DailyChallengeRun.Rules,
    val reward: DailyChallengeRun.Reward,
    val order: List<DailyChallengeSet.Segment>,
    val match: List<DailyChallengeSet.Pair>,
    val stress: List<DailyChallengeSet.StressItem>,
    val spelling: List<DailyChallengeSet.SpellingItem>,
    val wager: DailyChallengeSet.Wager? = null,
    val notice: Notice,
    /** A replay's first round; the rounds before it stay cleared. Null: from the first round. */
    val startSegment: DailyChallengeSet.Segment? = null,
) {
    @Serializable
    data class Notice(val repeatsWords: Boolean, val isShort: Boolean)

    val isReplay: Boolean get() = kind == "replay"

    /** Where in [order] the attempt starts. */
    val startIndex: Int get() = startSegment?.let { order.indexOf(it).takeIf { index -> index >= 0 } } ?: 0

    val content: DailyChallengeSet
        get() {
            // A stable number from the attempt, for the board's first layout (iOS djb2 over unicode scalars, masked to 16 bits).
            var id = 5381
            attemptId.codePoints().forEach { id = (id * 33 + it) and 0xFFFF }
            return DailyChallengeSet(id = id, order = order, pairs = match, stress = stress, spelling = spelling, wager = wager)
        }
}

/** `POST /puzzle/attempts/{id}/commit`. */
@Serializable
data class PuzzleCommitResponse(val result: Result) {
    @Serializable
    data class Result(val outcome: String, val heartsLeft: Int, val pieces: Int, val waitingPieces: Int, val canReplay: Boolean)
}

/** `POST /puzzle/placements`. */
@Serializable
data class PuzzlePlacementResponse(
    val waitingPieces: Int,
    val pictureCompleted: Boolean,
    val setCompleted: Boolean,
    val current: PuzzleSetInfo.Current? = null,
)

/** One answer, in the order given; the server grades the attempt from these alone. */
@Serializable
sealed interface PuzzleEvent {
    @Serializable @SerialName("match")
    data class Match(val wordQuestionId: String, val meaningQuestionId: String) : PuzzleEvent

    @Serializable @SerialName("stress")
    data class Stress(val questionId: String, val syllableIndex: Int) : PuzzleEvent

    /** No fix: the tapped letter was right, which ends the question. */
    @Serializable @SerialName("spelling")
    data class Spelling(val questionId: String, val letterIndex: Int, val fix: String? = null) : PuzzleEvent

    @Serializable @SerialName("wager")
    data class Wager(val accepted: Boolean) : PuzzleEvent

    @Serializable @SerialName("wager_letter")
    data class WagerLetter(val letterIndex: Int, val fix: String) : PuzzleEvent

    @Serializable @SerialName("wager_word_done")
    data object WagerWordDone : PuzzleEvent

    @Serializable @SerialName("wager_stress")
    data class WagerStress(val syllableIndex: Int) : PuzzleEvent
}

/** iOS `PuzzleCommitBody`. Encoded once: a retry must send the same bytes. Keys sorted, as iOS encodes it. */
data class PuzzleCommitBody(
    val endedAt: Instant,
    val segmentSeconds: Map<String, Double>,
    val events: List<PuzzleEvent>,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("endedAt", formatter.format(endedAt))
        putJsonArray("events") {
            events.forEachIndexed { index, event -> add(eventJson(index + 1, event)) }
        }
        if (segmentSeconds.isNotEmpty()) {
            putJsonObject("segmentSeconds") { segmentSeconds.toSortedMap().forEach { (key, value) -> put(key, value) } }
        }
    }

    fun encoded(): ByteArray = toJson().toString().toByteArray(Charsets.UTF_8)

    private fun eventJson(seq: Int, event: PuzzleEvent): JsonObject {
        val fields = sortedMapOf<String, JsonPrimitive>("seq" to JsonPrimitive(seq))
        when (event) {
            is PuzzleEvent.Match -> {
                fields["type"] = JsonPrimitive("match")
                fields["wordQuestionId"] = JsonPrimitive(event.wordQuestionId)
                fields["meaningQuestionId"] = JsonPrimitive(event.meaningQuestionId)
            }
            is PuzzleEvent.Stress -> {
                fields["type"] = JsonPrimitive("stress")
                fields["questionId"] = JsonPrimitive(event.questionId)
                fields["syllableIndex"] = JsonPrimitive(event.syllableIndex)
            }
            is PuzzleEvent.Spelling -> {
                fields["type"] = JsonPrimitive("spelling")
                fields["questionId"] = JsonPrimitive(event.questionId)
                fields["letterIndex"] = JsonPrimitive(event.letterIndex)
                event.fix?.let { fields["fix"] = JsonPrimitive(it) }
            }
            is PuzzleEvent.Wager -> {
                fields["type"] = JsonPrimitive("wager")
                fields["accepted"] = JsonPrimitive(event.accepted)
            }
            is PuzzleEvent.WagerLetter -> {
                fields["type"] = JsonPrimitive("wager_letter")
                fields["letterIndex"] = JsonPrimitive(event.letterIndex)
                fields["fix"] = JsonPrimitive(event.fix)
            }
            PuzzleEvent.WagerWordDone -> fields["type"] = JsonPrimitive("wager_word_done")
            is PuzzleEvent.WagerStress -> {
                fields["type"] = JsonPrimitive("wager_stress")
                fields["syllableIndex"] = JsonPrimitive(event.syllableIndex)
            }
        }
        return JsonObject(fields)
    }

    private companion object {
        val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX").withZone(ZoneOffset.UTC)
    }
}

// What the screens show

/** A picture's painting: a crop of the Lab's demo painting, or the real one from the server. */
sealed interface PuzzleArt {
    data class Demo(val crop: PuzzleSet.Crop) : PuzzleArt
    data class Remote(val url: String) : PuzzleArt
}

/** iOS `PuzzleBoard`: one set as the screens draw it, the Lab's or the server's. */
data class PuzzleBoard(
    /** The set's name: its year. */
    val id: String,
    val pictures: List<Picture>,
    /** Face-down pieces of the current picture. */
    val tray: List<Int>,
) {
    data class Picture(
        val pieces: Int,
        val placed: List<Int>,
        /** Null for a picture not reached yet: it is never shown. */
        val art: PuzzleArt? = null,
        /** By language code; only once finished. */
        val names: Map<String, String>? = null,
    ) {
        val isComplete: Boolean get() = placed.size == pieces

        fun name(language: AppLanguage): String {
            val names = names ?: return ""
            val code = language.tag
            return names[code] ?: names[code.substringBefore('-')] ?: names["en"] ?: names.values.firstOrNull() ?: ""
        }
    }

    val current: Int? get() = pictures.indexOfFirst { !it.isComplete }.takeIf { it >= 0 }
    val isComplete: Boolean get() = current == null && pictures.isNotEmpty()
    val completedCount: Int get() = pictures.count { it.isComplete }
    val pieceCount: Int get() = pictures.sumOf { it.pieces }
    val hasPlacedAny: Boolean get() = pictures.any { it.placed.isNotEmpty() }

    companion object {
        /** Keeps the pieces still lying where they were; new ones take the free places. */
        fun steadyTray(old: List<Int>, new: List<Int>): List<Int> {
            val tray = old.map { if (it in new) it else null }.toMutableList()
            for (piece in new) {
                if (piece in tray) continue
                val free = tray.indexOf(null)
                if (free >= 0) tray[free] = piece else tray += piece
            }
            return tray.filterNotNull()
        }

        fun from(info: PuzzleSetInfo, keeping: PuzzleBoard? = null): PuzzleBoard {
            val tray = info.current?.tray ?: emptyList()
            return PuzzleBoard(
                id = info.id,
                pictures = info.pictures.sortedBy { it.picture }.map {
                    Picture(pieces = it.pieces, placed = it.placed, art = it.imageUrl?.let(PuzzleArt::Remote), names = it.names)
                },
                tray = if (keeping?.id == info.id) steadyTray(keeping.tray, tray) else tray,
            )
        }
    }
}
