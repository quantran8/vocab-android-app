package com.syll.features.yearreview

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.syll.R
import com.syll.designsystem.tokens.SyllColors
import com.syll.domain.dailychallenge.PuzzleArt
import com.syll.domain.dailychallenge.PuzzleSet
import com.syll.domain.ranking.TierKey
import com.syll.domain.yearreview.YearEdition
import com.syll.domain.yearreview.YearPeriod
import com.syll.domain.yearreview.YearReview
import java.time.LocalDate

// iOS `YearEdition`'s look (ios_app docs/year-in-review.md §6). Its accent is only used where colour carries no data
// meaning: the cover, the Home card and the stamp set.

enum class YearCover { DRIFTING_WORDS, WORD_RINGS }
enum class YearWeave { ROWS, RINGS }
enum class YearMonthChart { COLUMNS, DOTS }
enum class YearPaper { RULED, DOTTED }

val YearEdition.accent: Color get() = if (this == YearEdition.Y2027) SyllColors.blue500 else SyllColors.green600

/** The big stamp's panel and the weave printed on it. */
val YearEdition.stampPanel: Color get() = if (this == YearEdition.Y2027) SyllColors.blue600 else SyllColors.green700
val YearEdition.stampWeave: Color get() = if (this == YearEdition.Y2027) SyllColors.blue300 else SyllColors.green200
val YearEdition.postmarkInk: Color get() = if (this == YearEdition.Y2027) SyllColors.ink800 else SyllColors.green900
val YearEdition.cover: YearCover get() = if (this == YearEdition.Y2027) YearCover.DRIFTING_WORDS else YearCover.WORD_RINGS
val YearEdition.weave: YearWeave get() = if (this == YearEdition.Y2027) YearWeave.ROWS else YearWeave.RINGS
val YearEdition.monthChart: YearMonthChart get() = if (this == YearEdition.Y2027) YearMonthChart.COLUMNS else YearMonthChart.DOTS
val YearEdition.paper: YearPaper get() = if (this == YearEdition.Y2027) YearPaper.RULED else YearPaper.DOTTED
val YearEdition.paperColor: Color get() = if (this == YearEdition.Y2027) SyllColors.galleryWall else SyllColors.ink50

/** Home card art, rendered by ios_app `tools/year_review_backgrounds.py` at the card's 342 × 320 design size. */
@get:DrawableRes
val YearEdition.homeBackground: Int
    get() = if (this == YearEdition.Y2027) R.drawable.year_review_home_2027 else R.drawable.year_review_home_2028

/** The eyebrow and the year over the Home art: white on the brief's dark top band (ios_app docs/year-in-review.md §6). */
val YearEdition.homeInk: Color get() = Color.White

/** Width ÷ height of the big stamp. */
val YearEdition.bigStampAspect: Float get() = if (this == YearEdition.Y2027) 196f / 230f else 1f

/** The big stamp leans one way, the postmark the other. */
val YearEdition.stampTilt: Float get() = if (this == YearEdition.Y2027) -2f else 2f

/** A topic's colour as the pages draw it; Ink 400 when the server has none. */
val YearReview.Topic.tint: Color get() = color?.let { Color(0xFF000000 or it.toLong()) } ?: SyllColors.ink400

/**
 * iOS `YearReview.Sample`: fixtures for Settings → Year in Review: a full year, a learner who started in late November,
 * a very large year, and the 2028 sample issue. The live year comes from `GET /me/year-review` ([YearReviewStore]).
 */
enum class YearReviewSample(val title: Int) {
    FULL(R.string.s_2027_full_year),
    LITTLE(R.string.s_2027_little_data),
    HUGE(R.string.s_2027_lots_of_data),
    EDITION_2028(R.string.s_2028_sample_issue);

    val review: YearReview
        get() = when (this) {
            FULL -> YearReviewSamples.full2027
            LITTLE -> YearReviewSamples.little2027
            HUGE -> YearReviewSamples.huge2027
            EDITION_2028 -> YearReviewSamples.sample2028
        }
}

private object YearReviewSamples {
    private fun day(day: Int, month: Int, year: Int = 2027) = LocalDate.of(year, month, day)
    private fun hex(color: Color) = color.toArgb() and 0xFFFFFF

    private val lemmaPool = listOf(
        "itinerary", "layover", "customs", "souvenir", "deadline", "salary", "recipe", "harvest",
        "resilient", "ambiguous", "commute", "invoice", "fragile", "thrive", "meticulous", "genuine",
        "remedy", "sincere", "venture", "abundant", "compromise", "curious", "diligent", "embrace",
        "frugal", "gratitude", "hesitate", "journey", "landmark", "negotiate", "outcome", "patience",
        "quarrel", "rehearse", "scenery", "tolerate", "urgent", "vivid", "wander", "yearn",
    )

    private val topics2027 = listOf(
        YearReview.Topic("Du lịch", 214, hex(SyllColors.markEveryday), "airplane"),
        YearReview.Topic("Công việc", 188, hex(SyllColors.markBusiness), "briefcase"),
        YearReview.Topic("Ẩm thực", 141, hex(SyllColors.markTOEIC), "fork.knife"),
        YearReview.Topic("Sức khoẻ", 120, hex(SyllColors.markIELTS), "heart"),
        YearReview.Topic("Mua sắm", 96, hex(SyllColors.sun500), "cart"),
        YearReview.Topic("Cảm xúc", 88, hex(SyllColors.green400), "face.smiling"),
    )

    private val hours = listOf(1, 0, 0, 0, 0, 1, 4, 8, 6, 3, 2, 3, 5, 4, 2, 2, 3, 6, 9, 12, 16, 20, 24, 10)

    /** Crops of the bundled demo painting, as the Practice Lab's puzzle sets use it. */
    private val demoPictures = listOf(
        PuzzleSet.Crop(0.0, 0.0, 1.0), PuzzleSet.Crop(0.03, 0.58, 0.36), PuzzleSet.Crop(0.6, 0.48, 0.26),
        PuzzleSet.Crop(0.34, 0.68, 0.32), PuzzleSet.Crop(0.54, 0.04, 0.45),
    ).map { PuzzleArt.Demo(it) }

    private fun pictures(count: Int): List<PuzzleArt> = List(count) { demoPictures[it % demoPictures.size] }

    val full2027 = YearReview(
        year = 2027, edition = YearEdition.Y2027, period = YearPeriod.of(2027), firstDay = day(14, 3), newWords = 1248, extraMeanings = 154,
        monthlyWords = listOf(null, null, null, 62, 148, 131, 176, 170, 188, 121, 140, 112), peakMonth = 8,
        first = YearReview.Word("itinerary", "lịch trình", day(14, 3)),
        latest = YearReview.Word("resilient", "kiên cường", day(28, 11)), wordsBetween = 1246,
        lemmas = lemmaPool, topics = topics2027, topicCount = 18, otherTopics = 12, otherTopicWords = 389, ownWords = 12,
        finishedTopics = listOf("Du lịch", "Mua sắm"),
        comeback = YearReview.Comeback("meticulous", "tỉ mỉ", listOf(day(3, 4), day(18, 6), day(2, 7), day(9, 9)), day(2, 11)),
        reviewedWords = 1031, reviews = 6870, mastered = 486, studyDays = 164, sessions = 231, weeksStudied = 38,
        goalWeeks = YearReview.GoalWeeks(31, 42), busiestDay = YearReview.BusiestDay(day(14, 8), 5), sessionsByHour = hours,
        speaking = YearReview.Speaking(86, 23, YearReview.Speaking.Best("comfortable", 97)),
        effort = YearReview.Effort(18240, day(9, 6), 1020, 4, TierKey.STEADY_EFFORT, YearReview.Rank(12, 340, day(9, 6))),
        puzzle = YearReview.Puzzle(12, pictures(12), 104),
    )

    val little2027 = YearReview(
        year = 2027, edition = YearEdition.Y2027, period = YearPeriod.of(2027), firstDay = day(20, 11), newWords = 9, extraMeanings = 0,
        monthlyWords = List(11) { null } + listOf(9), peakMonth = 11,
        first = YearReview.Word("itinerary", "lịch trình", day(20, 11)),
        latest = YearReview.Word("souvenir", "quà lưu niệm", day(27, 11)), wordsBetween = 7,
        lemmas = lemmaPool.take(9), topics = listOf(YearReview.Topic("Du lịch", 9, hex(SyllColors.markEveryday), "airplane")),
        topicCount = 1, otherTopics = 0, otherTopicWords = 0, ownWords = 0, finishedTopics = emptyList(),
        comeback = null, reviewedWords = 0, reviews = 0, mastered = 0, studyDays = 2, sessions = 2, weeksStudied = 1,
        goalWeeks = null, busiestDay = null, sessionsByHour = emptyList(),
        speaking = null, effort = YearReview.Effort(120, day(15, 11), 120, null, null, null),
        puzzle = null,
    )

    val huge2027 = YearReview(
        year = 2027, edition = YearEdition.Y2027, period = YearPeriod.of(2027), firstDay = day(1, 12, 2026), newWords = 12480, extraMeanings = 1920,
        monthlyWords = listOf(935, 820, 760, 1104, 990, 1210, 1015, 1180, 1302, 1048, 1120, 996), peakMonth = 8,
        first = YearReview.Word("commute", "đi làm hằng ngày", day(1, 12, 2026)),
        latest = YearReview.Word("serendipity", "sự tình cờ may mắn", day(30, 11)), wordsBetween = 12478,
        lemmas = lemmaPool,
        topics = listOf(
            YearReview.Topic("Du lịch và khám phá thế giới", 1820, hex(SyllColors.markEveryday), "airplane"),
            YearReview.Topic("Công việc", 1610, hex(SyllColors.markBusiness), "briefcase"),
            YearReview.Topic("Ẩm thực", 1380, hex(SyllColors.markTOEIC), "fork.knife"),
            YearReview.Topic("Sức khoẻ", 1205, hex(SyllColors.markIELTS), "heart"),
            YearReview.Topic("Mua sắm", 990, hex(SyllColors.sun500), "cart"),
            YearReview.Topic("Cảm xúc", 940, hex(SyllColors.green400), "face.smiling"),
        ),
        topicCount = 60, otherTopics = 54, otherTopicWords = 4415, ownWords = 120,
        finishedTopics = listOf("Du lịch", "Mua sắm", "Ẩm thực", "Nhà cửa", "Thời tiết", "Gia đình", "Thể thao", "Âm nhạc", "Phim ảnh"),
        comeback = YearReview.Comeback("conscientious", "tận tâm", listOf(day(2, 2), day(20, 3), day(5, 5), day(1, 7), day(30, 8)), day(12, 11)),
        reviewedWords = 11804, reviews = 98450, mastered = 9120, studyDays = 365, sessions = 1204, weeksStudied = 52,
        goalWeeks = YearReview.GoalWeeks(52, 52), busiestDay = YearReview.BusiestDay(day(7, 3), 11), sessionsByHour = hours.map { it * 9 },
        speaking = YearReview.Speaking(4210, 1880, YearReview.Speaking.Best("extraordinarily", 100)),
        effort = YearReview.Effort(248_900, day(4, 10), 8400, 7, TierKey.LASTING_MARK, YearReview.Rank(1, 12840, day(4, 10))),
        puzzle = YearReview.Puzzle(18, pictures(18), 160),
    )

    val sample2028 = YearReview(
        year = 2028, edition = YearEdition.Y2028, period = YearPeriod.of(2028), firstDay = day(2, 12), newWords = 1906, extraMeanings = 210,
        monthlyWords = listOf(132, 140, 122, 181, 166, 150, 173, 205, 190, 160, 148, 139), peakMonth = 7,
        first = YearReview.Word("commute", "đi làm hằng ngày", day(2, 12)),
        latest = YearReview.Word("negotiate", "đàm phán", day(28, 11, 2028)), wordsBetween = 1904,
        lemmas = lemmaPool.reversed(),
        topics = listOf(YearReview.Topic("Công việc", 402, hex(SyllColors.markBusiness), "briefcase")) + topics2027.take(5),
        topicCount = 24, otherTopics = 18, otherTopicWords = 845, ownWords = 0, finishedTopics = listOf("Công việc"),
        comeback = YearReview.Comeback("conscientious", "tận tâm", listOf(day(4, 2, 2028), day(9, 4, 2028), day(1, 6, 2028)), day(20, 11, 2028)),
        reviewedWords = 1650, reviews = 9420, mastered = 902, studyDays = 201, sessions = 288, weeksStudied = 47,
        goalWeeks = YearReview.GoalWeeks(40, 49), busiestDay = YearReview.BusiestDay(day(22, 7, 2028), 6), sessionsByHour = hours.reversed(),
        speaking = YearReview.Speaking(142, 61, YearReview.Speaking.Best("opportunity", 98)),
        effort = YearReview.Effort(26100, day(17, 7, 2028), 1340, 5, TierKey.COMMITTED, YearReview.Rank(8, 910, day(17, 7, 2028))),
        puzzle = YearReview.Puzzle(9, pictures(9), 74),
    )
}
