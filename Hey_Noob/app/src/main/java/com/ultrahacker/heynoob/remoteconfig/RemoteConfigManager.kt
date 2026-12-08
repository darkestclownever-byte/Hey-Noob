package com.ultrahacker.heynoob.remoteconfig

import com.google.firebase.remoteconfig.ktx.remoteConfig
import com.google.firebase.remoteconfig.ktx.remoteConfigSettings
import com.google.firebase.ktx.Firebase
import com.ultrahacker.heynoob.logging.AppLogger
import kotlinx.coroutines.tasks.await

/**
 * Wraps Firebase Remote Config. Every key has a hardcoded local default, so
 * the app behaves identically to today even if the fetch fails, is offline,
 * or nothing has ever been configured in the Firebase console -- Remote
 * Config only ever *overrides* behavior, it's never required for the app to
 * function.
 *
 * Keys currently wired to actual behavior (see their call sites):
 *  - maintenance_mode        -> MainMenuActivity blocks play with a dialog
 *  - min_supported_version   -> MainMenuActivity prompts an update
 *  - vip_coin_multiplier     -> SaveSystem's VIP "earn more coins" perk
 *  - lucky_spin_enabled      -> kill switch, checked by MainMenuActivity
 *
 * To add a new tunable: add a default here, read it with get()/getBoolean()
 * wherever it's needed, and set a matching key in Firebase Console ->
 * Remote Config to override it without an app update.
 */
class RemoteConfigManager {

    private val remoteConfig = Firebase.remoteConfig

    private val defaults = mapOf(
        "maintenance_mode" to false,
        "maintenance_message" to "Hey! Noob is down for maintenance. Please try again soon.",
        "min_supported_version" to 1L,
        "vip_coin_multiplier" to 2L,
        "lucky_spin_enabled" to true
    )

    init {
        remoteConfig.setConfigSettingsAsync(
            remoteConfigSettings {
                // 1 hour in production is standard practice; Firebase also
                // enforces its own throttling on top of this regardless.
                minimumFetchIntervalInSeconds = 3600
            }
        )
        remoteConfig.setDefaultsAsync(defaults)
    }

    /** Fetches and activates the latest values. Safe to call every app
     * launch -- Remote Config's own throttling means this is cheap even if
     * called more often than the minimum fetch interval. Failures are
     * logged and otherwise ignored; the defaults (or last-activated values)
     * simply keep being used. */
    suspend fun fetchAndActivate() {
        runCatching {
            remoteConfig.fetchAndActivate().await()
        }.onFailure { AppLogger.e("Remote Config fetch failed, using defaults/cached values", it) }
    }

    fun isMaintenanceMode(): Boolean = remoteConfig.getBoolean("maintenance_mode")
    fun maintenanceMessage(): String = remoteConfig.getString("maintenance_message")
    fun minSupportedVersion(): Long = remoteConfig.getLong("min_supported_version")
    fun vipCoinMultiplier(): Int = remoteConfig.getLong("vip_coin_multiplier").toInt().coerceAtLeast(1)
    fun isLuckySpinEnabled(): Boolean = remoteConfig.getBoolean("lucky_spin_enabled")
}
