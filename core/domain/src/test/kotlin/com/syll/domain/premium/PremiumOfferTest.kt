package com.syll.domain.premium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PremiumOfferTest {
    private fun offer(id: String, period: PremiumOffer.Period, micros: Long) =
        PremiumOffer(id, id, "$", period, micros, "USD")

    @Test
    fun yearlySavingComparesTwelveMonths() {
        val offers = listOf(offer("m", PremiumOffer.Period.MONTH, 6_990_000), offer("y", PremiumOffer.Period.YEAR, 49_990_000))
        assertEquals(40, offers.yearlySavingPercent)
    }

    @Test
    fun noSavingBelowFivePercentOrWithoutBothPlans() {
        assertNull(listOf(offer("m", PremiumOffer.Period.MONTH, 10_000_000), offer("y", PremiumOffer.Period.YEAR, 118_000_000)).yearlySavingPercent)
        assertNull(listOf(offer("y", PremiumOffer.Period.YEAR, 49_990_000)).yearlySavingPercent)
    }

    @Test
    fun periodsParse() {
        assertEquals(PremiumOffer.Period.MONTH, PremiumOffer.period("P1M"))
        assertEquals(PremiumOffer.Period.SIX_MONTHS, PremiumOffer.period("P6M"))
        assertEquals(PremiumOffer.Period.YEAR, PremiumOffer.period("P1Y"))
        assertEquals(PremiumOffer.Period.OTHER, PremiumOffer.period("P3M"))
    }

    private fun plan(id: String, period: PremiumOffer.Period, micros: Long, intro: Long? = null) =
        PremiumOffer(id, id, "$micros", period, micros, "VND", introPrice = intro?.let { PremiumOffer.IntroPrice("$it", it) })

    @Test
    fun plansFollowTheOrderWithLifetimeApart() {
        val offers = listOf(
            plan(PremiumProduct.MONTHLY, PremiumOffer.Period.MONTH, 49_000), plan(PremiumProduct.LIFETIME, PremiumOffer.Period.LIFETIME, 1_490_000),
            plan(PremiumProduct.YEARLY, PremiumOffer.Period.YEAR, 399_000), plan(PremiumProduct.HALF_YEAR, PremiumOffer.Period.SIX_MONTHS, 249_000),
        )
        val order = listOf(PremiumProduct.YEARLY, PremiumProduct.HALF_YEAR, PremiumProduct.MONTHLY, PremiumProduct.LIFETIME)
        val plans = PaywallPlanList(offers, order, null)
        assertEquals(listOf(PremiumProduct.YEARLY, PremiumProduct.HALF_YEAR, PremiumProduct.MONTHLY), plans.subscriptions.map { it.id })
        assertEquals(PremiumProduct.LIFETIME, plans.lifetime?.id)

        val hidden = PaywallPlanList(offers, listOf(PremiumProduct.YEARLY, PremiumProduct.MONTHLY), null)
        assertEquals(listOf(PremiumProduct.YEARLY, PremiumProduct.MONTHLY), hidden.subscriptions.map { it.id })
        assertNull(hidden.lifetime)
        assertEquals(32, offers.filter { it.id in order }.yearlySavingPercent)
    }

    @Test
    fun theLimitOfferTakesTheYearlySlotOnlyWithItsFirstYearPrice() {
        val yearly = plan(PremiumProduct.YEARLY, PremiumOffer.Period.YEAR, 399_000)
        val welcome = plan(PremiumProduct.YEARLY_WELCOME, PremiumOffer.Period.YEAR, 399_000, intro = 299_000)
        val order = listOf(PremiumProduct.YEARLY, PremiumProduct.MONTHLY)
        assertEquals(listOf(PremiumProduct.YEARLY_WELCOME), PaywallPlanList(listOf(yearly, welcome), order, PremiumProduct.YEARLY_WELCOME).subscriptions.map { it.id })
        assertEquals(25, welcome.introSavingPercent)

        val ineligible = plan(PremiumProduct.YEARLY_WELCOME, PremiumOffer.Period.YEAR, 399_000)
        assertEquals(
            "No first-year price for this account: the regular yearly plan",
            listOf(PremiumProduct.YEARLY),
            PaywallPlanList(listOf(yearly, ineligible), order, PremiumProduct.YEARLY_WELCOME).subscriptions.map { it.id },
        )
    }
}
