package com.ultrahacker.heynoob.engine

import android.content.Context
import android.os.SystemClock
import com.ultrahacker.heynoob.content.LevelLoader

/**
 * Singleton facade for the native engine. The C engine owns all gameplay
 * state; this class only orchestrates lifecycle, threading and IPC.
 *
 * Threading model:
 *  - The native step loop runs on the rendering thread (owned by GameSurfaceView).
 *  - The JNI bridge is thread-safe; we only serialize input snapshots.
 */
object GameEngine {

    @Volatile var state: GameState = GameState.BOOT
        private set

    @Volatile var currentLevelId: Int = 0
        private set

    @Volatile var totalDeaths: Int = 0
    /** Whether a checkpoint has been touched during the current level
     * attempt. Drives the "Trust Fall" achievement (clear without one).
     * Reset alongside totalDeaths/levelCoins in [resetEventTracking]. */
    @Volatile var checkpointTouched: Boolean = false
    @Volatile var levelCoins: Int = 0
        private set

    @Volatile var elapsedTimeMs: Long = 0
        private set

    private var surface: GameSurfaceView? = null
    private var lastStepNanos: Long = 0L
    private var levelLoader: LevelLoader? = null

    /** Held on-screen buttons (bitmask matching hn_button). Set by the HUD. */
    private val heldButtons = java.util.concurrent.atomic.AtomicInteger(0)

    /** Movement sensitivity 0.5..2.0 (1.0 = default). */
    @Volatile var sensitivity: Float = 1.0f

    /** Sound-event callback: receives one of the SND_* bits. Set by GameActivity. */
    @Volatile var onSound: ((Int) -> Unit)? = null
    /** Discrete callbacks (kept for compatibility / overlays). */
    @Volatile var onDeath: (() -> Unit)? = null
    @Volatile var onVictory: (() -> Unit)? = null
    @Volatile var onCoin: (() -> Unit)? = null
    private var lastDeaths = 0
    private var lastCoins = 0

    // Mirror of native HN_SND_* ids (plain values, not bits — the native side
    // is now a FIFO queue).
    object Snd {
        const val JUMP = 1
        const val DEATH = 2
        const val COIN = 3
        const val CHECKPOINT = 4
        const val VICTORY = 5
    }

    fun setButton(bit: Int, down: Boolean) {
        while (true) {
            val cur = heldButtons.get()
            val next = if (down) cur or bit else cur and bit.inv()
            if (heldButtons.compareAndSet(cur, next)) break
        }
        // Latch momentary presses (jump/dash) so a very fast tap that starts and
        // ends between two frames is never dropped. Consumed in tick().
        if (down && (bit == GameSurfaceView.Buttons.JUMP || bit == GameSurfaceView.Buttons.DASH)) {
            while (true) {
                val cur = pendingPress.get()
                if (pendingPress.compareAndSet(cur, cur or bit)) break
            }
        }
    }

    private val pendingPress = java.util.concurrent.atomic.AtomicInteger(0)

    fun clearButtons() { heldButtons.set(0); pendingPress.set(0) }

    fun applySensitivity(value: Float) {
        sensitivity = value
        runCatching { NativeBridge.nativeSetSensitivity(value) }
    }

    /** Cosmetic only -- tells the renderer which shop skin's color palette to
     * draw the player with. Safe to call before or after a level is loaded. */
    fun setSkin(skinId: Int) {
        runCatching { NativeBridge.nativeSetSkin(skinId) }
    }

    /** Cosmetic only -- tells the renderer which shop theme's background
     * gradient to use. Safe to call before or after a level is loaded. */
    fun setTheme(themeId: Int) {
        runCatching { NativeBridge.nativeSetTheme(themeId) }
    }

    /** Cosmetic only -- tells the renderer which shop hat (if any) to draw
     * above the player's cap. Safe to call before or after a level is
     * loaded. */
    fun setHat(hatId: Int) {
        runCatching { NativeBridge.nativeSetHat(hatId) }
    }

    /** Cosmetic only -- tells the renderer which shop trail (if any) to draw
     * behind the player. Safe to call before or after a level is loaded. */
    fun setTrail(trailId: Int) {
        runCatching { NativeBridge.nativeSetTrail(trailId) }
    }

    /** Par time for the currently loaded level, in ms (0 if the level has
     * none set). Powers the "Quick Feet" achievement. */
    fun levelParTimeMs(): Int = runCatching { NativeBridge.nativeLevelParTimeMs() }.getOrDefault(0)

    /** Total coins placed in the currently loaded level (not how many the
     * player has collected -- see [levelCoins]). Powers "Coin Hoarder". */
    fun levelTotalCoins(): Int = runCatching { NativeBridge.nativeLevelTotalCoins() }.getOrDefault(0)

    fun start(context: Context, view: GameSurfaceView) {
        surface = view
        levelLoader = LevelLoader(context.applicationContext)
        AdaptiveMemory.init(context)
        NativeBridge.nativeSetPaths(
            context.filesDir.absolutePath,
            context.cacheDir.absolutePath,
            context.getExternalFilesDir(null)?.absolutePath ?: "",
            context.cacheDir.absolutePath
        )
        NativeBridge.nativeInit("""{"quality":1,"music_volume":0.8,"sfx_volume":0.9}""")
        state = GameState.MENU
    }

    /** Run native engine mutations on the GL thread so they never race with
     *  rendering/stepping (the C engine is single-threaded / not thread-safe). */
    private fun runOnGl(action: () -> Unit) {
        val s = surface
        if (s != null) s.queueEvent(action) else action()
    }

    /**
     * Load a level. The asset JSON read happens on the caller thread; the
     * native mutation is posted to the GL thread. The native side falls back to
     * procedural generation if the JSON is null or fails to parse.
     */
    fun loadLevel(id: Int) {
        state = GameState.LOADING
        val json = runCatching { levelLoader?.loadJson(id) }.getOrNull()
        runOnGl {
            // Push the locally-learned archetype so the level's adaptive (purely
            // psychological) trolls can target this player's habits. Solution
            // path is unaffected — see AdaptiveMemory's fairness invariant.
            runCatching { NativeBridge.nativeSetArchetype(AdaptiveMemory.archetype()) }
            if (json != null) NativeBridge.nativeLoadLevelJson(id, json)
            else NativeBridge.nativeLoadLevel(id)
            currentLevelId = id
            resetEventTracking()
            state = GameState.PLAYING
        }
    }

    fun loadSeed(id: Int, seed: Long) {
        state = GameState.LOADING
        runOnGl {
            NativeBridge.nativeLoadSeed(id, seed)
            currentLevelId = id
            resetEventTracking()
            state = GameState.PLAYING
        }
    }

    fun unloadLevel() {
        runOnGl {
            NativeBridge.nativeUnloadLevel()
            state = GameState.MENU
        }
    }

    fun pause() {
        if (state == GameState.PLAYING) {
            NativeBridge.nativePause()
            state = GameState.PAUSED
        }
    }

    fun resume() {
        if (state == GameState.PAUSED) {
            NativeBridge.nativeResume()
            state = GameState.PLAYING
            lastStepNanos = SystemClock.elapsedRealtimeNanos()
        }
    }

    /**
     * Called only after the player claims the Game Over rewarded-ad reward.
     * The native engine owns the authoritative death count and player state, so
     * it must consume the attempt and respawn before Kotlin resumes ticking.
     */
    fun extraLivesRemaining(): Int =
        runCatching { NativeBridge.nativeExtraLivesRemaining() }.getOrDefault(0)

    fun grantExtraLife() {
        runOnGl {
            if (!NativeBridge.nativeGrantExtraLife()) return@runOnGl
            totalDeaths = NativeBridge.nativeDeaths()
            levelCoins = NativeBridge.nativeLevelCoins()
            elapsedTimeMs = NativeBridge.nativeTimeMs().toLong()
            clearButtons()
            lastStepNanos = SystemClock.elapsedRealtimeNanos()
            state = GameState.PLAYING
        }
    }

    fun restart() {
        // Reload the CURRENT level from its authored JSON. Native restart
        // regenerates procedurally (a DIFFERENT level) for JSON-loaded levels,
        // so we re-load the same JSON to guarantee the player retries exactly
        // the level they just failed. Falls back to native restart only for
        // procedurally-seeded levels that have no JSON.
        val id = currentLevelId
        val json = runCatching { levelLoader?.loadJson(id) }.getOrNull()
        runOnGl {
            runCatching { NativeBridge.nativeSetArchetype(AdaptiveMemory.archetype()) }
            if (json != null) NativeBridge.nativeLoadLevelJson(id, json)
            else NativeBridge.nativeRestart()
            resetEventTracking()
            state = GameState.PLAYING
        }
    }

    /**
     * Called once per frame by [GameSurfaceView]. Marshals input + timing
     * into the native step.
     */
    fun tick() {
        if (state != GameState.PLAYING) return
        val now = SystemClock.elapsedRealtimeNanos()
        val dt = if (lastStepNanos == 0L) 1f / 60f else ((now - lastStepNanos) / 1e9f)
        lastStepNanos = now

        // Consume the latched momentary presses (jump/dash) so a fast tap is
        // never missed, and send them alongside the held state.
        val pressed = pendingPress.getAndSet(0)
        NativeBridge.nativeSetButtons2(heldButtons.get(), pressed)
        NativeBridge.nativeStep(dt.coerceIn(0.001f, 0.05f))

        // Refresh death/coin/time counters BEFORE dispatching this tick's
        // sound events, so a DEATH/CHECKPOINT callback sees the already-
        // updated totalDeaths (e.g. the "Stubborn" achievement checking
        // totalDeaths >= 10 from inside the DEATH handler) instead of the
        // value from one tick ago.
        val deaths = NativeBridge.nativeDeaths()
        totalDeaths = deaths
        levelCoins = NativeBridge.nativeLevelCoins()
        elapsedTimeMs = NativeBridge.nativeTimeMs().toLong()

        // Drain the native sound FIFO: each queued id (e.g. two coins in one
        // frame) is dispatched individually so every event plays.
        val cb = onSound
        var guard = 0
        while (guard++ < 32) {
            val id = NativeBridge.nativeTakeSoundEvents()
            if (id == 0) break
            // Feed the adaptive profile: coins collected signal a "collector".
            if (id == Snd.COIN) { AdaptiveMemory.onCoin(); onCoin?.invoke() }
            if (id == Snd.CHECKPOINT) checkpointTouched = true
            cb?.invoke(id)
        }
        when (NativeBridge.nativeGameState()) {
            4 -> state = GameState.PAUSED
            5 -> state = GameState.GAME_OVER
            6 -> {
                if (state != GameState.VICTORY) AdaptiveMemory.onLevelComplete(elapsedTimeMs)
                state = GameState.VICTORY
            }
            else -> {}
        }
    }

    fun resetEventTracking() { lastDeaths = 0; lastCoins = 0; checkpointTouched = false }

    fun nativeRenderFormat(): IntArray = IntArray(3).also {
        runCatching { NativeBridge.nativeRenderFormat(it) }
    }

    fun nativeCopyRender(buf: ByteArray): Int =
        runCatching { NativeBridge.nativeCopyRender(buf) }.getOrDefault(0)

    fun reportAchievement(id: String, progress: Int = 1) {
        NativeBridge.nativeAchievementProgress(id, progress)
    }

    enum class GameState { BOOT, MENU, LOADING, PLAYING, PAUSED, GAME_OVER, VICTORY }
}