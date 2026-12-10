package com.syll.network

import com.syll.domain.LenientEnumSerializer
import com.syll.domain.Iso8601InstantSerializer
import com.syll.domain.NewWordReason

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant

/** `GET /me/learn-home` (FRONTEND_FLOW §6). */
@Serializable
data class LearnHome(
    val dueCount: Int,
    /** The number of open checkpoint challenges. */
    val checkpointAvailable: Int,
    /** Sessions counted towards the next challenge. Returns to 0 when a challenge opens. */
    val checkpointSessionsDone: Int,
    val checkpointSessionsRequired: Int,
    val learnedTotal: Int,
    /** Null from a backend that predates scope completion. */
    val scope: ScopeState? = null,
    val reviewLoad: ReviewLoad? = null,
    /** Null unless the free tier limits new words. */
    val freeAllowance: FreeAllowance? = null,
    /** The next Daily's estimated length. Null from an older backend. */
    val sessionSize: SessionSize? = null,
) {
    val checkpointProgress: Double
        get() = if (checkpointSessionsRequired <= 0) 0.0 else minOf(checkpointSessionsDone.toDouble() / checkpointSessionsRequired, 1.0)
}

enum class ScopeStatus(val raw: String) {
    OK("ok"), LOW("low"), EXHAUSTED("exhausted");

    object Serializer : LenientEnumSerializer<ScopeStatus>("ScopeStatus", entries.toTypedArray(), { it.raw }, OK)
}

/** How many new words the scope still holds and how many words the learner added. */
@Serializable
data class ScopeState(
    @Serializable(with = ScopeStatus.Serializer::class) val status: ScopeStatus,
    val remainingNewMeanings: Int,
    val pendingCustomMeanings: Int,
    val sessionsLeftEstimate: Int? = null,
    val topics: List<TopicRemaining> = emptyList(),
    /** Null from a backend that predates scope-and-level. */
    val organizedBy: String? = null,
    val priorityTopicIds: List<String>? = null,
    val sequential: Boolean? = null,
    /** "Learn one by one": the topic being learned and the next one; null otherwise. */
    val sequence: Sequence? = null,
    /** Priority (or sequential) topics the latest Daily finished; stays until the next Daily is planned. */
    val justCompletedTopicIds: List<String>? = null,
) {
    @Serializable
    data class Sequence(val currentTopicId: String? = null, val nextTopicId: String? = null)

    @Serializable
    data class TopicRemaining(val topicId: String, val remainingNewMeanings: Int, val totalMeanings: Int)
}

@Serializable
enum class NewWordOverrideMode {
    @SerialName("until_date") UNTIL_DATE,
    @SerialName("until_backlog_clear") UNTIL_BACKLOG_CLEAR,
}

/** A temporary lower number of new words the learner chose. */
@Serializable
data class NewWordOverride(
    val value: Int,
    val mode: NewWordOverrideMode,
    @Serializable(with = Iso8601InstantSerializer::class) val until: Instant? = null,
)

@Serializable
data class ReviewLoad(
    val backlog: Int,
    val dueCap: Int,
    val effectiveNewPerSession: Int,
    @Serializable(with = NewWordReason.Serializer::class) val newWordReason: NewWordReason,
    val override: NewWordOverride? = null,
    val autoBalance: Boolean,
    /** The server's "ask now" flag; the app still shows it at most once per launch and never mid-session. */
    val promptChoice: Boolean,
) {
    companion object {
        /** Above this, Home shows the backlog line and offers an extra review session. */
        const val STATUS_THRESHOLD = 10
    }
}

@Serializable
data class SessionSize(
    @Serializable(with = Mode.Serializer::class) val mode: Mode,
    val sessionMinutes: Int? = null,
    /** The next Daily's estimated length; 0 when there is nothing to learn. */
    val estimatedMinutes: Int,
    /** What the next Daily holds, as the planner would pick it. Null from an older backend. */
    val content: SessionContent? = null,
) {
    enum class Mode(val raw: String) {
        AUTO("auto"), FIXED("fixed");

        object Serializer : LenientEnumSerializer<Mode>("SessionSize.Mode", entries.toTypedArray(), { it.raw }, FIXED)
    }
}

@Serializable
data class SessionContent(
    val reviews: Int,
    /** New Words, auto mode's unused expansion slots included. */
    val newWords: Int,
    /** New meanings of words the learner already knows. */
    val expansions: Int,
)

/** `freeAllowance`: present only while the free tier limits new words. */
@Serializable
data class FreeAllowance(val used: Int, val max: Int, val remaining: Int)

@Serializable
internal data class ReviewLoadAck(val backlog: Int)

@Serializable
internal data class OverrideRequest(val value: Int, val mode: NewWordOverrideMode, val until: String?)

@Serializable
internal data class OverrideResponse(val override: NewWordOverride)
