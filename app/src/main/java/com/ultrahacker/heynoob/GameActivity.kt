package com.ultrahacker.heynoob

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ironsource.mediationsdk.IronSource
import com.ultrahacker.heynoob.analytics.events.AnalyticsEvent
import com.ultrahacker.heynoob.content.LevelCatalog
import com.ultrahacker.heynoob.databinding.ActivityGameBinding
import com.ultrahacker.heynoob.engine.GameEngine
import com.ultrahacker.heynoob.engine.GameSurfaceView
import com.ultrahacker.heynoob.engine.NativeStats
import com.ultrahacker.heynoob.engine.RenderMode
import com.ultrahacker.heynoob.ui.game.CameraEffects
import com.ultrahacker.heynoob.ui.game.GameOverOverlayFragment
import com.ultrahacker.heynoob.ui.game.ParticleOverlayView
import com.ultrahacker.heynoob.ui.game.PauseOverlayFragment
import com.ultrahacker.heynoob.ui.game.ScreenShake
import com.ultrahacker.heynoob.ui.game.VictoryOverlayFragment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * GameActivity: hosts the GLES surface plus an on-screen HUD and touch
 * controls (left/right/dash/jump). Forwards lifecycle to the native engine,
 * drives audio on discrete events, and shows the victory overlay.
 */
class GameActivity : AppCompatActivity() {

    private lateinit var binding: ActivityGameBinding
    private lateinit var surface: GameSurfaceView
    private lateinit var particles: ParticleOverlayView
    private var levelId: Int = 0
    // Last-seen counter values, used purely to detect a fake-exit/hidden-trap
    // event happening (see wireAudio) -- not gameplay state.
    private var lastFakeExits: Long = 0
    private var lastHiddenTraps: Long = 0
    private var overlayShown = false
    // Native jump/dash/fake-exit/hidden-trap counters at the moment this
    // level was (re)loaded -- used to compute this session's delta at exit
    // time, since the native counters themselves are lifetime-for-this-
    // process totals, not per-level. See SaveSystem.addSessionStats.
    private var statsBaseline = com.ultrahacker.heynoob.engine.NativeStatsSnapshot(0, 0, 0, 0, 0, 0, 0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        levelId = intent.getIntExtra(EXTRA_LEVEL_ID, 0)
        com.google.firebase.crashlytics.FirebaseCrashlytics.getInstance()
            .setCustomKey("current_level_id", levelId)

        binding = ActivityGameBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Insert the game surface behind the HUD/controls.
        surface = GameSurfaceView(this).apply { mode = RenderMode.HARDWARE_GL }
        binding.gameRoot.addView(
            surface, 0,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        // Sits above the game surface, below the HUD/buttons -- draws coin
        // sparkle / death dust / victory confetti without blocking touch.
        particles = ParticleOverlayView(this)
        binding.gameRoot.addView(
            particles, 1,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )

        val app = application as HeyNoobApp
        // Record this as the in-progress level so the Continue button can
        // resume here if the player backs out without finishing it. See
        // SaveSystem.onLevelEntered / markLevelCompleted for how this and
        // "just completed" interact.
        app.saves.onLevelEntered(levelId)
        // Apply saved sensitivity + start music.
        GameEngine.applySensitivity(app.saves.sensitivity())
        wireAudio(app)
        wireControls()

        GameEngine.start(this, surface)
        GameEngine.setSkin(skinIndex(app.saves.progress.value.equippedSkin))
        GameEngine.setTheme(themeIndex(app.saves.progress.value.equippedTheme))
        GameEngine.setHat(hatIndex(app.saves.progress.value.equippedHat))
        GameEngine.setTrail(trailIndex(app.saves.progress.value.equippedTrail))
        binding.bossBanner.visibility = if (LevelCatalog.isBoss(levelId)) View.VISIBLE else View.GONE
        GameEngine.loadLevel(levelId)
        statsBaseline = NativeStats.snapshot()
        val musicTrack = if (LevelCatalog.isBoss(levelId)) "audio/Overdrive_Joypad.mp3" else "audio/Tile_Trap_Shuffle.mp3"
        app.audio.playMusic(musicTrack, loop = true)
        app.analytics.track(com.ultrahacker.heynoob.analytics.events.AnalyticsEvent.LevelStarted(levelId))

        observeGameState()
    }

    private fun wireAudio(app: HeyNoobApp) {
        val audio = app.audio
        audio.loadSfx("jump", "audio/8bit-jump.wav")
        audio.loadSfx("death", "audio/retro-fail.wav")
        audio.loadSfx("coin", "audio/sfx_coin.wav")
        audio.loadSfx("checkpoint", "audio/sfx_checkpoint.wav")
        audio.loadSfx("victory", "audio/universfield-level-complete-143022.mp3")
        audio.loadSfx("fake_exit", "audio/gotcha-boing.wav")
        audio.loadSfx("hidden_trap", "audio/buzzy-trap-alarm.wav")
        val haptics = app.haptics
        GameEngine.onSound = { id ->
            // The native engine only emits JUMP/DEATH/COIN/CHECKPOINT/VICTORY
            // sound events -- fake-exit and hidden-trap triggers aren't
            // signaled as events at all, only counted (hn_stats_record_*).
            // Rather than touch native/JNI code to add two more signal
            // types, check those counters here on every sound callback
            // (i.e. very frequently -- at minimum every jump) and fire the
            // new SFX the moment either count ticks up. Not frame-perfect,
            // but effectively instant during normal play.
            val statsNow = NativeStats.snapshot()
            if (statsNow.fakeExits > lastFakeExits) audio.playSfx("fake_exit")
            if (statsNow.hiddenTraps > lastHiddenTraps) audio.playSfx("hidden_trap")
            lastFakeExits = statsNow.fakeExits
            lastHiddenTraps = statsNow.hiddenTraps

            when (id) {
                GameEngine.Snd.JUMP -> audio.playSfx("jump")
                GameEngine.Snd.DEATH -> {
                    audio.playSfx("death")
                    haptics.heavy()
                    ScreenShake.shake(surface)
                    CameraEffects.recoil(surface)
                    particles.deathBurst(surface.width / 2f, surface.height / 2f)
                    // Was never called before -- PlayerProgress.totalDeaths
                    // (shown in Stats) was always 0 regardless of how many
                    // times the player actually died.
                    app.saves.recordDeath(levelId)
                    app.saves.unlockAchievement("first_blood")
                    if (GameEngine.totalDeaths >= 10) app.saves.unlockAchievement("ten_deaths")

                    // These three were already tracked correctly by the native
                    // stats module (hn_player.c calls hn_stats_record_dash /
                    // _fake_exit / _hidden_trap on the real gameplay events) --
                    // NativeStats.snapshot() just was never read anywhere except
                    // the Stats/Profile screens, so nothing ever unlocked off
                    // it. Checked here (frequent, since deaths happen a lot in
                    // this game) rather than only on victory, since dashes/fake
                    // exits/hidden traps can all happen in a run that ends in
                    // death rather than a win.
                    val stats = NativeStats.snapshot()
                    if (stats.totalDashes >= 100) app.saves.unlockAchievement("dash_master")
                    if (stats.fakeExits >= 1) app.saves.unlockAchievement("fake_out")
                    if (stats.hiddenTraps >= 10) app.saves.unlockAchievement("explorer")
                }
                GameEngine.Snd.COIN -> {
                    audio.playSfx("coin")
                    haptics.tick()
                    // Anchored at the HUD coin counter, not the coin's world
                    // position -- the native engine doesn't expose that to
                    // Kotlin (see ParticleOverlayView doc comment).
                    val loc = IntArray(2)
                    binding.hudCoins.getLocationOnScreen(loc)
                    val rootLoc = IntArray(2)
                    binding.gameRoot.getLocationOnScreen(rootLoc)
                    particles.coinBurst(
                        (loc[0] - rootLoc[0] + binding.hudCoins.width / 2).toFloat(),
                        (loc[1] - rootLoc[1] + binding.hudCoins.height / 2).toFloat()
                    )
                }
                GameEngine.Snd.CHECKPOINT -> {
                    audio.playSfx("checkpoint")
                    haptics.light()
                }
                GameEngine.Snd.VICTORY -> {
                    audio.playSfx("victory")
                    haptics.success()
                    CameraEffects.punch(surface)
                    particles.victoryBurst(surface.width / 2f, surface.height * 0.3f)
                }
            }
        }
        // Coin pickups only updated the internal adaptive-trolling profile before,
        // never the player-facing save data -- that's why Stats always showed 0.
        // Gated on isLevelCoinsClaimed so replaying an already-completed level
        // can't farm the same coins for currency over and over -- see
        // SaveSystem.markLevelCoinsClaimed (called from VictoryOverlayFragment)
        // and PlayerProgress.claimedCoinLevels. The pickup's sound/haptics/
        // particle burst above still play either way (visual feedback only);
        // GameEngine.levelCoins (the in-run HUD counter) also still increments
        // via the native engine regardless, since that's this attempt's local
        // count, not the persisted economy.
        GameEngine.onCoin = {
            if (!app.saves.isLevelCoinsClaimed(GameEngine.currentLevelId)) {
                app.saves.addCoins(1)
            }
            app.saves.onCoinCollected()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun wireControls() {
        // Ensure a second finger (e.g. tapping Jump while holding Right) is
        // delivered to that button instead of being swallowed by the button
        // already holding the first pointer.
        binding.gameRoot.isMotionEventSplittingEnabled = true
        holdButton(binding.btnLeft, GameSurfaceView.Buttons.LEFT)
        holdButton(binding.btnRight, GameSurfaceView.Buttons.RIGHT)
        holdButton(binding.btnDash, GameSurfaceView.Buttons.DASH)
        holdButton(binding.btnJump, GameSurfaceView.Buttons.JUMP)
        binding.btnPause.setOnClickListener { showPauseOverlay() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun holdButton(view: View, bit: Int) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    GameEngine.setButton(bit, true); v.isPressed = true; true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    GameEngine.setButton(bit, false); v.isPressed = false; true
                }
                else -> false
            }
        }
    }

    private fun observeGameState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    // HUD
                    binding.hudLevel.text = getString(R.string.hud_level, GameEngine.currentLevelId + 1)
                    val ms = GameEngine.elapsedTimeMs
                    binding.hudTime.text = "%02d:%02d".format(ms / 60000, (ms / 1000) % 60)
                    binding.hudDeaths.text = "☠ ${GameEngine.totalDeaths}/3"
                    binding.hudCoins.text = "🪙 ${GameEngine.levelCoins}"

                    when (GameEngine.state) {
                        GameEngine.GameState.VICTORY -> showOverlayOnce(VictoryOverlayFragment.TAG) {
                            VictoryOverlayFragment()
                        }
                        GameEngine.GameState.GAME_OVER -> showOverlayOnce(GameOverOverlayFragment.TAG) {
                            GameOverOverlayFragment()
                        }
                        else -> overlayShown = false
                    }
                    delay(100)
                }
            }
        }
    }

    private inline fun showOverlayOnce(tag: String, factory: () -> androidx.fragment.app.DialogFragment) {
        if (overlayShown) return
        if (supportFragmentManager.findFragmentByTag(tag) != null) return
        overlayShown = true
        GameEngine.pause()
        GameEngine.clearButtons()
        factory().show(supportFragmentManager, tag)
    }

    fun recreateWithLevel(id: Int) {
        val app = application as HeyNoobApp
        runCatching {
            val exitStats = NativeStats.snapshot()
            app.saves.addSessionStats(
                jumps = exitStats.totalJumps - statsBaseline.totalJumps,
                dashes = exitStats.totalDashes - statsBaseline.totalDashes,
                fakeExits = exitStats.fakeExits - statsBaseline.fakeExits,
                hiddenTraps = exitStats.hiddenTraps - statsBaseline.hiddenTraps
            )
        }

        levelId = id
        overlayShown = false
        app.saves.onLevelEntered(id)
        binding.bossBanner.visibility = if (LevelCatalog.isBoss(id)) View.VISIBLE else View.GONE
        GameEngine.loadLevel(id)
        statsBaseline = NativeStats.snapshot()
        GameEngine.resume()
        app.analytics.track(
            AnalyticsEvent.LevelStarted(id)
        )
    }

    override fun onResume() {
        super.onResume()
        IronSource.onResume(this)
        surface.onResume()
        GameEngine.resume()
    }

    override fun onPause() {
        IronSource.onPause(this)
        GameEngine.pause()
        GameEngine.clearButtons()
        surface.onPause()
        (application as HeyNoobApp).audio.stopMusic()
        super.onPause()
    }

    override fun onDestroy() {
        // Coins are granted live per-pickup (gated on isLevelCoinsClaimed,
        // see wireGameCallbacks' onCoin), and previously only got locked in
        // via markLevelCoinsClaimed on an actual VICTORY (VictoryOverlay-
        // Fragment). That left a real farming loophole: a player who
        // collects a level's coins and then quits/restarts/dies WITHOUT
        // ever finishing it never triggers that lock, so every replay of
        // an unfinished level re-grants the same coins indefinitely.
        // Locking here too -- on any path out of the level screen, not
        // just a win -- closes that gap: the first attempt that banks any
        // coins locks the level's payout for good, matching the "each
        // level's coins can only ever be paid out once" intent described
        // on PlayerProgress.claimedCoinLevels.
        runCatching {
            if (GameEngine.levelCoins > 0) {
                (application as HeyNoobApp).saves.markLevelCoinsClaimed(GameEngine.currentLevelId)
            }
            val exitStats = NativeStats.snapshot()
            (application as HeyNoobApp).saves.addSessionStats(
                jumps = exitStats.totalJumps - statsBaseline.totalJumps,
                dashes = exitStats.totalDashes - statsBaseline.totalDashes,
                fakeExits = exitStats.fakeExits - statsBaseline.fakeExits,
                hiddenTraps = exitStats.hiddenTraps - statsBaseline.hiddenTraps
            )
        }
        GameEngine.unloadLevel()
        GameEngine.onSound = null
        GameEngine.onCoin = null
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        showPauseOverlay()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            showPauseOverlay()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun showPauseOverlay() {
        if (supportFragmentManager.findFragmentByTag(PauseOverlayFragment.TAG) != null) return
        GameEngine.pause()
        GameEngine.clearButtons()
        PauseOverlayFragment().show(supportFragmentManager, PauseOverlayFragment.TAG)
    }

    companion object {
        const val EXTRA_LEVEL_ID = "level_id"

        /** Maps a SkinCatalog id string to the numeric palette index the
         * native renderer's draw_player() switches on. Keep in sync with
         * SkinCatalog.kt's order and hn_render.c's switch. */
        private fun skinIndex(id: String): Int = when (id) {
            "cardboard_box" -> 1
            "traffic_cone"  -> 2
            "rubber_duck"   -> 3
            "ghost"         -> 4
            "golden_noob"   -> 5
            "glitch"        -> 6
            "troll_face"    -> 7
            "noob_prime"    -> 8
            "architect"     -> 9
            else            -> 0 // "default" / unknown
        }

        /** Maps a ThemeCatalog id string to the numeric palette index
         * clear_gradient() switches on. Keep in sync with ThemeCatalog.kt's
         * order and hn_render.c's switch. */
        private fun themeIndex(id: String): Int = when (id) {
            "neon_dusk"   -> 1
            "frostbite"   -> 2
            "toxic_waste" -> 3
            "blood_moon"  -> 4
            "golden_hour" -> 5
            "deep_space"  -> 6
            "retro_wave"  -> 7
            "volcanic"    -> 8
            "void"        -> 9
            else          -> 0 // "default" / unknown
        }

        /** Maps a HatCatalog id string to the numeric hat index draw_hat()
         * switches on. Keep in sync with HatCatalog.kt's order and
         * hn_render.c's switch. */
        private fun hatIndex(id: String): Int = when (id) {
            "party_hat"    -> 1
            "crown"        -> 2
            "wizard_hat"   -> 3
            "halo"         -> 4
            "headphones"   -> 5
            "bandana"      -> 6
            "top_hat"      -> 7
            "flower_crown" -> 8
            "devil_horns"  -> 9
            else           -> 0 // "none" / unknown
        }

        /** Maps a TrailCatalog id string to the numeric trail index
         * draw_trail() switches on. Keep in sync with TrailCatalog.kt's
         * order and hn_render.c's switch. */
        private fun trailIndex(id: String): Int = when (id) {
            "dust"          -> 1
            "sparkle"       -> 2
            "bubbles"       -> 3
            "flame"         -> 4
            "frost"         -> 5
            "static"        -> 6
            "void"          -> 7
            "rainbow"       -> 8
            "architect_ink" -> 9
            else            -> 0 // "none" / unknown
        }
    }
}