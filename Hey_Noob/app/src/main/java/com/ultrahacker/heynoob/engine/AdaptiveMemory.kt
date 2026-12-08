package com.ultrahacker.heynoob.engine

import android.content.Context
import android.content.SharedPreferences

/**
 * Adaptive Troll Memory (local, on-device only).
 *
 * Observes the player's *habits* — how many coins they grab, how fast they
 * clear, how recklessly they die — and distills them into a single archetype.
 * That archetype is pushed to the native engine ([NativeBridge.nativeSetArchetype])
 * so a level's HN_EMIT_ARCHETYPE emitters can fire targeted psychological trolls
 * (bait coins for a collector, patience gates for a speedrunner, ...).
 *
 * FAIRNESS INVARIANT: this only ever drives *optional / psychological* level
 * elements. The one intended solution is identical for every archetype — the
 * adaptive layer never touches the solution path. Nothing here is sent off the
 * device; it is a private profile in SharedPreferences.
 */
object AdaptiveMemory {

    /** Mirrors native `hn_archetype`. */
    object Archetype {
        const val NEUTRAL = 0
        const val COLLECTOR = 1
        const val CAUTIOUS = 2
        const val SPEEDRUNNER = 3
        const val AGGRESSIVE = 4
    }

    private const val PREFS = "adaptive_memory"
    private const val FAST_CLEAR_MS = 25_000L   // "quick" clear threshold
    private const val MIN_SAMPLE = 3            // levels before we commit to a type

    private var prefs: SharedPreferences? = null

    // Lifetime habit counters (persisted).
    private var coins = 0L
    private var levels = 0L
    private var fastClears = 0L
    private var deaths = 0L

    @Volatile private var cached = Archetype.NEUTRAL

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        coins = p.getLong("coins", 0)
        levels = p.getLong("levels", 0)
        fastClears = p.getLong("fastClears", 0)
        deaths = p.getLong("deaths", 0)
        recompute()
    }

    /** Current archetype id (safe to call from any thread). */
    fun archetype(): Int = cached

    fun onCoin() { coins++ }

    fun onDeath() { deaths++ }

    /** Record a level completion; [timeMs] is the clear time. */
    fun onLevelComplete(timeMs: Long) {
        levels++
        if (timeMs in 1 until FAST_CLEAR_MS) fastClears++
        recompute()
        persist()
    }

    /** Reset the learned profile (settings option). */
    fun reset() {
        coins = 0; levels = 0; fastClears = 0; deaths = 0
        recompute(); persist()
    }

    private fun persist() {
        prefs?.edit()?.apply {
            putLong("coins", coins)
            putLong("levels", levels)
            putLong("fastClears", fastClears)
            putLong("deaths", deaths)
            apply()
        }
    }

    /**
     * Classify from ratios. Order matters — the first match wins, most-specific
     * first. Until we have [MIN_SAMPLE] levels of evidence we stay NEUTRAL so a
     * new player isn't mislabelled.
     */
    private fun recompute() {
        if (levels < MIN_SAMPLE) { cached = Archetype.NEUTRAL; return }
        val coinsPerLevel = coins.toDouble() / levels
        val deathsPerLevel = deaths.toDouble() / levels
        val fastRatio = fastClears.toDouble() / levels

        cached = when {
            // Rushes through fast but dies a lot -> reckless.
            fastRatio >= 0.5 && deathsPerLevel >= 3.0 -> Archetype.AGGRESSIVE
            // Consistently quick and clean -> speedrunner.
            fastRatio >= 0.5 -> Archetype.SPEEDRUNNER
            // Hoovers up coins -> collector.
            coinsPerLevel >= 3.0 -> Archetype.COLLECTOR
            // Slow, deliberate, rarely dies -> cautious.
            deathsPerLevel <= 1.5 -> Archetype.CAUTIOUS
            else -> Archetype.NEUTRAL
        }
    }
}
