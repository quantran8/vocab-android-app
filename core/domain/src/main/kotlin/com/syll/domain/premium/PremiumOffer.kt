package com.syll.domain.premium

import kotlin.math.roundToInt

/**
 * The Play subscriptions that grant Premium (iOS `PremiumProduct`). Must match the backend's `PLAYSTORE_PRODUCT_IDS`
 * and the subscriptions set up in Play Console (docs/PREMIUM_SETUP.md). [YEARLY_WELCOME] is the limit offer's yearly
 * plan (a first-year introductory offer); [LIFETIME] is a one-time product (never consumed).
 */
object PremiumProduct {
    const val MONTHLY = "syll.premium.monthly"
    const val HALF_YEAR = "syll.premium.halfyear"
    const val YEARLY = "syll.premium.yearly"
    const val YEARLY_WELCOME = "syll.premium.yearly.welcome"
    const val LIFETIME = "syll.premium.lifetime"
    /** The plans the paywall lists without `features.playStorePaywall` (an older backend). */
    val paywall = listOf(YEARLY, HALF_YEAR, MONTHLY)
    /** One-time products, queried and bought as `INAPP`: the backend's `PLAYSTORE_LIFETIME_PRODUCT_IDS`. */
    val lifetimeIds = setOf(LIFETIME)
}

/**
 * iOS `PremiumOffer`: a Premium plan as the paywall shows it. Names and prices come from Google Play, already
 * formatted for the learner's country.
 */
data class PremiumOffer(
    val id: String,
    val displayName: String,
    /** The recurring price, e.g. "₫1,290,000". */
    val displayPrice: String,
    val period: Period,
    /** The recurring price in millionths of [currencyCode], for comparing plans and deriving per-month prices. */
    val priceMicros: Long,
    val currencyCode: String,
    /** ISO 8601 length of a free trial the learner can still take ("P1W"); null without one. */
    val freeTrialPeriod: String? = null,
    /** Play's token for the base plan or offer [launchBillingFlow] buys; opaque to the app. */
    val offerToken: String = "",
    /** A first year paid up front at a lower price (the limit offer's yearly plan), when the learner is eligible. */
    val introPrice: IntroPrice? = null,
) {
    enum class Period {
        MONTH, SIX_MONTHS, YEAR,
        /** A one-time purchase that never ends. */
        LIFETIME,
        OTHER,
    }

    data class IntroPrice(val displayPrice: String, val priceMicros: Long)

    /** The months one payment covers, for the price per month; null for lifetime and unknown periods. */
    val months: Int?
        get() = when (period) {
            Period.MONTH -> 1
            Period.SIX_MONTHS -> 6
            Period.YEAR -> 12
            Period.LIFETIME, Period.OTHER -> null
        }

    /** The first-year discount against the plan's own price, in whole percent. */
    val introSavingPercent: Int?
        get() {
            val intro = introPrice ?: return null
            if (priceMicros <= 0) return null
            val percent = ((1 - intro.priceMicros.toDouble() / priceMicros.toDouble()) * 100).roundToInt()
            return percent.takeIf { it > 0 }
        }

    companion object {
        /** Play's billing period ("P1M", "P6M", "P1Y") as a [Period]. */
        fun period(iso: String): Period = when (iso) {
            "P1M" -> Period.MONTH
            "P6M" -> Period.SIX_MONTHS
            "P1Y", "P12M" -> Period.YEAR
            else -> Period.OTHER
        }
    }
}

/** The yearly price against twelve months of the monthly plan, in whole percent; null below 5% or without both. */
val List<PremiumOffer>.yearlySavingPercent: Int?
    get() {
        val monthly = firstOrNull { it.period == PremiumOffer.Period.MONTH }?.priceMicros ?: return null
        val yearly = firstOrNull { it.period == PremiumOffer.Period.YEAR }?.priceMicros ?: return null
        if (monthly <= 0) return null
        val percent = ((1 - yearly.toDouble() / (monthly.toDouble() * 12)) * 100).roundToInt()
        return percent.takeIf { it >= 5 }
    }

/**
 * iOS `PaywallPlanList`, what the plan step lists (6.2): the products in [order], with the limit offer's yearly plan in
 * the yearly slot while it lasts (one plan never shows two prices), and a lifetime purchase apart.
 */
data class PaywallPlanList(val subscriptions: List<PremiumOffer>, val lifetime: PremiumOffer?) {
    companion object {
        operator fun invoke(offers: List<PremiumOffer>, order: List<String>, limitOfferId: String?): PaywallPlanList {
            val byId = offers.associateBy { it.id }
            val listed = order.mapNotNull { byId[it] }.toMutableList()
            val welcome = limitOfferId?.let { byId[it] }?.takeIf { it.introPrice != null }
            if (welcome != null) {
                val yearly = listed.indexOfFirst { it.period == PremiumOffer.Period.YEAR }
                if (yearly >= 0) listed[yearly] = welcome else listed.add(0, welcome)
            }
            return PaywallPlanList(
                subscriptions = listed.filter { it.period != PremiumOffer.Period.LIFETIME },
                lifetime = listed.firstOrNull { it.period == PremiumOffer.Period.LIFETIME },
            )
        }
    }
}
