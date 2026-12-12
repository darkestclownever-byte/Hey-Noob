package com.ultrahacker.heynoob.ads

import android.app.Activity
import com.ultrahacker.heynoob.save.SaveSystem

/** Compatibility wrapper around the direct Google Mobile Ads interstitial manager. */
class InterstitialAdManager(private val googleManager: GoogleInterstitialManager) {

    fun loadAd() {
        googleManager.loadAd()
    }

    fun maybeShowAfterLevelComplete(activity: Activity, saves: SaveSystem) {
        googleManager.maybeShowAfterLevelComplete(activity, saves)
    }
}
