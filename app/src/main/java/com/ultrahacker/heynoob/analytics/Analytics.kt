package com.ultrahacker.heynoob.analytics

import android.content.Context
import com.ultrahacker.heynoob.analytics.events.AnalyticsEvent

/**
 * Lightweight analytics façade. Routes events to a backend over HTTPS. The
 * default implementation is a no-op; plug a real provider (Firebase, your own
 * server) when ready.
 */
class Analytics(private val context: Context) {

    private val backend = AnalyticsBackend.default(context)

    fun start() { backend.start() }
    fun stop()  { backend.stop() }

    fun track(event: AnalyticsEvent) {
        backend.enqueue(event)
    }
}