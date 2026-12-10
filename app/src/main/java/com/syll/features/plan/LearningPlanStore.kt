package com.syll.features.plan

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.syll.data.KeyValueStore
import com.syll.domain.CefrLevel
import com.syll.domain.LearningPreferences
import com.syll.domain.TopicCatalog
import com.syll.network.LearningScope
import com.syll.network.UserSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** iOS `PreferencesStoring`: where the plan lives on this device. */
interface PreferencesStoring {
    var preferences: LearningPreferences?
    var hasCompletedOnboarding: Boolean
    var pendingOnboarding: PendingOnboarding?
}

/** iOS `PendingOnboarding`: choices made before the account existed, sent once it does (FRONTEND_FLOW §3.1). */
@Serializable
data class PendingOnboarding(
    /** Null for a topic-organised collection, which has no level. */
    val level: CefrLevel? = null,
    val preferences: LearningPreferences,
)

/** iOS `UserDefaultsPreferencesStore`, on [KeyValueStore]. */
class KeyValuePreferencesStore(private val storage: KeyValueStore) : PreferencesStoring {
    private val json = Json { ignoreUnknownKeys = true }

    override var preferences: LearningPreferences?
        get() = storage.getString(PREFERENCES_KEY)?.let {
            runCatching { json.decodeFromString(LearningPreferences.serializer(), it) }.getOrNull()
        }
        set(value) = storage.putString(PREFERENCES_KEY, value?.let { json.encodeToString(LearningPreferences.serializer(), it) })

    override var hasCompletedOnboarding: Boolean
        get() = storage.getBoolean(COMPLETED_KEY)
        set(value) = storage.putBoolean(COMPLETED_KEY, value)

    override var pendingOnboarding: PendingOnboarding?
        get() = storage.getString(PENDING_KEY)?.let {
            runCatching { json.decodeFromString(PendingOnboarding.serializer(), it) }.getOrNull()
        }
        set(value) = storage.putString(PENDING_KEY, value?.let { json.encodeToString(PendingOnboarding.serializer(), it) })

    private companion object {
        const val PREFERENCES_KEY = "learningPreferences"
        const val COMPLETED_KEY = "hasCompletedOnboarding"
        const val PENDING_KEY = "pendingOnboarding"
    }
}

/** iOS `InMemoryPreferencesStore`. */
class InMemoryPreferencesStore(
    override var preferences: LearningPreferences? = null,
    override var hasCompletedOnboarding: Boolean = false,
    override var pendingOnboarding: PendingOnboarding? = null,
) : PreferencesStoring

/** iOS `ReminderScheduling`: one repeating reminder per learning day. */
fun interface ReminderScheduling {
    fun apply(preferences: LearningPreferences)
}

/** iOS `NoReminders`, for tests and previews. The app uses `AlarmReminderScheduler`. */
object NoReminders : ReminderScheduling {
    override fun apply(preferences: LearningPreferences) {}
}

/** iOS `LearningPlanStore`: the saved learning plan. Onboarding creates it; Profile edits it. */
class LearningPlanStore(private val storage: PreferencesStoring, private val reminders: ReminderScheduling) {
    var preferences by mutableStateOf(storage.preferences)
        private set
    var hasCompletedOnboarding by mutableStateOf(storage.hasCompletedOnboarding)
        private set
    var pendingOnboarding by mutableStateOf(storage.pendingOnboarding)
        private set

    val current: LearningPreferences get() = preferences ?: LearningPreferences.DEFAULT

    fun save(preferences: LearningPreferences) {
        if (!preferences.isComplete) return
        storage.preferences = preferences
        this.preferences = preferences
        reminders.apply(preferences)
    }

    fun rescheduleReminders() {
        reminders.apply(current)
    }

    /** Kept apart from [preferences]: saving those schedules reminders, which waits for the account. */
    fun savePending(pending: PendingOnboarding?) {
        storage.pendingOnboarding = pending
        pendingOnboarding = pending
    }

    fun completeOnboarding() {
        if (preferences == null) return
        storage.hasCompletedOnboarding = true
        hasCompletedOnboarding = true
    }

    /**
     * The account already has a plan (new device, or back after sign-out). The server owns the scope and daily goal;
     * learning days and reminders stay on this device.
     */
    fun adopt(scope: LearningScope, settings: UserSettings) {
        val collection = TopicCatalog.collection(scope.collectionId)
        // A level collection is learned whole and the server sends no topics for it.
        val scoped = if (collection != null && collection.isByLevel) {
            current.copy(
                collectionId = scope.collectionId,
                topicIds = collection.topicIds,
                priorityTopicIds = scope.priorityTopicIds.orEmpty().toSet() intersect collection.topicIds,
                sequentialTopics = false,
                topicOrder = emptyList(),
            )
        } else {
            val sequential = scope.sequential ?: false
            current.copy(
                collectionId = scope.collectionId,
                topicIds = scope.topicIds.orEmpty().toSet(),
                priorityTopicIds = emptySet(),
                sequentialTopics = sequential,
                topicOrder = if (sequential) scope.topicIds.orEmpty() else emptyList(),
            )
        }
        val next = scoped.copy(
            sessionMinutes = settings.sessionMinutes,
            // Auto mode has no goal on the server: keep this device's last fixed goal for switching back.
            wordsPerDay = settings.dailyNewWordGoal?.let { minOf(it, LearningPreferences.WORDS_PER_DAY_RANGE.last) } ?: current.wordsPerDay,
            expandKnownWords = settings.expandKnownWords ?: true,
            reviewsPerSession = settings.reviewsPerSession,
            dailySpeaking = settings.dailySpeaking ?: false,
        )
        storage.preferences = next
        preferences = next
        storage.hasCompletedOnboarding = true
        hasCompletedOnboarding = true
        // Signing in to an account that has a plan keeps that plan, not the one chosen before signing in.
        savePending(null)
    }

    /** The signed-in account hasn't finished onboarding, whatever this device remembers. */
    fun resetOnboarding() {
        storage.hasCompletedOnboarding = false
        hasCompletedOnboarding = false
    }

    /** The account was deleted: forget the plan and cancel its reminders. */
    fun erase() {
        reminders.apply(current.copy(reminderEnabled = false))
        storage.preferences = null
        preferences = null
        savePending(null)
        resetOnboarding()
    }
}
