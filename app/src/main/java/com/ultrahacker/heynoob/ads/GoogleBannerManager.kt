package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.ultrahacker.heynoob.logging.AppLogger

/** Direct Google Mobile Ads banner inventory. Uses Google's official test unit ID. */
class GoogleBannerManager {

    companion object {
        private const val TEST_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"
    }

    private var bannerView: AdView? = null
    private var activeContainer: ViewGroup? = null

    fun loadBanner(activity: Activity, container: ViewGroup) {
        destroyBanner()
        activeContainer = container
        container.visibility = View.GONE

        val adView = AdView(activity)
        adView.adUnitId = TEST_BANNER_AD_UNIT_ID
        adView.setAdSize(AdSize.BANNER)
        adView.adListener = object : AdListener() {
            override fun onAdLoaded() {
                if (bannerView !== adView || activeContainer !== container || activity.isFinishing || activity.isDestroyed) return
                AppLogger.i("Google AdMob banner test ad loaded")
                container.removeAllViews()
                container.addView(adView)
                container.visibility = View.VISIBLE
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                AppLogger.w("Google AdMob banner test ad failed to load: ${error.message} (code=${error.code})")
            }
        }
        bannerView = adView
        adView.loadAd(AdRequest.Builder().build())
    }

    fun destroyBanner() {
        bannerView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        bannerView = null
        activeContainer?.removeAllViews()
        activeContainer?.visibility = View.GONE
        activeContainer = null
    }
}
