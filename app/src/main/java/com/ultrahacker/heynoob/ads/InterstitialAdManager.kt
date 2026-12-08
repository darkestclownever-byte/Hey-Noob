package com.ultrahacker.heynoob.ads

import android.app.Activity
import com.ultrahacker.heynoob.save.SaveSystem

/**
 * LevelPlay Interstitial Ad Manager compatibility wrapper
 */
class InterstitialAdManager(private val levelPlayManager: LevelPlayInterstitialManager) {

    fun loadAd() {
        levelPlayManager.loadAd()
    }

    fun maybeShowAfterLevelComplete(activity: Activity, saves: SaveSystem) {
        levelPlayManager.maybeShowAfterLevelComplete(activity, saves)
    }
}
