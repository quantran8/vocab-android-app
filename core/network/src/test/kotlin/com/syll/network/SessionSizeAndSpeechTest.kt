package com.syll.network

import com.syll.domain.LearningPreferences
import com.syll.domain.practice.CelebrationCounts
import com.syll.domain.practice.CommitSummary
import com.syll.domain.practice.NewItemKind
import com.syll.domain.practice.NewWordGroup
import com.syll.domain.practice.NewWordSummary
import com.syll.domain.practice.ResultGroups
import com.syll.domain.practice.ResultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Auto session size, expansions (new meanings of known words) and the Premium speech quota (iOS `PremiumTests`). */
class SessionSizeAndSpeechTest {
    @Test
    fun sessionSizeSendsOnlyTheChosenMode() {
        val auto = LearningPreferences.DEFAULT.copy(sessionMinutes = 15)
        assertEquals("""{"sessionMinutes":15,"weeklySessionGoal":5}""", SettingsUpdate.sessionSize(auto).toJson().toString())
        val fixed = LearningPreferences.DEFAULT.copy(sessionMinutes = null, wordsPerDay = 8)
        assertEquals("""{"dailyNewWordGoal":8,"weeklySessionGoal":5}""", SettingsUpdate.sessionSize(fixed).toJson().toString())
    }

    @Test
    fun decodesAutoModeSettingsAndSessionSize() {
        val settings = ApiJson.decodeFromString(
            UserSettings.serializer(),
            """{"explanationLocale":"vi","uiLocale":"vi-VN","timeZone":"UTC","dailyNewWordGoal":null,"sessionMinutes":10,"expandKnownWords":false}""",
        )
        assertNull(settings.dailyNewWordGoal)
        assertEquals(10, settings.sessionMinutes)
        assertEquals(false, settings.expandKnownWords)
        val size = ApiJson.decodeFromString(SessionSize.serializer(), """{"mode":"later","estimatedMinutes":7}""")
        assertEquals(SessionSize.Mode.FIXED, size.mode)
        assertEquals("an older backend sends no content", null, size.content)
        val withContent = ApiJson.decodeFromString(
            SessionSize.serializer(),
            """{"mode":"fixed","sessionMinutes":null,"estimatedMinutes":4,"content":{"reviews":0,"newWords":2,"expansions":2}}""",
        )
        assertEquals(SessionContent(reviews = 0, newWords = 2, expansions = 2), withContent.content)
        assertEquals(7, size.estimatedMinutes)
    }

    @Test
    fun speechAllowanceDecidesPremiumScoring() {
        val resetsAt = Instant.ofEpochSecond(2_000)
        val left = SpeechAllowance(usedSeconds = 10, limitSeconds = 60, remainingSeconds = 50, resetsAt = resetsAt)
        assertFalse(left.isUsedUp(Instant.ofEpochSecond(1_000)))
        assertTrue(left.usedUp().isUsedUp(Instant.ofEpochSecond(1_000)))
        assertFalse("A new window starts at resetsAt, before /me is read again", left.usedUp().isUsedUp(resetsAt))
    }

    @Test
    fun speechAllowanceMinutesRoundRemainingUp() {
        val resetsAt = Instant.ofEpochSecond(2_000)
        val few = SpeechAllowance(usedSeconds = 3_595, limitSeconds = 3_600, remainingSeconds = 5, resetsAt = resetsAt)
        assertEquals(1, few.remainingMinutes)
        assertEquals(60, few.limitMinutes)
        val over = SpeechAllowance(usedSeconds = 3_700, limitSeconds = 3_600, remainingSeconds = -100, resetsAt = resetsAt)
        assertEquals(0, over.remainingMinutes)
        assertEquals(0.0, over.remainingFraction, 0.0)
    }

    @Test
    fun speechAllowanceReadsAQuotaErrorBody() {
        val error = ApiError.Server(
            429, "SPEECH_QUOTA_EXCEEDED", "", retryable = false, requestId = null,
            details = mapOf("usedSeconds" to "3601", "limitSeconds" to "3600", "remainingSeconds" to "0", "resetsAt" to "2026-12-01T00:00:00.000Z"),
        )
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), SpeechAllowance.from(error)?.resetsAt)
        assertNull(SpeechAllowance.from(ApiError.Server(429, "SPEECH_QUOTA_EXCEEDED", "", retryable = false, requestId = null)))
    }

    @Test
    fun newMeaningsCountApartFromNewWords() {
        val summary = ApiJson.decodeFromString(
            NewWordSummary.serializer(),
            """{"total":3,"expansions":1,"groups":{"smooth":[{"meaningId":"a"},{"meaningId":"b","newItemKind":"expansion"}],"retried":[{"meaningId":"c","newItemKind":"later"}]}}""",
        )
        assertEquals(2, summary.newWordCount)
        val items = NewWordGroup.entries.flatMap { summary.groups[it] }
        assertEquals(listOf(false, true, false), items.map { it.isExpansion })
        assertEquals(NewItemKind.NEW_WORD, items.last().newItemKind)
        val counts = CelebrationCounts.of(CommitSummary(newWords = summary))
        assertEquals(2, counts.newWords)
        assertEquals(1, counts.newMeanings)
    }

    @Test
    fun anOnlyNewMeaningSessionCanBePerfect() {
        val item = ResultItem(meaningId = "a", newItemKind = NewItemKind.EXPANSION)
        val summary = NewWordSummary(total = 1, expansions = 1, groups = ResultGroups(mapOf(NewWordGroup.SMOOTH to listOf(item))))
        val counts = CelebrationCounts.of(CommitSummary(newWords = summary))
        assertEquals(0, counts.newWords)
        assertTrue(counts.perfect)
    }
}
