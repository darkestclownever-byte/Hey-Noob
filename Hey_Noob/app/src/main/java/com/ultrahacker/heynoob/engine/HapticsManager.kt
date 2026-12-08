package com.ultrahacker.heynoob.engine

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ultrahacker.heynoob.save.model.GameSettings

/**
 * Haptic feedback facade. Mirrors AudioManager's pattern: a settings-driven
 * `enabled` flag applied once from GameSettings, checked on every call, so
 * toggling "Haptics" in Settings takes effect immediately without needing to
 * re-wire callers.
 *
 * Falls back to nothing on devices/API levels without a vibrator rather than
 * throwing -- haptics are enhancement, never required for play.
 */
class HapticsManager(context: Context) {

    private val vibrator: Vibrator? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
                ?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    } catch (t: Throwable) {
        null
    }

    @Volatile var enabled: Boolean = true

    fun applySettings(s: GameSettings) {
        enabled = s.haptics
    }

    /** Tiny tap -- coin pickups, UI confirmations. */
    fun tick() = oneShot(15, 60)

    /** Short, clear pulse -- checkpoints, level-select taps. */
    fun light() = oneShot(25, 90)

    /** Noticeable pulse -- boss-hit style beats, achievement unlocks. */
    fun medium() = oneShot(40, 140)

    /** Strong, sharp jolt -- death / hazard contact. */
    fun heavy() = oneShot(60, 200)

    /** Rising double-pulse -- victory. */
    fun success() {
        if (!enabled || vibrator == null) return
        val v = vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val timings = longArrayOf(0, 30, 60, 45)
            val amplitudes = intArrayOf(0, 120, 0, 220)
            v.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(longArrayOf(0, 30, 60, 45), -1)
        }
    }

    private fun oneShot(durationMs: Long, amplitude: Int) {
        if (!enabled || vibrator == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude.coerceIn(1, 255)))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(durationMs)
        }
    }
}
