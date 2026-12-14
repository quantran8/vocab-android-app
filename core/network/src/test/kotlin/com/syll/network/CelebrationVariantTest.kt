package com.syll.network

import com.syll.domain.practice.CelebrationMilestone
import com.syll.domain.practice.CelebrationVariant
import com.syll.domain.practice.CommitResponse
import com.syll.domain.practice.WordMilestone
import com.syll.domain.ranking.TierKey
import com.syll.domain.ranking.TierUp
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Port of iOS `CelebrationVariantTests`. */
class CelebrationVariantTest {
    /** A session ends with a short variant; the milestones' scenes are never picked at random. */
    @Test
    fun pickIsShortAndNeverRepeats() {
        for (last in CelebrationVariant.entries) {
            repeat(50) {
                val pick = CelebrationVariant.pick(after = last)
                assertTrue(pick.isShort)
                assertNotEquals(last, pick)
            }
        }
    }

    @Test
    fun everyVariantHasItsSoundtrack() {
        for (variant in CelebrationVariant.entries) {
            assertTrue(variant.raw, File("../../app/src/main/res/raw/${variant.soundtrack}.wav").exists())
        }
    }

    private val tierUp = TierUp(4, TierKey.STEADY_EFFORT, Instant.EPOCH)

    /** Collection, then Tier, then words: the rarest is celebrated, the others get a card. */
    @Test
    fun theRarestMilestoneWins() {
        val words = WordMilestone(100)
        assertEquals(CelebrationMilestone.Collection, CelebrationMilestone.of(true, tierUp, words))
        assertEquals(CelebrationMilestone.Tier(4, TierKey.STEADY_EFFORT), CelebrationMilestone.of(false, tierUp, words))
        assertEquals(CelebrationMilestone.Words(100), CelebrationMilestone.of(false, null, words))
        assertNull(CelebrationMilestone.of(false, null, null))
    }

    @Test
    fun aTierWithoutAKeyIsNotCelebrated() {
        assertNull(CelebrationMilestone.of(false, TierUp(9, null, Instant.EPOCH), null))
    }

    @Test
    fun everyMilestoneHasItsOwnScene() {
        val milestones = listOf(CelebrationMilestone.Words(50), CelebrationMilestone.Collection, CelebrationMilestone.Tier(1, TierKey.FIRST_STEPS))
        assertEquals(listOf(CelebrationVariant.COUNT, CelebrationVariant.COMPLETE, CelebrationVariant.UNLOCK), milestones.map { it.variant })
        assertEquals(3, milestones.map { it.variant.artboard }.toSet().size)
        assertFalse(milestones.any { it.variant.isShort })
    }

    @Test
    fun countStartsAtTheMilestoneBefore() {
        val expected = mapOf(50 to 0, 100 to 50, 250 to 100, 500 to 250, 1000 to 500, 2000 to 1000, 12000 to 11000)
        for ((words, start) in expected) assertEquals("$words", start, WordMilestone(words).countsFrom)
    }

    /** The small fireworks stop one word short; only the big one shows the milestone. */
    @Test
    fun countRisesToOneWordShort() {
        for (words in listOf(50, 100, 250, 1000, 10000)) {
            val milestone = WordMilestone(words)
            val counted = (0..14).map { milestone.counted(it, 14) }
            assertEquals(milestone.countsFrom, counted.first())
            assertEquals(words - 1, counted.last())
            assertEquals(counted.sorted(), counted)
        }
    }

    @Test
    fun wordMilestoneDecodesAndIsOptional() {
        fun decode(extra: String) =
            ApiJson.decodeFromString(CommitResponse.serializer(), """{"sessionId":"s1","summary":{}$extra}""").wordMilestone
        assertEquals(WordMilestone(250), decode(""","wordMilestone":{"words":250}"""))
        assertNull(decode(""))
        assertNull(decode(""","wordMilestone":null"""))
    }
}
