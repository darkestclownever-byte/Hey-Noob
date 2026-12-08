package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.view.ViewGroup
import com.ironsource.mediationsdk.ISBannerSize
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.IronSourceBannerLayout
import com.ironsource.mediationsdk.adunit.adapter.utility.AdInfo
import com.ironsource.mediationsdk.logger.IronSourceError
import com.ironsource.mediationsdk.sdk.LevelPlayBannerListener
import com.ultrahacker.heynoob.logging.AppLogger

class LevelPlayBannerManager {

    companion object {
        const val BANNER_PLACEMENT_NAME = "Banner_Bottom"
    }

    private var bannerLayout: IronSourceBannerLayout? = null

    fun loadBanner(activity: Activity, container: ViewGroup) {
        destroyBanner()

        val banner = IronSource.createBanner(activity, ISBannerSize.BANNER)
        banner.levelPlayBannerListener = object : LevelPlayBannerListener {
            override fun onAdLoaded(adInfo: AdInfo?) {
                AppLogger.i("LevelPlay Banner loaded successfully")
                container.removeAllViews()
                container.addView(banner)
            }

            override fun onAdLoadFailed(error: IronSourceError?) {
                AppLogger.w("LevelPlay Banner failed to load: ${error?.errorMessage}")
            }

            override fun onAdClicked(adInfo: AdInfo?) {}
            override fun onAdScreenPresented(adInfo: AdInfo?) {}
            override fun onAdScreenDismissed(adInfo: AdInfo?) {}
            override fun onAdLeftApplication(adInfo: AdInfo?) {}
        }

        bannerLayout = banner
        IronSource.loadBanner(banner, BANNER_PLACEMENT_NAME)
    }

    fun destroyBanner() {
        bannerLayout?.let {
            IronSource.destroyBanner(it)
            bannerLayout = null
        }
    }
}
