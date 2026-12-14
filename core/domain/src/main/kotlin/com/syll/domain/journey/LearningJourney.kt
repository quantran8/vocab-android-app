package com.syll.domain.journey

import com.syll.domain.Iso8601InstantSerializer
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.ceil

/** iOS `JourneyPeriod`: the period the journey detail shows. Home always shows the current week. */
enum class JourneyPeriod(val raw: String) { WEEK("week"), MONTH("month"), ALL("all") }

/**
 * iOS `LearningJourney`: `GET /me/learning-journey` (backend FRONTEND_FLOW §17), history only, built from committed
 * sessions. Dates are the learner's local days as `yyyy-MM-dd`, in the server's `timezone`.
 */
@Serializable
data class LearningJourney(
    @Serializable(with = Iso8601InstantSerializer::class) val asOf: Instant,
    val timezone: String,
    /** The first day with any learning; null for a learner who hasn't finished a session yet. */
    val historyAvailableFrom: String? = null,
    val week: Week,
    val period: Period,
) {
    val hasHistory: Boolean get() = historyAvailableFrom != null

    /**
     * Whether the learner has a study day on [instant]'s local day (in the server's [timezone]). Looked up by date, not
     * `week.today`, so a summary loaded yesterday never says today is done.
     */
    fun hasStudied(instant: Instant): Boolean {
        val zone = runCatching { java.time.ZoneId.of(timezone) }.getOrDefault(java.time.ZoneId.systemDefault())
        val day = instant.atZone(zone).toLocalDate().toString()
        return week.days.any { it.date == day && it.completed == true }
    }

    @Serializable
    data class Day(
        val date: String,
        /** Null for days still ahead. */
        val completed: Boolean? = null,
        val completedSessions: Int? = null,
        val newWords: Int? = null,
        /** Meanings learned for the first time that day; null for days ahead or from an older backend. */
        val newMeanings: Int? = null,
    ) {
        val isFuture: Boolean get() = completed == null
        val localDate: LocalDate? get() = runCatching { LocalDate.parse(date) }.getOrNull()
    }

    @Serializable
    data class Week(
        val startDate: String,
        val endDateExclusive: String,
        val newWords: Int,
        /** Meanings learned for the first time this week (≥ [newWords]); null from an older backend. */
        val newMeanings: Int? = null,
        val completedSessions: Int,
        val activeDays: Int,
        /** Study days the learner aims for each week (the app sets it to the days they chose); null when unset. */
        val weeklySessionGoal: Int? = null,
        /** The week's newest words, at most three. Null from an older backend. */
        val recentWords: List<RecentWord>? = null,
        val days: List<Day>,
    ) {
        /** The last day that isn't ahead: today in the learner's time zone. */
        val today: Day? get() = days.lastOrNull { !it.isFuture }
        /** The goal counts study days, never sessions: a Daily split in two still makes one day. */
        val goalReached: Boolean get() = weeklySessionGoal?.let { activeDays >= it } ?: false
        /** The days that earned a stamp, in order. */
        val studiedDays: List<Day> get() = days.filter { it.completed == true }
        /** New words beyond the ones named on Home. */
        val otherNewWords: Int get() = maxOf(0, newWords - (recentWords?.size ?: 0))
    }

    @Serializable
    data class RecentWord(val wordId: String, val lemma: String)

    @Serializable
    data class PeakDay(val date: String, val sessions: Int)

    @Serializable
    data class GoalWeeks(val reached: Int, val total: Int)

    @Serializable
    data class Point(
        /** The bucket's last day (today for the bucket in progress). */
        val date: String,
        val cumulativeWords: Int,
    )

    @Serializable
    data class Period(
        val kind: String,
        val startDate: String,
        val endDateExclusive: String,
        /** day | month | quarter | year */
        val bucketGranularity: String,
        val wordsAtStart: Int? = null,
        val wordsAtEnd: Int? = null,
        val newWords: Int? = null,
        /** Meanings learned for the first time in the period; null from an older backend. */
        val newMeanings: Int? = null,
        val activeDays: Int? = null,
        val completedSessions: Int? = null,
        val reviewedMeanings: Int? = null,
        /** Distinct words with a reviewed meaning in the period. Null from an older backend: the row is left out. */
        val reviewedWords: Int? = null,
        /** Sessions as the learner sees them: one per results screen, a Daily's review → new words chain is one. */
        val studySessions: Int? = null,
        /** The day with the most sessions; shown only when it beats [typicalDaySessions]. */
        val peakDay: PeakDay? = null,
        /** The most common sessions-per-day among the period's study days. */
        val typicalDaySessions: Int? = null,
        /** Weeks that met the study-day goal; null without a goal. Ignored for `week` (the week's days say it). */
        val goalWeeks: GoalWeeks? = null,
        val points: List<Point> = emptyList(),
        /** The period's new words by topic, most first. Null from an older backend: the page hides the card. */
        val newWordsByTopic: List<TopicNewWords>? = null,
    ) {
        /** The figure beside "New words this …": the period's count, or the topics' sum when it is missing. */
        val topicNewWordsTotal: Int? get() = newWordsByTopic?.let { topics -> newWords ?: topics.sumOf { it.count } }
    }

    /** One topic's share of the period's new words (FRONTEND_FLOW §17). [topicId] null is the learner's own words. */
    @Serializable
    data class TopicNewWords(
        val topicId: String? = null,
        val title: String? = null,
        /** An SF Symbol name; the app maps the ones it knows. */
        val iosIcon: String? = null,
        /** The topic's colour, `#RRGGBB`; null for the own-words group or when unset. */
        val color: String? = null,
        val count: Int,
        /** The topic's newest words in the period, newest first, at most three. */
        val recentLemmas: List<String> = emptyList(),
        /** The topic was finished during the period: an event of the period, not progress. */
        val finishedInPeriod: Boolean = false,
    ) {
        val isOwnWords: Boolean get() = topicId == null
        /** The `topicId` query value of `GET /me/learning-journey/words`: the uuid, or "none" for the own words. */
        val wordsQueryKey: String get() = topicId ?: OWN_WORDS_KEY
        /** 0xRRGGBB, or null when the row falls back to the neutral colour. */
        val markHex: Int? get() = if (isOwnWords) null else com.syll.domain.HexColor.parse(color)
        /** The chip icon's colour: [markHex] darkened a quarter so light colours read on white; null draws Ink 600. */
        val iconHex: Int? get() = markHex?.let(::darkened)
        companion object {
            const val OWN_WORDS_KEY = "none"

            /** Each channel three quarters of the way from black. */
            fun darkened(hex: Int): Int {
                fun channel(shift: Int) = (Math.round(((hex shr shift) and 0xFF) * 0.75).toInt() and 0xFF) shl shift
                return channel(16) or channel(8) or channel(0)
            }
        }
    }
}

/** iOS `JourneyWordsPage`: `GET /me/learning-journey/words`, the period's new words (all, or one topic's), newest first. */
@Serializable
data class JourneyWordsPage(val total: Int, val items: List<JourneyWord>)

@Serializable
data class JourneyWord(
    val wordId: String,
    val lemma: String,
    /** The meanings of the word learned in the period, in learned order. */
    val meaningTexts: List<String> = emptyList(),
    /** The local day the word was first learned. */
    val learnedOn: String,
) {
    /** Every meaning as one line, for TalkBack (never clamped); a meaning's own synonyms keep their commas. */
    val glossary: String get() = meaningTexts.joinToString(MEANING_SEPARATOR)

    companion object {
        const val MEANING_SEPARATOR = " · "
    }
}

/**
 * iOS `JourneyBar`: one bar of the vocabulary card, the new words of one bucket of the period. Built from the
 * cumulative `points`, so every backend that drew the old line also draws the bars.
 */
data class JourneyBar(
    /** The bucket's first day. */
    val start: LocalDate,
    /** "T2", "3/11", "2025"; empty when the bar goes unlabelled (All, with many bars). */
    val label: String,
    /** The whole bucket, for the callout and TalkBack: "Thu, 26 Nov", "23–29/11", "Apr – Jun 2025". */
    val title: String,
    /** Null for a bucket still ahead (drawn as its label only). */
    val words: Int?,
    /** The bucket in progress, today's. */
    val isCurrent: Boolean,
) {
    companion object {
        /**
         * Week → one bar per day (all seven, the days ahead empty); Month → one per week (Monday start); All → one per
         * backend bucket (month up to 24, then quarter, then year), never more than 24 bars.
         */
        fun make(period: LearningJourney.Period, kind: JourneyPeriod, locale: Locale): List<JourneyBar> {
            val startDate = parse(period.startDate) ?: return emptyList()
            val endDate = parse(period.endDateExclusive) ?: return emptyList()
            val cumulative = period.points.mapNotNull { point -> parse(point.date)?.let { it to point.cumulativeWords } }
            val baseline = period.wordsAtStart ?: cumulative.firstOrNull()?.second ?: 0
            val today = cumulative.lastOrNull()?.first
            // New words learned in [from, to): the last cumulative before `to` minus the last before `from`.
            fun words(from: LocalDate, to: LocalDate): Int {
                val before = cumulative.lastOrNull { it.first < from }?.second ?: baseline
                val upTo = cumulative.lastOrNull { it.first < to }?.second ?: before
                return maxOf(0, upTo - before)
            }
            return when (kind) {
                JourneyPeriod.WEEK -> (0L until 7L).mapNotNull { offset ->
                    val day = startDate.plusDays(offset)
                    if (day >= endDate) return@mapNotNull null
                    val ahead = today?.let { day > it } ?: true
                    JourneyBar(
                        start = day,
                        label = JourneyLabels.weekday(day, locale),
                        title = JourneyLabels.dayTitle(day, locale),
                        words = if (ahead) null else words(day, day.plusDays(1)),
                        isCurrent = today == day,
                    )
                }
                JourneyPeriod.MONTH -> buildList {
                    var weekStart = startDate
                    while (weekStart < endDate) {
                        var next = weekStart.plusDays(1)
                        while (next < endDate && next.dayOfWeek != DayOfWeek.MONDAY) next = next.plusDays(1)
                        val ahead = today?.let { weekStart > it } ?: true
                        val current = today?.let { it >= weekStart && it < next } ?: false
                        add(
                            JourneyBar(
                                start = weekStart,
                                label = JourneyLabels.axis(weekStart, "day", locale),
                                title = JourneyLabels.range(weekStart, next.minusDays(1), locale),
                                words = if (ahead) null else words(weekStart, next),
                                isCurrent = current,
                            ),
                        )
                        weekStart = next
                    }
                }
                JourneyPeriod.ALL -> buildList {
                    // Each point closes its bucket; the bucket starts the day after the previous point.
                    var from = startDate
                    var lastYear: Int? = null
                    val granularity = period.bucketGranularity
                    val isWide = granularity != "day" && granularity != "year"
                    cumulative.forEachIndexed { index, (date, _) ->
                        val to = date.plusDays(1)
                        val year = from.year
                        // Few bars: every one labelled, or every second when month names would collide; many: only
                        // each year's first.
                        val label = when {
                            cumulative.size in 5..8 && isWide && index % 2 == 1 -> ""
                            cumulative.size <= 8 -> JourneyLabels.axis(from, granularity, locale)
                            year != lastYear -> year.toString()
                            else -> ""
                        }
                        lastYear = year
                        add(
                            JourneyBar(
                                start = from,
                                label = label,
                                title = title(from, date, granularity, locale),
                                words = words(from, to),
                                isCurrent = index == cumulative.size - 1,
                            ),
                        )
                        from = to
                    }
                }.let { if (it.size > 8) dropCrowdedLabels(it) else it }
            }
        }

        /**
         * A year label is wider than its bar: one too close to the next year's goes, so the latest year always keeps its
         * own (a first year of one month would otherwise print "2025" over "2026").
         */
        private fun dropCrowdedLabels(bars: List<JourneyBar>): List<JourneyBar> {
            val gap = ceil(bars.size * 0.12).toInt()
            var kept: Int? = null
            return bars.withIndex().reversed().map { (index, bar) ->
                if (bar.label.isEmpty()) return@map bar
                val next = kept
                if (next != null && next - index < gap) return@map bar.copy(label = "")
                kept = index
                bar
            }.reversed()
        }

        private fun title(from: LocalDate, through: LocalDate, granularity: String, locale: Locale): String = when (granularity) {
            "day" -> JourneyLabels.dayTitle(from, locale)
            "month" -> JourneyLabels.monthTitle(from, locale)
            "year" -> JourneyLabels.axis(from, granularity, locale)
            else -> JourneyLabels.monthRange(from, through, locale)
        }
    }
}

/** iOS `JourneyScale`: the y-axis of the bars, whole numbers from 0, a 1 / 2 / 5 × 10ⁿ step, at most four steps. */
object JourneyScale {
    fun ticks(max: Int): List<Int> {
        if (max <= 0) return listOf(0)
        var magnitude = 1
        while (true) {
            for (factor in listOf(1, 2, 5)) {
                val step = factor * magnitude
                if (step * 4 >= max) return (0..(max + step - 1) / step).map { it * step }
            }
            magnitude *= 10
        }
    }
}

/** iOS `JourneyWordGroup`: the period's word sheet groups its rows by time: Week → day, Month → week (Monday), All → month. */
data class JourneyWordGroup(
    /** The group's first day. */
    val start: LocalDate,
    /** "Thu, 26 Nov", "23–29/11", "November 2026". */
    val title: String,
    val words: List<JourneyWord>,
) {
    companion object {
        /** Groups newest-first words, keeping their order; a group may be cut short by paging. */
        fun make(words: List<JourneyWord>, kind: JourneyPeriod, locale: Locale): List<JourneyWordGroup> {
            val groups = mutableListOf<JourneyWordGroup>()
            for (word in words) {
                val day = parse(word.learnedOn) ?: continue
                val start = when (kind) {
                    JourneyPeriod.WEEK -> day
                    JourneyPeriod.MONTH -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    JourneyPeriod.ALL -> day.withDayOfMonth(1)
                }
                val last = groups.lastOrNull()
                if (last?.start == start) {
                    groups[groups.size - 1] = last.copy(words = last.words + word)
                } else {
                    groups += JourneyWordGroup(start, title(start, kind, locale), listOf(word))
                }
            }
            return groups
        }

        private fun title(start: LocalDate, kind: JourneyPeriod, locale: Locale): String = when (kind) {
            JourneyPeriod.WEEK -> JourneyLabels.dayTitle(start, locale)
            JourneyPeriod.MONTH -> JourneyLabels.range(start, start.plusDays(6), locale)
            JourneyPeriod.ALL -> JourneyLabels.monthTitle(start, locale)
        }
    }
}

/** iOS `JourneyDate`'s labels. The journey's days are calendar days, so they never shift with the device zone. */
object JourneyLabels {
    /** "Mon", "T2": a stamp's day and a Week bar's label. */
    fun weekday(day: LocalDate, locale: Locale): String = day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

    /** A bar label: day and month for daily buckets, else month and year, or the year alone. */
    fun axis(date: LocalDate, granularity: String, locale: Locale): String {
        val pattern = when (granularity) {
            "day" -> "d/M"
            "year" -> "yyyy"
            else -> "MMM yy"
        }
        return DateTimeFormatter.ofPattern(pattern, locale).format(date)
    }

    /** "Thu, 26 Nov". */
    fun dayTitle(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("EEE, d MMM", locale).format(day)

    /** "November 2026". */
    fun monthTitle(day: LocalDate, locale: Locale): String = DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(day)

    /** "Apr – Jun 2025"; both ends included. */
    fun monthRange(from: LocalDate, through: LocalDate, locale: Locale): String {
        val month = DateTimeFormatter.ofPattern("MMM", locale)
        val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", locale)
        return when {
            from.year != through.year -> "${monthYear.format(from)} – ${monthYear.format(through)}"
            from.month != through.month -> "${month.format(from)} – ${monthYear.format(through)}"
            else -> monthYear.format(through)
        }
    }

    /** "23–29/11", "30/11–6/12" across months, or "30/11" for a single day. */
    fun range(start: LocalDate, end: LocalDate, locale: Locale): String {
        val dayMonth = DateTimeFormatter.ofPattern("d/M", locale)
        if (start == end) return dayMonth.format(start)
        return if (start.month == end.month) "${DateTimeFormatter.ofPattern("d", locale).format(start)}–${dayMonth.format(end)}"
        else "${dayMonth.format(start)}–${dayMonth.format(end)}"
    }
}

private fun parse(day: String): LocalDate? = runCatching { LocalDate.parse(day) }.getOrNull()
