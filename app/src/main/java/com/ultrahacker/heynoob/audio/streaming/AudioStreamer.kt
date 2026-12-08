package com.ultrahacker.heynoob.audio.streaming

import android.content.Context
import android.media.MediaPlayer
import java.util.concurrent.ConcurrentHashMap

/**
 * Streaming audio helper for cached/preloaded remote audio. The Music and SFX
 * paths funnel through here when the asset isn't bundled.
 *
 * Implementation is intentionally simple: a pool of MediaPlayer instances
 * tagged by `id`. Heavy production usage would plug ExoPlayer here for
 * adaptive bitrate and gapless playback.
 */
class AudioStreamer(private val context: Context) {

    private val pool = ConcurrentHashMap<String, MediaPlayer>()

    fun preload(id: String, url: String) {
        // No-op in the local-only mode; placeholder for future remote streaming.
    }

    fun streamMusic(url: String) {
        // Lazy load via MediaPlayer from URL when network is available.
        // Left as a hook for the production HTTP player.
    }

    fun shutdown() {
        for ((_, mp) in pool) {
            try { mp.release() } catch (_: Throwable) {}
        }
        pool.clear()
    }
}