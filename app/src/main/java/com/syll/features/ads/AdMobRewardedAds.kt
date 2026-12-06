package com.syll.features.ads

import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * iOS `AdMobRewardedAds`: Google AdMob rewarded ads. Consent, the SDK start and the activity are [AdMobInterstitials]'s
 * job, which runs first for every free learner; this only loads and shows. Null unit: none (`NoRewardedAds`).
 */
class AdMobRewardedAds(context: Context, private val unitId: String, private val interstitials: AdMobInterstitials) : RewardedAdProviding {
    private val context = context.applicationContext
    private var ad: RewardedAd? = null
    private var isLoading = false

    override suspend fun preload() {
        interstitials.prepare()
        if (!interstitials.canRequestAds || ad != null || isLoading) return
        isLoading = true
        try {
            ad = suspendCancellableCoroutine { continuation ->
                RewardedAd.load(context, unitId, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(loaded: RewardedAd) {
                        if (continuation.isActive) continuation.resume(loaded)
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                })
            }
        } finally {
            isLoading = false
        }
    }

    override suspend fun present(): RewardedAdResult {
        if (ad == null) preload()
        val loaded = ad ?: return RewardedAdResult.UNAVAILABLE
        val host = interstitials.host ?: return RewardedAdResult.UNAVAILABLE
        ad = null
        var earned = false
        val dismissed = CompletableDeferred<Unit>()
        loaded.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                dismissed.complete(Unit)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                dismissed.complete(Unit)
            }
        }
        loaded.show(host) { earned = true }
        dismissed.await()
        return if (earned) RewardedAdResult.EARNED else RewardedAdResult.DISMISSED
    }
}
