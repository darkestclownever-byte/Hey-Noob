package com.ultrahacker.heynoob.analytics.events

/**
 * Sealed analytics event hierarchy. Keep this stable across builds so the
 * backend dashboards don't break.
 */
sealed class AnalyticsEvent(val name: String) {
    data class AppLaunched(val firstInstall: Boolean) : AnalyticsEvent("app_launched")
    data class LevelStarted(val levelId: Int) : AnalyticsEvent("level_started")
    data class LevelCompleted(val levelId: Int, val timeMs: Long, val deaths: Int) : AnalyticsEvent("level_completed")
    data class AchievementUnlocked(val id: String) : AnalyticsEvent("achievement_unlocked")
    data class PackDownloaded(val packId: String, val sizeBytes: Long) : AnalyticsEvent("pack_downloaded")
    data class IapPurchased(val sku: String) : AnalyticsEvent("iap_purchased")
    data class Crash(val message: String, val stack: String) : AnalyticsEvent("crash")
}