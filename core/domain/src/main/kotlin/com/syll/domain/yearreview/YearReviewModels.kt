package com.syll.domain.yearreview

import com.syll.domain.HexColor
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.ranking.TierKey
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * iOS `YearReviewResponse`: `GET /me/year-review` (backend FRONTEND_FLOW §20). Every page is optional: a null page is
 * left out. Days are the learner's local `yyyy-MM-dd`.
 */
@Serializable
data class YearReviewResponse(
    val today: String? = null,
    /** Null out of season (1/12 to 31/1). */
    val season: Season? = null,
    /** Newest first: the stamp album. */
    val years: List<YearEntry> = emptyList(),
    /** Null when the year isn't open or had no study day. */
    val review: YearReviewWire? = null,
) {
    @Serializable
    data class Season(val year: Int)

    @Serializable
    data class YearEntry(val year: Int, val edition: String? = null, val activeDays: Int, val newWords: Int)
}

@Serializable
data class YearReviewWire(
    val year: Int,
    val edition: String? = null,
    /** 1/12 of the year before to 30/11, both days included; optional for an older backend (the app then derives it). */
    val period: Period? = null,
    val pages: Pages,
) {
    @Serializable
    data class Period(val start: String, val end: String)

    @Serializable
    data class Pages(
        val opening: Opening,
        val vocabulary: Vocabulary? = null,
        val firstAndLatestWord: FirstAndLatest? = null,
        val topics: Topics? = null,
        val comeback: Comeback? = null,
        val reviews: Reviews? = null,
        val rhythm: Rhythm? = null,
        val studyHours: StudyHours? = null,
        val speaking: Speaking? = null,
        val effort: Effort? = null,
        val puzzle: Puzzle? = null,
    )

    @Serializable
    data class Opening(
        val firstStudyDay: String,
        /** Some of the year's words for the cover and the stamp's weave; optional until the server sends them. */
        val sampleLemmas: List<String>? = null,
    )

    @Serializable
    data class Vocabulary(
        val newWords: Int,
        val newMeaningsOfKnownWords: Int? = null,
        val months: List<Month> = emptyList(),
        val peakMonth: Month? = null,
    ) {
        /** [month] is "2027-03". */
        @Serializable
        data class Month(val month: String, val newWords: Int)
    }

    @Serializable
    data class Word(val lemma: String, val meaningText: String? = null, val learnedOn: String)

    @Serializable
    data class FirstAndLatest(val first: Word, val latest: Word? = null, val wordsBetween: Int? = null)

    @Serializable
    data class Topics(
        val topicCount: Int,
        val top: List<Topic> = emptyList(),
        val others: Others? = null,
        val wordsWithoutTopic: Int? = null,
        val finished: List<Finished>? = null,
    ) {
        @Serializable
        data class Topic(val title: String? = null, val iosIcon: String? = null, val color: String? = null, val count: Int)

        @Serializable
        data class Others(val topics: Int, val words: Int)

        @Serializable
        data class Finished(val title: String? = null)
    }

    @Serializable
    data class Comeback(val lemma: String, val meaningText: String? = null, val forgottenOn: List<String> = emptyList(), val rememberedOn: String)

    @Serializable
    data class Reviews(val reviewedWords: Int, val reviewedMeanings: Int, val masteredWordsNow: Int? = null)

    @Serializable
    data class Rhythm(
        val activeDays: Int,
        val studySessions: Int,
        val peakDay: PeakDay? = null,
        val goalWeeks: GoalWeeks? = null,
        val studiedWeeks: Int? = null,
    ) {
        @Serializable
        data class PeakDay(val date: String, val sessions: Int)

        @Serializable
        data class GoalWeeks(val reached: Int, val total: Int)
    }

    @Serializable
    data class StudyHours(
        val sessions: Int,
        /** 24 numbers: sessions started in each local hour. */
        val startHours: List<Int> = emptyList(),
        val peakStartHour: Int? = null,
    )

    @Serializable
    data class Speaking(val practicedWords: Int, val fluentWords: Int, val bestEver: Best? = null) {
        @Serializable
        data class Best(val lemma: String, val score: Double)
    }

    @Serializable
    data class Effort(
        val earnedLp: Int,
        val bestWeek: BestWeek? = null,
        val highestTierUnlocked: TierUnlock? = null,
        val bestRank: BestRank? = null,
    ) {
        @Serializable
        data class BestWeek(val weekStart: String, val lp: Int)

        @Serializable
        data class TierUnlock(val level: Int, val key: TierKey? = null)

        @Serializable
        data class BestRank(val weekStart: String, val rank: Int, val listedCount: Int)
    }

    @Serializable
    data class Puzzle(val piecesPlaced: Int, val completedPictures: Int, val pictures: List<Picture>? = null) {
        @Serializable
        data class Picture(val imageUrl: String? = null)
    }
}

/**
 * iOS `YearEdition`: a year's issue (ios_app docs/year-in-review.md §6). The frame and the data colours stay; the issue
 * changes the cover, the stamps, the way charts are printed and the album paper. Its look lives in the app.
 */
enum class YearEdition {
    Y2027, Y2028;

    companion object {
        /** The server's issue key. A key this build doesn't know shows as the first issue. */
        fun of(key: String?): YearEdition = if (key == "2028") Y2028 else Y2027
    }
}

/**
 * iOS `YearPeriod`: the twelve months a year's review counts, the last day included. Year Y counts 1/12 of Y−1 to
 * 30/11 of Y, the same for every learner and closed before the season opens, so its numbers never change.
 */
data class YearPeriod(val start: LocalDate, val end: LocalDate) {
    /** Calendar month of column `index` (0 = the period's first month, December). */
    fun month(index: Int): YearMonth = YearMonth.from(start).plusMonths(index.toLong())

    /** Column of a calendar month, null outside the period's twelve. */
    fun index(month: YearMonth): Int? =
        ChronoUnit.MONTHS.between(YearMonth.from(start), month).toInt().takeIf { it in 0 until 12 }

    /** Column of a "2027-03" month. */
    fun index(month: String): Int? = runCatching { YearMonth.parse(month) }.getOrNull()?.let(::index)

    fun index(date: LocalDate): Int? = index(YearMonth.from(date))

    companion object {
        /** 1 December of the year before to 30 November (FRONTEND_FLOW §20). */
        fun of(year: Int) = YearPeriod(LocalDate.of(year - 1, 12, 1), LocalDate.of(year, 11, 30))

        /** The server's period, "2026-12-01" … "2027-11-30"; null when malformed. */
        fun parse(start: String, end: String): YearPeriod? {
            val from = runCatching { LocalDate.parse(start) }.getOrNull() ?: return null
            val to = runCatching { LocalDate.parse(end) }.getOrNull() ?: return null
            return if (from <= to) YearPeriod(from, to) else null
        }
    }
}

enum class YearReviewPage { COVER, WORDS, FIRST_AND_LATEST, TOPICS, COMEBACK, REVIEW, RHYTHM, TIME, SPEAKING, EFFORT, PUZZLE, SHARE }

/**
 * iOS `YearReview`: one learner's year as Year in Review shows it (ios_app docs/year-in-review.md). Every part is
 * optional on purpose: a page with nothing to say is left out, so a short year is a shorter flow, never a different one.
 * Days are the server's local days.
 */
data class YearReview(
    val year: Int,
    val edition: YearEdition,
    /**
     * What the year counts: 1/12 of the year before to 30/11, the same for every learner and closed before the
     * season opens, so the numbers never change (ios_app docs/year-in-review.md §2).
     */
    val period: YearPeriod,
    val firstDay: LocalDate,
    val newWords: Int,
    /** `newMeanings − newWords`: meanings learned this year that weren't a word's first. */
    val extraMeanings: Int,
    /** New words per month of the period, December of the year before first; null for months before the first study day. */
    val monthlyWords: List<Int?>,
    /** Calendar month (1–12) of the busiest column. */
    val peakMonth: Int?,
    val first: Word?,
    val latest: Word?,
    val wordsBetween: Int,
    /** Some of the year's words, for the cover and the big stamp's weave. */
    val lemmas: List<String>,
    /** At most six, most words first. */
    val topics: List<Topic>,
    val topicCount: Int,
    val otherTopics: Int,
    val otherTopicWords: Int,
    /** Words learned outside every topic (the learner's own). */
    val ownWords: Int,
    val finishedTopics: List<String>,
    val comeback: Comeback?,
    val reviewedWords: Int,
    val reviews: Int,
    val mastered: Int,
    val studyDays: Int,
    val sessions: Int,
    val weeksStudied: Int,
    val goalWeeks: GoalWeeks?,
    val busiestDay: BusiestDay?,
    /** Sessions by the hour they started, 0–23, in the learner's time zone; empty under five sessions. */
    val sessionsByHour: List<Int>,
    val speaking: Speaking?,
    val effort: Effort?,
    val puzzle: Puzzle?,
) {
    data class Word(val lemma: String, val meaning: String?, val date: LocalDate)

    /** [color] is 0xRRGGBB, null when the server has none; [icon] an SF Symbol name. */
    data class Topic(val title: String, val words: Int, val color: Int?, val icon: String)

    data class Comeback(val lemma: String, val meaning: String?, val misses: List<LocalDate>, val remembered: LocalDate)

    data class BusiestDay(val date: LocalDate, val sessions: Int)

    data class GoalWeeks(val reached: Int, val total: Int)

    data class Speaking(
        val words: Int,
        val fluent: Int,
        /** The best score ever, not this year's: the server keeps no history of takes. */
        val best: Best?,
    ) {
        data class Best(val lemma: String, val score: Int)
    }

    data class Rank(val rank: Int, val listed: Int, val weekStart: LocalDate)

    data class Effort(
        val lp: Int,
        val bestWeekStart: LocalDate?,
        val bestWeekLp: Int?,
        /** The highest Tier unlocked this year. */
        val tierLevel: Int?,
        val tierKey: TierKey?,
        val rank: Rank?,
    )

    data class Puzzle(val completed: Int, val pictures: List<PuzzleArt>, val pieces: Int)

    enum class DayPart(val hours: List<Int>) {
        // Morning 5–12, afternoon 12–18, evening 18–23, night 23–5 (FRONTEND_FLOW §20).
        MORNING((5 until 12).toList()),
        AFTERNOON((12 until 18).toList()),
        EVENING((18 until 23).toList()),
        NIGHT(listOf(23, 0, 1, 2, 3, 4));

        fun sessions(byHour: List<Int>): Int = hours.sumOf { byHour[it] }
    }

    data class MainDayPart(val part: DayPart, val share: Double)

    /** One rule for every page: no data, no page (ios_app docs/year-in-review.md §3). */
    val pages: List<YearReviewPage>
        get() = buildList {
            add(YearReviewPage.COVER)
            if (newWords > 0) add(YearReviewPage.WORDS)
            if (first != null) add(YearReviewPage.FIRST_AND_LATEST)
            if (topics.isNotEmpty()) add(YearReviewPage.TOPICS)
            if (comeback != null) add(YearReviewPage.COMEBACK)
            if (reviews > 0) add(YearReviewPage.REVIEW)
            add(YearReviewPage.RHYTHM)
            if (sessionsByHour.size == 24 && sessionsByHour.sum() >= MINIMUM_SESSIONS_FOR_TIME) add(YearReviewPage.TIME)
            if (speaking != null && speaking.words > 0) add(YearReviewPage.SPEAKING)
            if (effort != null && effort.lp > 0) add(YearReviewPage.EFFORT)
            if (puzzle != null) add(YearReviewPage.PUZZLE)
            add(YearReviewPage.SHARE)
        }

    /** The part of the day most sessions started in, with its share of all sessions. */
    val mainDayPart: MainDayPart?
        get() {
            val total = sessionsByHour.sum()
            if (sessionsByHour.size != 24 || total <= 0) return null
            val best = DayPart.entries.maxBy { it.sessions(sessionsByHour) }
            return MainDayPart(best, best.sessions(sessionsByHour).toDouble() / total)
        }

    val busiestHour: Int? get() = sessionsByHour.indices.maxByOrNull { sessionsByHour[it] }

    /** Named only when the year has more than one month of words. */
    val busiestMonth: Int? get() = if (monthlyWords.count { it != null } > 1) peakMonth else null

    /** Days from the first word to the latest. */
    val daysBetweenFirstAndLatest: Int
        get() = if (first != null && latest != null) ChronoUnit.DAYS.between(first.date, latest.date).toInt() else 0

    companion object {
        const val MINIMUM_SESSIONS_FOR_TIME = 5

        /**
         * Only what the album's entry knows (year, issue, the two figures): the stamp of a year whose pages didn't
         * load, so the album never shows a gap or zeros. Its weave has no words of the year.
         */
        fun stampOf(entry: YearReviewResponse.YearEntry) = YearReview(
            year = entry.year, edition = YearEdition.of(entry.edition), period = YearPeriod.of(entry.year), firstDay = YearPeriod.of(entry.year).start,
            newWords = entry.newWords, extraMeanings = 0, monthlyWords = List(12) { null }, peakMonth = null, first = null, latest = null,
            wordsBetween = 0, lemmas = emptyList(), topics = emptyList(), topicCount = 0, otherTopics = 0, otherTopicWords = 0, ownWords = 0,
            finishedTopics = emptyList(), comeback = null, reviewedWords = 0, reviews = 0, mastered = 0, studyDays = entry.activeDays,
            sessions = 0, weeksStudied = 0, goalWeeks = null, busiestDay = null, sessionsByHour = emptyList(), speaking = null,
            effort = null, puzzle = null,
        )

        /** The server's year as the pages draw it. A null page stays out; a malformed day drops only its part. */
        fun from(wire: YearReviewWire): YearReview? {
            val pages = wire.pages
            val firstDay = day(pages.opening.firstStudyDay) ?: return null
            val period = wire.period?.let { YearPeriod.parse(it.start, it.end) } ?: YearPeriod.of(wire.year)
            val firstColumn = period.index(firstDay) ?: 0
            val vocabulary = pages.vocabulary
            val monthly = MutableList<Int?>(12) { null }
            for (month in vocabulary?.months.orEmpty()) {
                val column = period.index(month.month) ?: continue
                if (column >= firstColumn) monthly[column] = month.newWords
            }
            val words = pages.firstAndLatestWord
            val known = listOfNotNull(words?.first?.lemma, words?.latest?.lemma, pages.comeback?.lemma)
            val topicPage = pages.topics
            val hours = pages.studyHours?.startHours.orEmpty()
            val rhythm = pages.rhythm
            val reviewPage = pages.reviews
            return YearReview(
                year = wire.year,
                edition = YearEdition.of(wire.edition),
                period = period,
                firstDay = firstDay,
                newWords = vocabulary?.newWords ?: 0,
                extraMeanings = vocabulary?.newMeaningsOfKnownWords ?: 0,
                monthlyWords = monthly,
                peakMonth = vocabulary?.peakMonth?.let { monthNumber(it.month) },
                first = words?.first?.let(::word),
                latest = words?.latest?.let(::word),
                wordsBetween = words?.wordsBetween ?: 0,
                lemmas = pages.opening.sampleLemmas?.takeIf { it.isNotEmpty() } ?: known,
                topics = topicPage?.top.orEmpty().map { Topic(it.title.orEmpty(), it.count, HexColor.parse(it.color), it.iosIcon ?: "tag") },
                topicCount = topicPage?.topicCount ?: 0,
                otherTopics = topicPage?.others?.topics ?: 0,
                otherTopicWords = topicPage?.others?.words ?: 0,
                ownWords = topicPage?.wordsWithoutTopic ?: 0,
                finishedTopics = topicPage?.finished.orEmpty().mapNotNull { it.title },
                comeback = pages.comeback?.let { comeback ->
                    day(comeback.rememberedOn)?.let { Comeback(comeback.lemma, comeback.meaningText, comeback.forgottenOn.mapNotNull(::day), it) }
                },
                reviewedWords = reviewPage?.reviewedWords ?: 0,
                reviews = reviewPage?.reviewedMeanings ?: 0,
                mastered = reviewPage?.masteredWordsNow ?: 0,
                studyDays = rhythm?.activeDays ?: 0,
                sessions = rhythm?.studySessions ?: 0,
                weeksStudied = rhythm?.studiedWeeks ?: 0,
                goalWeeks = rhythm?.goalWeeks?.let { GoalWeeks(it.reached, it.total) },
                busiestDay = rhythm?.peakDay?.let { peak -> day(peak.date)?.let { BusiestDay(it, peak.sessions) } },
                sessionsByHour = if (hours.size == 24) hours else emptyList(),
                speaking = pages.speaking?.let { speaking ->
                    Speaking(speaking.practicedWords, speaking.fluentWords, speaking.bestEver?.let { Speaking.Best(it.lemma, it.score.roundToInt()) })
                },
                effort = pages.effort?.let { effort ->
                    Effort(
                        lp = effort.earnedLp,
                        bestWeekStart = effort.bestWeek?.let { day(it.weekStart) },
                        bestWeekLp = effort.bestWeek?.lp,
                        tierLevel = effort.highestTierUnlocked?.level,
                        tierKey = effort.highestTierUnlocked?.key,
                        rank = effort.bestRank?.let { rank -> day(rank.weekStart)?.let { Rank(rank.rank, rank.listedCount, it) } },
                    )
                },
                puzzle = pages.puzzle?.let { puzzle ->
                    Puzzle(puzzle.completedPictures, puzzle.pictures.orEmpty().mapNotNull { it.imageUrl?.let(PuzzleArt::Remote) }, puzzle.piecesPlaced)
                },
            )
        }

        private fun day(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

        private fun word(word: YearReviewWire.Word): Word? = day(word.learnedOn)?.let { Word(word.lemma, word.meaningText, it) }

        /** "2027-03" → 3. */
        private fun monthNumber(month: String): Int? = month.split("-").lastOrNull()?.toIntOrNull()?.takeIf { it in 1..12 }
    }
}

/**
 * iOS `YearPile`: when each card of the review pile lands and the count it lands with (ios_app docs/ui-mockup.html
 * 11.6). One plan drives the cards and the hero number. A small year deals one card per word; a big one deals three
 * slowly, riffles the rest and lays the last one straight on top as the count stops. The pile is capped.
 */
object YearPile {
    data class Card(
        /** Seconds after the page opens. */
        val at: Double,
        val count: Int,
        val isSlow: Boolean,
    )

    const val MAX_CARDS = 18
    const val START = 1.1
    const val SLOW_GAP = 0.45
    const val RIFFLE = 1.1
    /** Slow cards of a small year together take at most this long. */
    const val SLOW_SPAN = 2.4

    fun plan(words: Int): List<Card> {
        if (words <= 0) return emptyList()
        val cards = min(words, MAX_CARDS)
        val slow = if (words <= MAX_CARDS) cards else 3
        val gap = min(SLOW_GAP, SLOW_SPAN / slow)
        val fastStart = START + slow * gap
        val fast = cards - slow - 1
        return (0 until cards).map { k ->
            when {
                k < slow -> Card(START + k * gap, k + 1, isSlow = true)
                k == cards - 1 -> Card(fastStart + RIFFLE + 0.2, words, isSlow = true)
                else -> {
                    val share = (k - slow + 1).toDouble() / (fast + 1)
                    val count = slow + Math.round(share * (words - 1 - slow)).toInt()
                    Card(fastStart + (k - slow) * RIFFLE / fast, count, isSlow = false)
                }
            }
        }
    }

    /** The count at [elapsed] seconds: it rises between two landings and reaches each card's count as it lands. */
    fun count(elapsed: Double, plan: List<Card>): Int {
        val last = plan.lastOrNull() ?: return 0
        if (elapsed >= last.at) return last.count
        val next = plan.indexOfFirst { it.at > elapsed }.takeIf { it >= 0 } ?: return last.count
        val fromAt = if (next == 0) START - 0.3 else plan[next - 1].at
        val fromCount = if (next == 0) 0 else plan[next - 1].count
        val to = plan[next]
        if (elapsed <= fromAt) return fromCount
        return fromCount + ((to.count - fromCount) * (elapsed - fromAt) / (to.at - fromAt)).toInt()
    }
}
