package com.syll.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS `PremiumTests`: the lifetime plan, the App Store paywall list and the limit offer in `GET /me`. */
class PremiumProfileTest {
    @Test
    fun decodesLifetimeThePaywallAndTheLimitOffer() {
        val profile = ApiJson.decodeFromString(
            UserProfile.serializer(),
            """{"id":"u1","proficiencyLevel":"B1","learningLevel":null,
             "settings":{"explanationLocale":"vi-VN","uiLocale":"vi-VN","timeZone":"Asia/Ho_Chi_Minh","dailyNewWordGoal":5},"scope":null,
             "plan":{"tier":"free","premiumUntil":null,"lifetime":false,"limits":{"maxTopics":3,"maxNewWords":150,"newWordsUsed":150}},
             "limitOffer":{"productId":"syll.premium.yearly.welcome","expiresAt":"2026-12-10T14:30:00.000Z"},
             "features":{"freemiumEnabled":true,"appStorePaywall":["syll.premium.yearly","syll.premium.lifetime"],"playStorePaywall":["syll.premium.yearly","syll.premium.lifetime"]}}""",
        )
        assertEquals(listOf("syll.premium.yearly", "syll.premium.lifetime"), profile.features?.appStorePaywall)
        assertEquals(listOf("syll.premium.yearly", "syll.premium.lifetime"), profile.features?.playStorePaywall)
        val offer = profile.limitOffer!!
        assertEquals("syll.premium.yearly.welcome", offer.productId)
        assertTrue(offer.isOpen(offer.expiresAt.minusSeconds(1)))
        assertFalse(offer.isOpen(offer.expiresAt))

        val lifetime = ApiJson.decodeFromString(PremiumPlan.serializer(), """{"tier":"premium","premiumUntil":"9999-12-31T00:00:00.000Z","lifetime":true}""")
        assertTrue(lifetime.isLifetime)
    }

    @Test
    fun anOlderBackendHasNoLimitOffer() {
        val old = ApiJson.decodeFromString(
            UserProfile.serializer(),
            """{"id":"u1","proficiencyLevel":null,"learningLevel":null,"scope":null,
             "settings":{"explanationLocale":"vi-VN","uiLocale":"vi-VN","timeZone":"UTC","dailyNewWordGoal":5}}""",
        )
        assertNull(old.limitOffer)
        assertNull(old.plan)
    }
}
