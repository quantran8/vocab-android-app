package com.syll.domain

import kotlinx.serialization.Serializable

/**
 * iOS `LearningPreferences`: what the learner chose during onboarding. Weekdays use `Calendar` numbering
 * (1 = Sunday … 7 = Saturday), like iOS. Immutable: every change returns a copy.
 */
@Serializable
data class LearningPreferences(
    /** One collection at a time; [topicIds] always belong to it. */
    val collectionId: String,
    /** Topic collections: the topics the learner chose. A level collection is learned whole, so this holds every topic. */
    val topicIds: Set<String>,
    /** Level collections only: topics whose new words come first. It orders, it never filters. */
    val priorityTopicIds: Set<String> = emptySet(),
    /** Topic collections only: finish one chosen topic before the next, in [topicOrder]. */
    val sequentialTopics: Boolean = false,
    /** The order for [sequentialTopics]. May hold stale or missing ids; read it through [orderedTopicIds]. */
    val topicOrder: List<String> = emptyList(),
    /** New words per session in fixed mode. Kept while in auto mode so switching back restores it. */
    val wordsPerDay: Int,
    /** Auto mode's session length; null means fixed mode ([wordsPerDay] new words, kept exactly). A plan saved before auto mode existed was a fixed goal. */
    val sessionMinutes: Int? = null,
    /** Daily adds up to three further meanings of words the learner knows well (backend `expandKnownWords`). */
    val expandKnownWords: Boolean = true,
    /** Null follows [wordsPerDay] (see [effectiveReviewsPerSession]). */
    val reviewsPerSession: Int? = null,
    /** Read-aloud tasks in Daily (backend `dailySpeaking`, off by default). Never moves progress. */
    val dailySpeaking: Boolean = false,
    val learningDays: Set<Int>,
    val reminderEnabled: Boolean,
    val reminderHour: Int,
    val reminderMinute: Int,
) {
    val collection: VocabCollection? get() = TopicCatalog.collection(collectionId)

    val isComplete: Boolean
        get() = collection != null && topicIds.isNotEmpty() && learningDays.isNotEmpty() && wordsPerDay in WORDS_PER_DAY_RANGE

    val isEveryDay: Boolean get() = learningDays == ALL_WEEKDAYS
    val isAutoSize: Boolean get() = sessionMinutes != null
    /** Sessions per Journey segment: one per learning day. */
    val weeklySessionGoal: Int get() = learningDays.size

    /** The backend's rule: the chosen number, else the new-word goal but never below the minimum. */
    val effectiveReviewsPerSession: Int get() = reviewsPerSession ?: maxOf(wordsPerDay, REVIEWS_PER_SESSION_FOLLOW_MIN)

    fun adjustReviewsPerSession(amount: Int): LearningPreferences =
        copy(reviewsPerSession = (effectiveReviewsPerSession + amount).coerceIn(REVIEWS_PER_SESSION_RANGE))

    fun adjustWordsPerDay(amount: Int): LearningPreferences =
        copy(wordsPerDay = (wordsPerDay + amount).coerceIn(WORDS_PER_DAY_RANGE))

    val isByLevel: Boolean get() = collection?.isByLevel == true

    /** A level collection is learned whole; a topic collection starts with nothing chosen. */
    fun selectCollection(id: String): LearningPreferences {
        val next = TopicCatalog.collection(id)
        if (id == collectionId || next == null) return this
        return copy(
            collectionId = id,
            topicIds = if (next.isByLevel) next.topicIds else emptySet(),
            priorityTopicIds = emptySet(),
            sequentialTopics = false,
            topicOrder = emptyList(),
        )
    }

    /** Adds or removes a priority topic. Never limited: a cap would be a hidden threshold. */
    fun togglePriorityTopic(id: String): LearningPreferences {
        if (!isByLevel || collection?.topicIds?.contains(id) != true) return this
        return copy(priorityTopicIds = if (id in priorityTopicIds) priorityTopicIds - id else priorityTopicIds + id)
    }

    /** The chosen topics in learning order: [topicOrder] first, then any chosen topic it lacks in catalog order. */
    val orderedTopicIds: List<String>
        get() {
            val chosen = collection?.topics?.map { it.id }?.filter { it in topicIds }.orEmpty()
            val ordered = topicOrder.filter { it in chosen }.distinct()
            return ordered + chosen.filter { it !in ordered }
        }

    /** What is sent as the scope's topics: in learning order when learning one by one. */
    val scopeTopicIds: List<String> get() = if (sequentialTopics) orderedTopicIds else topicIds.toList()

    /** Learning one by one needs two topics to order, and only a topic collection has them to choose. */
    val canLearnSequentially: Boolean get() = !isByLevel && topicIds.size >= 2

    /** Moves the topic at [from] so it ends up at index [to] of [orderedTopicIds]. */
    fun moveTopic(from: Int, to: Int): LearningPreferences {
        val order = orderedTopicIds.toMutableList()
        if (from !in order.indices) return this
        val id = order.removeAt(from)
        order.add(to.coerceIn(0, order.size), id)
        return copy(topicOrder = order)
    }

    /** Priority topics in catalog order. */
    val priorityTopics: List<Topic> get() = collection?.topics?.filter { it.id in priorityTopicIds }.orEmpty()

    /** Adds or removes a topic. Never limited: the free plan limits new words, not topics. */
    fun toggleTopic(id: String): LearningPreferences {
        if (collection?.topicIds?.contains(id) != true) return this
        val next = if (id in topicIds) {
            copy(topicIds = topicIds - id)
        } else {
            // A newly chosen topic comes last in the order.
            val added = copy(topicIds = topicIds + id)
            if (sequentialTopics) added.copy(topicOrder = added.orderedTopicIds.filter { it != id } + id) else added
        }
        return if (next.topicIds.size < 2) next.copy(sequentialTopics = false) else next
    }

    val hasAllTopics: Boolean get() = collection?.let { topicIds == it.topicIds } ?: false

    /** "Select all" when some topics are missing, "Clear all" when all are selected. */
    fun toggleAllTopics(): LearningPreferences {
        val next = copy(topicIds = if (hasAllTopics) emptySet() else collection?.topicIds ?: emptySet())
        return if (next.topicIds.size < 2) next.copy(sequentialTopics = false) else next
    }

    fun toggleDay(weekday: Int): LearningPreferences {
        if (weekday !in ALL_WEEKDAYS) return this
        return copy(learningDays = if (weekday in learningDays) learningDays - weekday else learningDays + weekday)
    }

    /** "Every day" when some days are missing, "Clear all" when all are selected. */
    fun toggleEveryDay(): LearningPreferences = copy(learningDays = if (isEveryDay) emptySet() else ALL_WEEKDAYS)

    companion object {
        /** Matches the backend's `dailyNewWordGoal` limits. */
        val WORDS_PER_DAY_RANGE = 1..30
        /** Matches the backend's `reviewsPerSession` limits. */
        val REVIEWS_PER_SESSION_RANGE = 1..50
        /** Floor for the unset value, which follows [wordsPerDay] (backend `followMin`). */
        const val REVIEWS_PER_SESSION_FOLLOW_MIN = 5
        val ALL_WEEKDAYS: Set<Int> = (1..7).toSet()
        /** Auto mode's lengths (backend `sessionMinutes`). */
        val SESSION_MINUTE_CHOICES = listOf(5, 10, 15)
        const val DEFAULT_SESSION_MINUTES = 10

        val DEFAULT = LearningPreferences(
            collectionId = "everyday",
            topicIds = setOf("everyday-english", "travel"),
            wordsPerDay = 5,
            sessionMinutes = DEFAULT_SESSION_MINUTES,
            expandKnownWords = true,
            reviewsPerSession = null,
            dailySpeaking = false,
            learningDays = setOf(2, 3, 4, 5, 6),
            reminderEnabled = true,
            reminderHour = 20,
            reminderMinute = 0,
        )
    }
}
