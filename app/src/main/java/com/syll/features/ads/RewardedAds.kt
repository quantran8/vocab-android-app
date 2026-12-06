package com.syll.features.ads

/** iOS `RewardedAdResult`. */
enum class RewardedAdResult {
    /** Watched to the reward. */
    EARNED,
    /** Closed before the reward. */
    DISMISSED,
    /** None could be loaded or shown. The learner is not held up for it. */
    UNAVAILABLE,
}

/**
 * iOS `RewardedAdProviding`: rewarded ads, for the Puzzle Challenge's second try. The provider hides the ad SDK, so
 * stores, tests and previews never load it.
 */
interface RewardedAdProviding {
    /** Loads an ad in the background, if none is waiting. */
    suspend fun preload()
    /** Shows one and returns once it is closed. */
    suspend fun present(): RewardedAdResult
}

object NoRewardedAds : RewardedAdProviding {
    override suspend fun preload() {}
    override suspend fun present() = RewardedAdResult.UNAVAILABLE
}
