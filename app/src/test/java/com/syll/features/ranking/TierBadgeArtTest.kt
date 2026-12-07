package com.syll.features.ranking

import com.syll.designsystem.components.Illustration
import com.syll.domain.ranking.TierKey
import org.junit.Assert.assertEquals
import org.junit.Test

/** iOS `RankingTests.testTierBadgeFollowsTheKeyAndFallsBackToTheLevel`. */
class TierBadgeArtTest {
    @Test
    fun tierBadgeFollowsTheKeyAndFallsBackToTheLevel() {
        assertEquals(Illustration.TIER_NONE, Illustration.tierBadge(0, null))
        assertEquals(Illustration.TIER_NONE, Illustration.tierBadge(0, TierKey.FIRST_STEPS))
        assertEquals(Illustration.TIER_1, Illustration.tierBadge(1, TierKey.FIRST_STEPS))
        assertEquals(Illustration.TIER_6, Illustration.tierBadge(6, TierKey.DEDICATED))
        assertEquals(Illustration.TIER_7, Illustration.tierBadge(7, TierKey.LASTING_MARK))
        assertEquals(Illustration.TIER_3, Illustration.tierBadge(3, TierKey.UNKNOWN))
        assertEquals(Illustration.TIER_7, Illustration.tierBadge(9, TierKey.UNKNOWN))
    }
}
