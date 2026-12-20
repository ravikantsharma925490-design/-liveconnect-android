package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback

/**
 * Google AdMob interstitial configuration & service.
 * Shown AT MOST ONCE per call ONLY on the Call Ended screen — never during chats,
 * and never blocks the app if loading fails.
 */
object AdMobConfig {
    const val APP_ID = "ca-app-pub-4584671817749395~7447215874"
    const val PROD_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-4584671817749395/4409988993"
    const val TEST_INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    // Post-call-only ad gating controls (mirroring src/config/ads.ts)
    var adsEnabled: Boolean = true
    var adsEveryNCalls: Int = 1
    var adsMinCallDurationSeconds: Int = 0

    var testMode: Boolean = false
    var adUnitOverride: String? = null

    fun activeInterstitialUnitId(): String = when {
        testMode -> TEST_INTERSTITIAL_AD_UNIT_ID
        !adUnitOverride.isNullOrBlank() -> adUnitOverride!!
        else -> PROD_INTERSTITIAL_AD_UNIT_ID
    }
}

class AdMobService {
    private var initialized = false
    private var interstitialAd: InterstitialAd? = null
    private val shownCallIds = HashSet<String>()
    private val countedCallIds = HashSet<String>()
    private var eligibleCallsCompleted = 0
    private var isLoading = false

    fun initialize(context: Context) {
        if (initialized || !AdMobConfig.adsEnabled) return
        initialized = true
        runCatching {
            MobileAds.initialize(context.applicationContext) {
                preloadInterstitial(context.applicationContext)
            }
        }.onFailure {
            Log.w("AdMobService", "AdMob init skipped: ${it.message}")
        }
    }

    fun preloadInterstitial(context: Context) {
        if (!AdMobConfig.adsEnabled || isLoading || interstitialAd != null) return
        isLoading = true
        runCatching {
            InterstitialAd.load(
                context.applicationContext,
                AdMobConfig.activeInterstitialUnitId(),
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                        isLoading = false
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        isLoading = false
                        Log.d("AdMobService", "Interstitial load failed safely: ${error.message}")
                    }
                }
            )
        }.onFailure {
            isLoading = false
        }
    }

    /**
     * Displays the interstitial at most once for a given callId ONLY on the Call Ended screen,
     * respecting ADS_ENABLED, ADS_EVERY_N_CALLS, and ADS_MIN_CALL_DURATION_SECONDS.
     */
    fun showAfterCallEnded(
        activity: Activity,
        callId: String,
        durationSec: Int = 0,
        onComplete: () -> Unit = {}
    ) {
        if (!AdMobConfig.adsEnabled || callId in shownCallIds) {
            onComplete()
            return
        }
        if (durationSec < AdMobConfig.adsMinCallDurationSeconds) {
            onComplete()
            return
        }
        if (countedCallIds.add(callId)) {
            eligibleCallsCompleted += 1
        }
        val everyN = AdMobConfig.adsEveryNCalls.coerceAtLeast(1)
        if (eligibleCallsCompleted % everyN != 0) {
            onComplete()
            return
        }
        val ad = interstitialAd
        if (ad == null) {
            preloadInterstitial(activity.applicationContext)
            onComplete()
            return
        }
        shownCallIds.add(callId)
        interstitialAd = null
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(activity.applicationContext)
                onComplete()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                preloadInterstitial(activity.applicationContext)
                onComplete()
            }
        }
        runCatching { ad.show(activity) }.onFailure { onComplete() }
    }
}
