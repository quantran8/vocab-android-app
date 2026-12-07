package com.syll.network

import com.syll.domain.ranking.TierKey
import com.syll.domain.yearreview.YearPeriod
import com.syll.domain.yearreview.YearPile
import com.syll.domain.yearreview.YearReview
import com.syll.domain.yearreview.YearReviewPage
import com.syll.domain.yearreview.YearReviewResponse
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** iOS `YearReviewTests`: `GET /me/year-review` (backend FRONTEND_FLOW §20) decoded and mapped to the pages. */
class YearReviewTest {
    private fun review(json: String): YearReview {
        val response = ApiJson.decodeFromString(YearReviewResponse.serializer(), json)
        return YearReview.from(response.review!!)!!
    }

    @Test
    fun aFullYearHasEveryPage() {
        val review = review(FULL)
        assertEquals(YearReviewPage.entries.toList(), review.pages)
        assertEquals(YearPeriod.of(2027), review.period)
        assertEquals(810, review.wordsBetween)
        assertEquals(12, review.ownWords)
        assertEquals(99, review.speaking?.best?.score)
        assertEquals(TierKey.STEADY_EFFORT, review.effort?.tierKey)
        assertEquals(7, review.puzzle?.completed)
        assertEquals(YearReview.DayPart.EVENING, review.mainDayPart?.part)
        assertEquals(19, review.busiestHour)
        assertEquals(0x2F9BF4, review.topics.first().color)
    }

    @Test
    fun monthsBeforeTheFirstStudyDayStayEmpty() {
        val review = review(FULL)
        assertNull("December 2026 is before 14 March", review.monthlyWords[0])
        assertNull(review.monthlyWords[2])
        assertEquals("the columns run December to November", 64, review.monthlyWords[3])
        assertEquals("a month with study and no new word is 0, not empty", 0, review.monthlyWords[5])
        assertEquals(4, review.busiestMonth)
    }

    @Test
    fun thePeriodRunsFromDecemberBeforeToNovember() {
        val period = YearPeriod.of(2027)
        assertEquals(LocalDate.of(2026, 12, 1), period.start)
        assertEquals(LocalDate.of(2027, 11, 30), period.end)
        assertEquals(YearMonth.of(2026, 12), period.month(0))
        assertEquals(YearMonth.of(2027, 1), period.month(1))
        assertEquals(YearMonth.of(2027, 11), period.month(11))
        assertEquals(0, period.index("2026-12"))
        assertEquals(11, period.index("2027-11"))
        assertNull("December 2027 belongs to the 2028 set", period.index("2027-12"))
        assertNull(period.index("2026-11"))
        assertEquals(period, YearPeriod.parse("2026-12-01", "2027-11-30"))
        assertNull(YearPeriod.parse("2027-11-30", "2026-12-01"))
    }

    @Test
    fun aShortYearIsTheShortestFlow() {
        val review = review(SHORT)
        assertEquals(
            listOf(YearReviewPage.COVER, YearReviewPage.WORDS, YearReviewPage.FIRST_AND_LATEST, YearReviewPage.RHYTHM, YearReviewPage.SHARE),
            review.pages,
        )
        assertNull(review.latest)
        assertNull("one month of words names no busiest month", review.busiestMonth)
        assertEquals("without a period from the server the app derives it", YearPeriod.of(2027), review.period)
        assertEquals("a month outside the period is dropped", listOf(1), review.monthlyWords.filterNotNull())
        assertEquals(1, review.monthlyWords[11])
        assertEquals("without sample lemmas the weave uses the words the year names", listOf("apple"), review.lemmas)
    }

    @Test
    fun outOfSeasonThereIsNoCard() {
        val json = """{"today":"2027-06-01","season":null,"years":[{"year":2026,"edition":"2027","activeDays":3,"newWords":4}],"review":null}"""
        val response = ApiJson.decodeFromString(YearReviewResponse.serializer(), json)
        assertNull(response.season)
        assertNull(response.review)
        assertEquals(listOf(2026), response.years.map { it.year })
    }

    @Test
    fun aYearThatDidNotLoadKeepsItsStampFromTheAlbumFigures() {
        val entry = YearReviewResponse.YearEntry(year = 2028, edition = "2028", activeDays = 201, newWords = 1906)
        val stamp = YearReview.stampOf(entry)
        assertEquals(com.syll.domain.yearreview.YearEdition.Y2028, stamp.edition)
        assertEquals(1906, stamp.newWords)
        assertEquals(201, stamp.studyDays)
        assertTrue("no words of the year to weave", stamp.lemmas.isEmpty())
    }

    @Test
    fun aSmallYearDealsOneCardPerReviewedWord() {
        val plan = YearPile.plan(9)
        assertEquals((1..9).toList(), plan.map { it.count })
        assertTrue(plan.all { it.isSlow })
        assertTrue("a small year still deals quickly", plan.last().at - plan.first().at <= YearPile.SLOW_SPAN)
    }

    @Test
    fun aBigYearKeepsThePileShapeAndEndsOnTheTotal() {
        for (words in listOf(1_031, 12_480)) {
            val plan = YearPile.plan(words)
            assertEquals(YearPile.MAX_CARDS, plan.size)
            assertEquals("the first cards are counted one by one", listOf(1, 2, 3), plan.take(3).map { it.count })
            assertEquals(words, plan.last().count)
            assertEquals(plan.map { it.count }.sorted(), plan.map { it.count })
            assertEquals(plan.map { it.at }.sorted(), plan.map { it.at })
        }
        assertTrue(YearPile.plan(0).isEmpty())
    }

    @Test
    fun theCountReachesEachCardAsItLands() {
        val plan = YearPile.plan(1_031)
        assertEquals(0, YearPile.count(0.0, plan))
        for (card in plan) assertEquals(card.count, YearPile.count(card.at, plan))
        assertEquals(1_031, YearPile.count(Double.POSITIVE_INFINITY, plan))
    }

    @Test
    fun theSeasonAsksWithoutAYearAndTheAlbumWithOne() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            repeat(2) { server.enqueue(MockResponse().setResponseCode(200).setBody(SHORT)) }
            val tokens = InMemoryTokenStore(AuthTokens("access", "refresh", System.currentTimeMillis() + 3_600_000))
            val api = LiveVocabApi(ApiClient(baseUrl = server.url("/").toString(), tokens = tokens, pause = {}))
            assertEquals(2027, api.yearReview(null).season?.year)
            api.yearReview(2026)
            assertEquals("/v1/me/year-review", server.takeRequest().path)
            assertEquals("/v1/me/year-review?year=2026", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    private companion object {
        val FULL = """
            {"asOf":"2027-12-05T04:00:00.000Z","timezone":"Asia/Ho_Chi_Minh","today":"2027-12-05","season":{"year":2027},
             "years":[{"year":2027,"edition":"2027","activeDays":120,"newWords":812}],
             "review":{"year":2027,"edition":"2027","period":{"start":"2026-12-01","end":"2027-11-30"},"pages":{
               "opening":{"firstStudyDay":"2027-03-14"},
               "vocabulary":{"newWords":812,"newMeanings":901,"newMeaningsOfKnownWords":89,
                 "months":[{"month":"2026-12","newWords":0},{"month":"2027-01","newWords":0},{"month":"2027-02","newWords":0},
                           {"month":"2027-03","newWords":64},{"month":"2027-04","newWords":120},{"month":"2027-05","newWords":0},
                           {"month":"2027-06","newWords":80},{"month":"2027-07","newWords":90},{"month":"2027-08","newWords":100},
                           {"month":"2027-09","newWords":110},{"month":"2027-10","newWords":88},{"month":"2027-11","newWords":90}],
                 "peakMonth":{"month":"2027-04","newWords":120}},
               "firstAndLatestWord":{"first":{"wordId":"a","lemma":"apple","meaningText":"quả táo","learnedOn":"2027-03-14"},
                                     "latest":{"wordId":"b","lemma":"resilient","meaningText":"kiên cường","learnedOn":"2027-11-28"},"wordsBetween":810},
               "topics":{"topicCount":8,"top":[{"topicId":"t","title":"Du lịch","iosIcon":"airplane","color":"#2F9BF4","count":120}],
                         "others":{"topics":7,"words":680},"wordsWithoutTopic":12,"finished":[{"topicId":"t","title":"Du lịch","finishedOn":"2027-05-02"}]},
               "comeback":{"wordId":"c","lemma":"ambiguous","meaningText":"mơ hồ","forgottenOn":["2027-02-03","2027-04-10"],"rememberedOn":"2027-06-01"},
               "reviews":{"reviewedWords":640,"reviewedMeanings":3100,"masteredWordsNow":210},
               "rhythm":{"activeDays":120,"studySessions":150,"peakDay":{"date":"2027-03-14","sessions":4},
                         "goalWeeks":{"reached":30,"total":38},"studiedWeeks":36,"weeks":[{"weekStart":"2027-03-08","activeDays":3,"goal":3,"reached":true}]},
               "studyHours":{"sessions":150,"startHours":[0,0,0,0,0,0,5,10,10,5,5,5,5,5,5,5,5,10,20,25,20,10,0,0],
                             "dayParts":{"morning":40,"afternoon":30,"evening":85,"night":0},"topDayPart":{"dayPart":"evening","sessions":85,"percent":57},"peakStartHour":19},
               "speaking":{"practicedWords":80,"fluentWords":25,"bestEver":{"wordId":"d","lemma":"through","score":98.5}},
               "effort":{"earnedLp":9200,"bestWeek":{"weekStart":"2027-03-08","lp":640},
                         "highestTierUnlocked":{"level":4,"key":"steady_effort","unlockedOn":"2027-09-01"},
                         "bestRank":{"weekStart":"2027-05-10","rank":3,"listedCount":41}},
               "puzzle":{"piecesPlaced":60,"completedPictures":7,
                         "pictures":[{"setId":"2027","picture":3,"imageUrl":"https://example.com/3.jpg","names":{"vi":"x"},"completedOn":"2027-06-01"}]}}}}
        """.trimIndent()

        val SHORT = """
            {"today":"2027-12-20","season":{"year":2027},"years":[{"year":2027,"edition":"2027","activeDays":2,"newWords":1}],
             "review":{"year":2027,"edition":"2027","pages":{
               "opening":{"firstStudyDay":"2027-11-20"},
               "vocabulary":{"newWords":1,"newMeaningsOfKnownWords":0,"months":[{"month":"2027-11","newWords":1},{"month":"2027-12","newWords":5}],
                             "peakMonth":{"month":"2027-11","newWords":1}},
               "firstAndLatestWord":{"first":{"wordId":"a","lemma":"apple","meaningText":"quả táo","learnedOn":"2027-11-20"},"latest":null,"wordsBetween":0},
               "topics":null,"comeback":null,"reviews":null,
               "rhythm":{"activeDays":2,"studySessions":2,"peakDay":null,"goalWeeks":null,"studiedWeeks":1,"weeks":[]},
               "studyHours":null,"speaking":null,"effort":null,"puzzle":null}}}
        """.trimIndent()
    }
}
