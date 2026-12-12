package com.ultrahacker.heynoob

import android.app.Application
import android.os.StrictMode
import com.ultrahacker.heynoob.analytics.Analytics
import com.ultrahacker.heynoob.audio.AudioManager
import com.ultrahacker.heynoob.analytics.events.AnalyticsEvent
import com.ultrahacker.heynoob.auth.FirebaseAuthManager
import com.ultrahacker.heynoob.billing.BillingManager
import com.ultrahacker.heynoob.download.DownloadManager
import com.ultrahacker.heynoob.engine.HapticsManager
import com.ultrahacker.heynoob.logging.AppLogger
import com.ultrahacker.heynoob.save.SaveSystem
import com.ultrahacker.heynoob.security.SecurityManager
import com.ultrahacker.heynoob.security.SecurityManager.IntegrityLevel
import com.ultrahacker.heynoob.leaderboard.LeaderboardManager
import com.google.firebase.FirebaseApp
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.ultrahacker.heynoob.ads.LevelPlayBannerManager
import com.ultrahacker.heynoob.ads.LevelPlayInterstitialManager
import com.ultrahacker.heynoob.ads.LevelPlayRewardedManager
import com.ultrahacker.heynoob.remoteconfig.RemoteConfigManager
import com.ironsource.mediationsdk.IronSource
import com.ironsource.mediationsdk.sdk.InitializationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch


/**
 * HeyNoob application class. Initialized once on cold start.
 *
 * Boots subsystems in dependency order:
 *  - SecurityManager: must run first; downstream features depend on its
 *    integrity / license state.
 *  - SaveSystem: needs to read settings before audio + UI start.
 *  - AudioManager: independent.
 *  - DownloadManager: needs security + save.
 *  - BillingManager: optional, async.
 *  - Analytics: last, never block startup.
 */
class HeyNoobApp : Application() {

    lateinit var security: SecurityManager
        private set
    lateinit var saves: SaveSystem
        private set
    lateinit var audio: AudioManager
        private set
    lateinit var haptics: HapticsManager
        private set
    lateinit var downloads: DownloadManager
        private set
    lateinit var billing: BillingManager
        private set
    lateinit var analytics: Analytics
        private set
    lateinit var auth: FirebaseAuthManager
        private set
    lateinit var leaderboard: LeaderboardManager
        private set
    lateinit var friends: com.ultrahacker.heynoob.leaderboard.FriendsManager
        private set
    lateinit var events: com.ultrahacker.heynoob.live.FirestoreEventsFeed
        private set
    lateinit var rewardedAds: LevelPlayRewardedManager
        private set
    lateinit var interstitialAds: LevelPlayInterstitialManager
        private set
    lateinit var bannerAds: LevelPlayBannerManager
        private set

    lateinit var remoteConfig: RemoteConfigManager
        private set

    /** True only after LevelPlay reports SDK initialization success. */
    val adsInitialized = MutableStateFlow(false)

    override fun onCreate() {
        super.onCreate()

        // In debug builds, surface accidental main-thread disk/network I/O.
        // The encrypted-prefs keyset load at startup is a known, intentional
        // read, so we only log (never crash) on violations.
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder()
                    .detectNetwork()
                    .penaltyLog()
                    .build()
            )
        }

        AppLogger.i("Application startup begin")
        FirebaseApp.initializeApp(this)

        // Register listeners before initializing LevelPlay, then preload only
        // after its initialization callback. Loading immediately after init is
        // a race: the SDK can still be fetching its app/network configuration,
        // leaving every placement unavailable for the whole session.
        // The rewarded manager uses explicit loadRewardedVideo() calls;
        // manual-load mode must be enabled before initializing the SDK.
        IronSource.setManualLoadRewardedVideo(true)
        rewardedAds = LevelPlayRewardedManager(this)
        interstitialAds = LevelPlayInterstitialManager(this)
        bannerAds = com.ultrahacker.heynoob.ads.LevelPlayBannerManager()

        IronSource.init(this, LEVELPLAY_APP_KEY, object : InitializationListener {
            override fun onInitializationComplete() {
                AppLogger.i("LevelPlay SDK initialized; preloading ads")
                adsInitialized.value = true
                rewardedAds.onSdkInitialized()
                interstitialAds.onSdkInitialized()
            }
        },
            IronSource.AD_UNIT.REWARDED_VIDEO,
            IronSource.AD_UNIT.INTERSTITIAL,
            IronSource.AD_UNIT.BANNER
        )

        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.setCustomKey("version_name", BuildConfig.VERSION_NAME)
        crashlytics.setCustomKey("version_code", BuildConfig.VERSION_CODE)
        crashlytics.setCustomKey("debug_build", BuildConfig.DEBUG)

        security = SecurityManager(this)
        val integrity = security.verifyOnStartup()
        if (integrity == IntegrityLevel.UNSIGNED) {
            AppLogger.e("Application signature not verified; refusing startup")
            // Record why we're about to hard-stop before the throw turns
            // into a fatal crash report -- otherwise Crashlytics only shows
            // "IllegalStateException" with no clue which check failed.
            crashlytics.setCustomKey("hard_stop_reason", "unsigned_integrity")
            crashlytics.log("SecurityManager.verifyOnStartup() returned UNSIGNED at Application.onCreate")
            // Hard stop: refuse to run if the signature can't be verified.
            throw IllegalStateException("Application signature not verified.")
        }

        saves = SaveSystem(this)
        audio = AudioManager(this)
        // Preloaded globally (not per-screen) since button taps happen on
        // almost every screen. This sound previously had a playSfx("ui_tick")
        // call in SettingsActivity but nothing ever loaded it, so it silently
        // never played -- fixed here with the real provided file.
        audio.loadSfx("ui_tick", "audio/ui_tap_subtle.wav")
        audio.loadSfx("reward_win", "audio/ribhavagrawal-coin-recieved-230517.mp3")
        haptics = HapticsManager(this)
        saves.audioSettingsListener = { settings ->
            audio.applyVolumes(settings)
        }
        saves.hapticsSettingsListener = { settings ->
            haptics.applySettings(settings)
        }
        downloads = DownloadManager(this, security)
        billing = BillingManager(this)
        billing.onPurchaseCompleted = { productId ->
            AppLogger.i("Granting reward for purchased product: $productId")
            analytics.track(com.ultrahacker.heynoob.analytics.events.AnalyticsEvent.IapPurchased(productId))
            when (productId) {
                "heynoob.coins.small" -> saves.addCoins(500, applyVipMultiplier = false)
                "heynoob.coins.medium" -> saves.addCoins(1200, applyVipMultiplier = false)
                "heynoob.coins.large" -> saves.addCoins(3000, applyVipMultiplier = false)
                "heynoob.vip.monthly", "heynoob.vip.yearly" -> saves.setVip(true)
                "heynoob.remove_ads" -> saves.setAdsRemoved(true)
                "heynoob.premium_levels" -> saves.setPremiumUnlocked(true)
                else -> AppLogger.w("Purchased product has no reward mapping: $productId")
            }
        }
        analytics = Analytics(this)
        saves.analyticsHook = { achievementId ->
            analytics.track(com.ultrahacker.heynoob.analytics.events.AnalyticsEvent.AchievementUnlocked(achievementId))
        }
        auth = FirebaseAuthManager(this)
        leaderboard = LeaderboardManager()
        friends = com.ultrahacker.heynoob.leaderboard.FriendsManager(this)
        events = com.ultrahacker.heynoob.live.FirestoreEventsFeed()
        com.ultrahacker.heynoob.live.LiveOps.events = events
        remoteConfig = com.ultrahacker.heynoob.remoteconfig.RemoteConfigManager()
        auth.currentUser?.uid?.let { uid -> crashlytics.setUserId(uid) }

        saves.load()
        audio.applyVolumes(saves.audio())
        haptics.applySettings(saves.settings())

        // Account-scoped progress: load/merge/sync happens through
        // saves.bindUser(uid), which handles first-launch-while-signed-in,
        // every future sign-in, AND sign-out -- all via the SAME auth
        // state listener, so there's exactly one code path for "which
        // account's save is currently loaded" instead of duplicating that
        // logic between app startup and LoginActivity. See SaveSystem.
        // bindUser()'s KDoc for why this replaced a simpler "just compare
        // furthestLevel" merge.
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        com.google.firebase.auth.FirebaseAuth.getInstance()
            .addAuthStateListener { firebaseAuth ->
                val uid = firebaseAuth.currentUser?.uid

                if (uid != null) {
                    crashlytics.setUserId(uid)
                }

                appScope.launch {
                    saves.bindUser(uid)
                }
            }

        // Remote Config: fetch once at startup (safe/cheap to call every
        // launch, Remote Config throttles internally). Apply the values
        // that drive actual behavior once the fetch completes -- until
        // then, RemoteConfigManager's own local defaults and SaveSystem's
        // vipCoinMultiplier default (2x) already match today's hardcoded
        // behavior, so there's no "broken" state while this is in flight.
        appScope.launch {
            remoteConfig.fetchAndActivate()
            saves.vipCoinMultiplier = remoteConfig.vipCoinMultiplier()
        }

        analytics.start()
        analytics.track(AnalyticsEvent.AppLaunched(firstInstall = false))
        billing.start()
        downloads.start()
        AppLogger.i("Application startup complete")
    }

    override fun onTerminate() {
        AppLogger.i("Application shutting down")
        billing.shutdown()
        downloads.shutdown()
        analytics.stop()
        audio.release()
        super.onTerminate()
    }

    companion object {
        /** LevelPlay (ironSource) App Key */
        const val LEVELPLAY_APP_KEY = "28bb50785" // Replace with real LevelPlay App Key if different

        @Volatile private var instance: HeyNoobApp? = null

        fun get(): HeyNoobApp =
            instance ?: throw IllegalStateException("HeyNoobApp not initialized yet")
    }

    init { instance = this }
}