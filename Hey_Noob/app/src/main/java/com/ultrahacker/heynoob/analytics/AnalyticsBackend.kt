package com.ultrahacker.heynoob.analytics

import android.content.Context
import com.ultrahacker.heynoob.analytics.events.AnalyticsEvent

/**
 * Backend contract for analytics. default() now returns the real Firebase
 * backend -- it used to always return NoOpAnalytics regardless of what
 * Firebase dependency was present, which meant every analytics event fired
 * anywhere in the app (see the call sites wired in this same change) was
 * silently discarded no matter how many of them existed.
 */
interface AnalyticsBackend {
    fun start()
    fun stop()
    fun enqueue(event: AnalyticsEvent)

    companion object {
        fun default(context: Context): AnalyticsBackend = FirebaseAnalyticsBackend(context)
    }
}

class NoOpAnalytics : AnalyticsBackend {
    override fun start() {}
    override fun stop() {}
    override fun enqueue(event: AnalyticsEvent) {}
}