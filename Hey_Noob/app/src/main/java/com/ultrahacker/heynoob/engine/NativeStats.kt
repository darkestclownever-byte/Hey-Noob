package com.ultrahacker.heynoob.engine

/**
 * Convenience wrapper over the native stats accessors. Reads lifetime
 * aggregates from the C engine.
 */
data class NativeStatsSnapshot(
    val totalPlaytimeMs: Long,
    val totalDeaths: Long,
    val totalCompletions: Long,
    val totalJumps: Long,
    val totalDashes: Long,
    val fakeExits: Long,
    val hiddenTraps: Long
)

object NativeStats {
    fun snapshot(): NativeStatsSnapshot = NativeStatsSnapshot(
        totalPlaytimeMs = runCatching { NativeBridge.nativeTotalPlaytime() }.getOrDefault(0),
        totalDeaths = runCatching { NativeBridge.nativeTotalDeaths() }.getOrDefault(0),
        totalCompletions = runCatching { NativeBridge.nativeTotalCompletions() }.getOrDefault(0),
        totalJumps = runCatching { NativeBridge.nativeTotalJumps() }.getOrDefault(0),
        totalDashes = runCatching { NativeBridge.nativeTotalDashes() }.getOrDefault(0),
        fakeExits = runCatching { NativeBridge.nativeFakeExits() }.getOrDefault(0),
        hiddenTraps = runCatching { NativeBridge.nativeHiddenTraps() }.getOrDefault(0)
    )
}