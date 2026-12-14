package com.syll.network

import com.syll.domain.journey.JourneyBar
import com.syll.domain.journey.JourneyPeriod
import com.syll.domain.journey.JourneyScale
import com.syll.domain.journey.JourneyWord
import com.syll.domain.journey.JourneyWordGroup
import com.syll.domain.journey.LearningJourney
import java.util.Locale
import com.syll.domain.report.ContentReportReason
import com.syll.domain.report.ContentReportRequest
import com.syll.domain.report.ContentReportTarget
import com.syll.domain.report.ReportAttemptExcerpt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The decoding part of iOS `LearningJourneyTests`, plus the report body. */
class LearningJourneyDecodingTest {
    @Test
    fun decodesTheWeekAndTellsTodayFromTheDaysAhead() {
        val week = ApiJson.decodeFromString(LearningJourney.serializer(), JSON).week
        assertEquals("2026-11-25", week.today?.date)
        assertEquals(listOf("2026-11-23", "2026-11-25"), week.studiedDays.map { it.date })
        assertFalse("three sessions over two days is 2/3 study days", week.goalReached)
        assertEquals(listOf("resilient", "thrive"), week.recentWords?.map { it.lemma })
        assertEquals(5, week.otherNewWords)
        assertTrue(week.days[3].isFuture)
    }

    @Test
    fun studiedTodayIsTheLearnersLocalDayNotTheLastLoadedOne() {
        val journey = ApiJson.decodeFromString(LearningJourney.serializer(), JSON)
        // 2026-11-25 07:00 in Ho Chi Minh (UTC+7): Wednesday, studied.
        assertTrue(journey.hasStudied(java.time.Instant.parse("2026-11-25T00:00:00Z")))
        // 2026-11-24 23:00 UTC is already Wednesday there.
        assertTrue(journey.hasStudied(java.time.Instant.parse("2026-11-24T23:00:00Z")))
        // Tuesday was a day off.
        assertFalse(journey.hasStudied(java.time.Instant.parse("2026-11-24T05:00:00Z")))
        // Past midnight the summary still ends on Wednesday: Thursday isn't studied yet.
        assertFalse(journey.hasStudied(java.time.Instant.parse("2026-11-25T18:00:00Z")))
        // Outside the week loaded: unknown, so not studied.
        assertFalse(journey.hasStudied(java.time.Instant.parse("2026-12-02T05:00:00Z")))
    }

    @Test
    fun aGoallessWeekIsNeverReachedAndANewLearnerHasNoHistory() {
        val json = JSON.replace("\"weeklySessionGoal\":3", "\"weeklySessionGoal\":null")
            .replace("\"historyAvailableFrom\":\"2026-08-01\"", "\"historyAvailableFrom\":null")
        val journey = ApiJson.decodeFromString(LearningJourney.serializer(), json)
        assertNull(journey.week.weeklySessionGoal)
        assertFalse(journey.week.goalReached)
        assertFalse(journey.hasHistory)
    }

    @Test
    fun theGoalCountsStudyDaysNotSessions() {
        val json = JSON.replace("\"weeklySessionGoal\":3", "\"weeklySessionGoal\":2")
        assertTrue(ApiJson.decodeFromString(LearningJourney.serializer(), json).week.goalReached)
    }

    @Test
    fun decodesATopicsWordsPage() {
        val page = ApiJson.decodeFromString(
            com.syll.domain.journey.JourneyWordsPage.serializer(),
            """{"total":3,"items":[
              {"wordId":"a","lemma":"in","meaningTexts":["trong, ở trong","bằng"],"learnedOn":"2026-11-26"},
              {"wordId":"c","lemma":"clarify","learnedOn":"2026-11-24"}]}""",
        )
        assertEquals(3, page.total)
        assertEquals("meanings join with a dot and keep their commas", "trong, ở trong · bằng", page.items[0].glossary)
        assertEquals("", page.items[1].glossary)
    }

    @Test
    fun anOlderBackendHasNoTopicsSoTheCardIsHidden() {
        val period = ApiJson.decodeFromString(LearningJourney.serializer(), JSON).period
        assertNull(period.newWordsByTopic)
        assertNull("no total either: never a zero", period.topicNewWordsTotal)
    }

    @Test
    fun decodesNewWordsByTopic() {
        val json = JSON.replace(
            "\"reviewedMeanings\":12,",
            """"reviewedMeanings":12,"newWordsByTopic":[
              {"topicId":"t1","title":"Travel","iosIcon":"airplane","color":"#3E68DB","count":5,"recentLemmas":["itinerary","layover","customs"],"finishedInPeriod":true},
              {"topicId":null,"title":null,"iosIcon":null,"color":null,"count":2,"recentLemmas":["mine","ours"],"finishedInPeriod":false},
              {"topicId":"t3","title":"Food","count":1}],""",
        )
        val period = ApiJson.decodeFromString(LearningJourney.serializer(), json).period
        val topics = period.newWordsByTopic!!
        assertEquals(listOf("t1", null, "t3"), topics.map { it.topicId })
        assertTrue(topics[0].finishedInPeriod)
        assertEquals(0x3E68DB, topics[0].markHex)
        assertTrue(topics[1].isOwnWords)
        assertEquals("none", topics[1].wordsQueryKey)
        assertEquals("t1", topics[0].wordsQueryKey)
        assertNull(topics[2].color)
        assertEquals("missing fields fall back", emptyList<String>(), topics[2].recentLemmas)
        assertFalse(topics[2].finishedInPeriod)
        assertEquals("the period's own count wins", 7, period.topicNewWordsTotal)
        assertEquals(8, period.copy(newWords = null).topicNewWordsTotal)
    }

    @Test
    fun ownWordsAndBadColoursHaveNoMark() {
        fun topic(id: String?, color: String?) = LearningJourney.TopicNewWords(topicId = id, color = color, count = 1)
        assertNull("own words are neutral even with a colour", topic(null, "#3E68DB").markHex)
        assertNull(topic("t", "3E68DB").markHex)
        assertNull(topic("t", "#3E68DBFF").markHex)
        assertNull(topic("t", "#GGGGGG").markHex)
        assertNull("a sign isn't a hex digit", topic("t", "#+2387D").markHex)
        assertEquals(0x1FA857, topic("t", "#1fa857").markHex)
    }

    @Test
    fun topicIconsAreDarkenedAQuarter() {
        assertEquals(0xBF8A00, LearningJourney.TopicNewWords.darkened(0xFFB800))
        assertEquals(0x000000, LearningJourney.TopicNewWords.darkened(0x000000))
        assertNull("own words draw Ink 600", LearningJourney.TopicNewWords(topicId = null, color = "#FFB800", count = 1).iconHex)
    }

    @Test
    fun decodesTheActivityHighlights() {
        val json = JSON.replace(
            "\"reviewedMeanings\":12,",
            """"reviewedMeanings":12,"reviewedWords":9,"studySessions":2,"peakDay":{"date":"2026-11-23","sessions":2},"typicalDaySessions":1,"goalWeeks":{"reached":0,"total":0},""",
        )
        val period = ApiJson.decodeFromString(LearningJourney.serializer(), json).period
        assertEquals(9, period.reviewedWords)
        assertEquals(2, period.studySessions)
        assertEquals(LearningJourney.PeakDay("2026-11-23", 2), period.peakDay)
        assertEquals(1, period.typicalDaySessions)
        assertEquals(LearningJourney.GoalWeeks(0, 0), period.goalWeeks)
        val older = ApiJson.decodeFromString(LearningJourney.serializer(), JSON).period
        assertNull("an older backend sends none: the row is left out", older.reviewedWords)
        assertNull(older.peakDay)
        assertNull(older.goalWeeks)
    }

    @Test
    fun theWeekHasOneBarPerDayAndNoneAhead() {
        val bars = JourneyBar.make(ApiJson.decodeFromString(LearningJourney.serializer(), JSON).period, JourneyPeriod.WEEK, Locale.US)
        assertEquals(7, bars.size)
        assertEquals("241 at the start, 246 on Monday, 248 on Wednesday", listOf(5, 0, 2, null, null, null, null), bars.map { it.words })
        assertEquals(listOf(false, false, true, false, false, false, false), bars.map { it.isCurrent })
        assertEquals("Mon", bars[0].label)
    }

    @Test
    fun theScaleUsesRoundWholeSteps() {
        assertEquals(listOf(0), JourneyScale.ticks(0))
        assertEquals(listOf(0, 1), JourneyScale.ticks(1))
        assertEquals(listOf(0, 1, 2, 3), JourneyScale.ticks(3))
        assertEquals(listOf(0, 2, 4, 6), JourneyScale.ticks(5))
        assertEquals(listOf(0, 10, 20, 30, 40), JourneyScale.ticks(40))
        assertEquals(listOf(0, 100, 200, 300, 400), JourneyScale.ticks(310))
        assertEquals(listOf(0, 5_000, 10_000, 15_000), JourneyScale.ticks(12_345))
    }

    @Test
    fun theMonthHasOneBarPerWeek() {
        // November 2026 starts on a Sunday: weeks 1, 2–8, 9–15, 16–22, 23–29, 30; today is the 25th.
        val period = ApiJson.decodeFromString(
            LearningJourney.Period.serializer(),
            """{"kind":"month","startDate":"2026-11-01","endDateExclusive":"2026-12-01","bucketGranularity":"day",
             "wordsAtStart":100,"wordsAtEnd":130,"newWords":30,"activeDays":3,"completedSessions":3,"reviewedMeanings":0,
             "points":[{"date":"2026-11-01","cumulativeWords":104},{"date":"2026-11-10","cumulativeWords":120},{"date":"2026-11-25","cumulativeWords":130}]}""",
        )
        val bars = JourneyBar.make(period, JourneyPeriod.MONTH, Locale.US)
        assertEquals(listOf("2026-11-01", "2026-11-02", "2026-11-09", "2026-11-16", "2026-11-23", "2026-11-30"), bars.map { it.start.toString() })
        assertEquals(listOf(4, 0, 16, 0, 10, null), bars.map { it.words })
        assertEquals(listOf("1/11", "2–8/11", "9–15/11", "16–22/11", "23–29/11", "30/11"), bars.map { it.title })
        assertEquals(4, bars.indexOfFirst { it.isCurrent })
        assertEquals(period.newWords, bars.sumOf { it.words ?: 0 })
    }

    @Test
    fun allLabelsOnlyEachYearsFirstBarWhenThereAreMany() {
        val ends = mapOf(3 to 31, 6 to 30, 9 to 30, 12 to 31)
        val points = (0 until 12).joinToString(",") { quarter ->
            val year = 2024 + quarter / 4
            val month = (quarter % 4) * 3 + 3
            """{"date":"$year-${"%02d".format(month)}-${ends[month]}","cumulativeWords":${(quarter + 1) * 10}}"""
        }
        val period = ApiJson.decodeFromString(
            LearningJourney.Period.serializer(),
            """{"kind":"all","startDate":"2024-01-01","endDateExclusive":"2027-01-01","bucketGranularity":"quarter","wordsAtStart":0,"wordsAtEnd":120,"newWords":120,"points":[$points]}""",
        )
        val bars = JourneyBar.make(period, JourneyPeriod.ALL, Locale.US)
        assertEquals(12, bars.size)
        assertEquals(List(12) { 10 }, bars.map { it.words })
        assertEquals(listOf("2024", "", "", "", "2025", "", "", "", "2026", "", "", ""), bars.map { it.label })
        assertEquals("Jan – Mar 2024", bars[0].title)
        assertTrue(bars.last().isCurrent)
        val few = JourneyBar.make(period.copy(points = period.points.take(6)), JourneyPeriod.ALL, Locale.US)
        assertEquals("month names would collide", listOf("Jan 24", "", "Jul 24", "", "Jan 25", ""), few.map { it.label })
    }

    @Test
    fun allDropsAYearLabelThatWouldTouchTheNextOne() {
        // December 2025 to December 2026, one bar per month: "2025" would sit right beside "2026".
        val ends = listOf(
            "2025-12-31", "2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31", "2026-06-30",
            "2026-07-31", "2026-08-31", "2026-09-30", "2026-10-31", "2026-11-30", "2026-12-13",
        )
        val points = ends.withIndex().joinToString(",") { (index, date) -> """{"date":"$date","cumulativeWords":${(index + 1) * 10}}""" }
        val period = ApiJson.decodeFromString(
            LearningJourney.Period.serializer(),
            """{"kind":"all","startDate":"2025-12-14","endDateExclusive":"2026-12-14","bucketGranularity":"month","wordsAtStart":0,"wordsAtEnd":130,"newWords":130,"points":[$points]}""",
        )
        assertEquals(listOf("", "2026") + List(11) { "" }, JourneyBar.make(period, JourneyPeriod.ALL, Locale.US).map { it.label })
    }

    @Test
    fun wordsGroupByWeekInAMonthAndByMonthInAll() {
        fun word(id: String, day: String) = JourneyWord(id, id, emptyList(), day)
        val words = listOf(word("a", "2026-11-26"), word("b", "2026-11-23"), word("c", "2026-11-22"), word("d", "2026-10-31"))
        val month = JourneyWordGroup.make(words, JourneyPeriod.MONTH, Locale.US)
        assertEquals(listOf("2026-11-23", "2026-11-16", "2026-10-26"), month.map { it.start.toString() })
        assertEquals(listOf(listOf("a", "b"), listOf("c"), listOf("d")), month.map { group -> group.words.map { it.wordId } })
        assertEquals(listOf("2026-11-01", "2026-10-01"), JourneyWordGroup.make(words, JourneyPeriod.ALL, Locale.US).map { it.start.toString() })
        assertEquals(4, JourneyWordGroup.make(words, JourneyPeriod.WEEK, Locale.US).size)
    }

    @Test
    fun catalogTopicsDecodeTheirColour() {
        val collection = ApiJson.decodeFromString(
            CatalogCollection.serializer(),
            """{"id":"c","slug":"everyday","title":"Everyday","topics":[
              {"id":"t1","slug":"travel","title":"Travel","iosIcon":"airplane","color":"#3E68DB"},
              {"id":"t2","slug":"food","title":"Food"}]}""",
        )
        assertEquals("#3E68DB", collection.topics[0].color)
        assertNull(collection.topics[1].color)
        assertEquals("#3E68DB", collection.toEntry().topics[0].color)
    }

    @Test
    fun theReportBodyCarriesTheAnswerOnlyForAnAppeal() {
        val context = ContentReportTarget.Context.PracticeTask("s1", "t1", ReportAttemptExcerpt(submittedText = "resilient"))
        val appeal = ContentReportRequest("k", ContentReportReason.ANSWER_SHOULD_BE_ACCEPTED, context, "note").toJson()
        assertEquals("practice_task", appeal["source"]?.jsonPrimitive?.content)
        val body = appeal["context"]!!.jsonObject
        assertEquals("t1", body["taskId"]?.jsonPrimitive?.content)
        assertEquals("resilient", (body["attemptExcerpt"] as JsonObject)["submittedText"]?.jsonPrimitive?.content)

        val question = ContentReportRequest("k", ContentReportReason.INCORRECT_QUESTION, context, null).toJson()
        assertNull(question["context"]!!.jsonObject["attemptExcerpt"])
        assertNull(question["note"])
    }

    private companion object {
        // Wednesday 2026-11-25 in the learner's zone: Monday and Wednesday studied, Thursday on ahead.
        const val JSON = """
        {"asOf":"2026-11-25T04:00:00.000Z","timezone":"Asia/Ho_Chi_Minh","historyAvailableFrom":"2026-08-01","historyComplete":true,
         "week":{"startDate":"2026-11-23","endDateExclusive":"2026-11-30","newWords":7,"completedSessions":3,"activeDays":2,"weeklySessionGoal":3,"recentWords":[{"wordId":"w1","lemma":"resilient"},{"wordId":"w2","lemma":"thrive"}],
           "days":[{"date":"2026-11-23","completed":true,"completedSessions":2,"newWords":5},
                   {"date":"2026-11-24","completed":false,"completedSessions":0,"newWords":0},
                   {"date":"2026-11-25","completed":true,"completedSessions":1,"newWords":2},
                   {"date":"2026-11-26","completed":null,"completedSessions":null,"newWords":null},
                   {"date":"2026-11-27","completed":null,"completedSessions":null,"newWords":null},
                   {"date":"2026-11-28","completed":null,"completedSessions":null,"newWords":null},
                   {"date":"2026-11-29","completed":null,"completedSessions":null,"newWords":null}]},
         "period":{"kind":"week","startDate":"2026-11-23","endDateExclusive":"2026-11-30","bucketGranularity":"day",
           "wordsAtStart":241,"wordsAtEnd":248,"newWords":7,"activeDays":2,"completedSessions":3,"reviewedMeanings":12,
           "points":[{"date":"2026-11-23","cumulativeWords":246},{"date":"2026-11-25","cumulativeWords":248}]}}
        """
    }
}
