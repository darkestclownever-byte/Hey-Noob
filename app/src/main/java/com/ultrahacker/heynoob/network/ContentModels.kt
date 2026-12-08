package com.ultrahacker.heynoob.network

import kotlin.math.roundToLong

/**
 * Shared network/content models. Single source of truth so the download
 * manager, UI and API client all agree on shapes.
 */

/** One downloadable asset pack described by the server manifest. */
data class ManifestEntry(
    val id: String,
    val title: String,
    val url: String,
    val sizeBytes: Long,
    val sha256: String,
    val version: Int,
    /** "levels" | "audio" | "skins" | "seasonal" etc. */
    val kind: String = "levels",
    /** If true, requires VIP / premium entitlement validated server-side. */
    val premium: Boolean = false
)

/** Full manifest returned by the content server. */
data class Manifest(
    val schemaVersion: Int = 1,
    val generatedAtMs: Long = 0,
    val packs: List<ManifestEntry> = emptyList()
)

/** Progress snapshot emitted during a download. */
data class DownloadProgress(
    val packId: String = "",
    val downloadedBytes: Long = 0,
    val totalBytes: Long = 0,
    val speedBytesPerSec: Long = 0,
    val etaSeconds: Long = 0
) {
    val fraction: Float get() = if (totalBytes <= 0) 0f else (downloadedBytes.toFloat() / totalBytes)
    val percent: Int get() = (fraction * 100f).toInt().coerceIn(0, 100)

    fun formattedEta(): String {
        if (etaSeconds <= 0) return "--:--"
        val m = etaSeconds / 60
        val r = etaSeconds % 60
        return "%d:%02d".format(m, r)
    }

    fun formattedSpeed(): String = formatBytes(speedBytesPerSec) + "/s"

    fun formattedRemaining(): String {
        val remaining = (totalBytes - downloadedBytes).coerceAtLeast(0)
        return formatBytes(remaining) + " left"
    }

    companion object {
        fun formatBytes(b: Long): String = when {
            b < 1024 -> "$b B"
            b < 1024 * 1024 -> "${(b / 1024.0).roundToLong()} KB"
            b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1024.0 / 1024.0)
            else -> "%.2f GB".format(b / 1024.0 / 1024.0 / 1024.0)
        }
    }
}