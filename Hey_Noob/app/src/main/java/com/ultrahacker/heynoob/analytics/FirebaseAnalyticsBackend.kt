package com.ultrahacker.heynoob.analytics

import android.content.Context
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.ktx.analytics
import com.google.firebase.analytics.ktx.logEvent
import com.google.firebase.ktx.Firebase
import com.ultrahacker.heynoob.analytics.events.AnalyticsEvent

/**
 * Real analytics backend -- the AnalyticsBackend/AnalyticsEvent scaffolding
 * already existed (Analytics.kt, the sealed event hierarchy) but
 * AnalyticsBackend.default() always returned NoOpAnalytics, so every event
 * anywhere in the app was silently discarded regardless of how many call
 * sites fired one.
 *
 * Each event's own fields become Firebase Analytics parameters, using
 * Firebase's standard param names where one exists (e.g. FirebaseAnalytics.
 * Param.LEVEL_NAME) so the automatic Firebase dashboards pick them up
 * without custom configuration.
 */
class FirebaseAnalyticsBackend(context: Context) : AnalyticsBackend {

    private val firebase = Firebase.analytics

    override fun start() {
        firebase.setAnalyticsCollectionEnabled(true)
    }

    override fun stop() {
        firebase.setAnalyticsCollectionEnabled(false)
    }

    override fun enqueue(event: AnalyticsEvent) {
        when (event) {
            is AnalyticsEvent.AppLaunched -> firebase.logEvent(event.name) {
                param("first_install", if (event.firstInstall) 1L else 0L)
            }
            is AnalyticsEvent.LevelStarted -> firebase.logEvent(event.name) {
                param(FirebaseAnalytics.Param.LEVEL, event.levelId.toLong())
            }
            is AnalyticsEvent.LevelCompleted -> firebase.logEvent(event.name) {
                param(FirebaseAnalytics.Param.LEVEL, event.levelId.toLong())
                param("time_ms", event.timeMs)
                param("deaths", event.deaths.toLong())
            }
            is AnalyticsEvent.AchievementUnlocked -> firebase.logEvent(event.name) {
                param(FirebaseAnalytics.Param.ACHIEVEMENT_ID, event.id)
            }
            is AnalyticsEvent.PackDownloaded -> firebase.logEvent(event.name) {
                param("pack_id", event.packId)
                param("size_bytes", event.sizeBytes)
            }
            is AnalyticsEvent.IapPurchased -> firebase.logEvent(FirebaseAnalytics.Event.PURCHASE) {
                param(FirebaseAnalytics.Param.ITEM_ID, event.sku)
            }
            is AnalyticsEvent.Crash -> firebase.logEvent(event.name) {
                // Crashlytics (wired separately, see HeyNoobApp) is the real
                // crash-reporting path with full stack traces; this is just
                // a lightweight funnel signal ("how many sessions saw a
                // crash event fire") for the Analytics dashboards, so only
                // a truncated message is kept here, not the full stack.
                param("message", event.message.take(100))
            }
        }
    }
}
