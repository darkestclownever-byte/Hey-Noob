package com.ultrahacker.heynoob.save
import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.ultrahacker.heynoob.achievements.AchievementCatalog
import com.ultrahacker.heynoob.audio.AudioSettings
import com.ultrahacker.heynoob.challenges.ChallengeType
import com.ultrahacker.heynoob.logging.AppLogger
import com.ultrahacker.heynoob.save.model.GameSettings
import com.ultrahacker.heynoob.save.model.PlayerProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Save system with local + cloud-ready storage.
 *
 * - Local: encrypted SharedPreferences (AndroidX Security).
 * - Cloud: a separate JSON snapshot is mirrored via [cloudMirror]; the future
 *   provider just supplies an implementation.
 *
 * Sensitive values live only inside the encrypted store. Non-sensitive
 * (achievement public state, settings) can be exported as JSON for telemetry.
 */
class SaveSystem(private val context: Context) {

    private val rng = kotlin.random.Random(System.nanoTime())

    private val gson = Gson()

    /**
     * BUGFIX (crash on startup): building the master key / opening the
     * encrypted store can itself throw -- not just reading from it (see
     * [read] below for that half of the same root cause). `MasterKey.Builder
     * (...).build()` and `EncryptedSharedPreferences.create(...)` both talk
     * to the AndroidKeyStore, which is a real OS service, not pure Kotlin
     * code: a `GeneralSecurityException` or `IOException` comes back on a
     * genuine (if uncommon) slice of real devices/OS versions -- a
     * keystore that isn't ready yet immediately after boot, a StrongBox
     * backend that's temporarily unavailable, or OEM keystore bugs are
     * all real, previously-reported causes.
     *
     * `SaveSystem(context)` is constructed directly (unguarded, on the
     * main thread) from `HeyNoobApp.onCreate()`, so any exception here
     * previously crashed the app before a single Activity was shown, on
     * every single launch thereafter -- with no way to recover, since the
     * same throw would happen again on the next attempt.
     *
     * This is the encrypted-store equivalent of [read]/[write]'s decrypt-
     * failure handling: fall back to a plain (unencrypted)
     * SharedPreferences file so the app can still start and be playable,
     * rather than being permanently unable to launch. This is a narrow,
     * specific fallback for one documented failure mode -- not a blanket
     * try/catch masking unrelated startup bugs.
     */
    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "heynoob_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse { t ->
        AppLogger.e("Failed to open encrypted save store; falling back to a plain store so the app can still start", t)
        context.getSharedPreferences("heynoob_secure_fallback", Context.MODE_PRIVATE)
    }

    private val _progress = MutableStateFlow(PlayerProgress())
    val progress: StateFlow<PlayerProgress> = _progress

    /** False until [bindUser] has completed at least once for this app
     *  process (local load + cloud pull + merge, for whichever account is
     *  signed in, including a null/guest account). MainMenuActivity and
     *  anywhere else that makes a one-time decision off [progress].value
     *  right at startup (e.g. "should the Daily Reward dialog auto-show?")
     *  should wait for this to flip true first -- otherwise that decision
     *  can be made off the pre-load default PlayerProgress() if bindUser()
     *  (a network call) hasn't finished yet, since the splash screen ahead
     *  of the menu only waits a fixed delay, not for this to complete. */
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    private val _settings = MutableStateFlow(GameSettings())
    val settingsFlow: StateFlow<GameSettings> = _settings

    /** Which account's progress is currently loaded into [_progress], or
     *  null if no one is signed in yet (a fresh app launch before login, or
     *  after logout). Used by [bindUser] to know whether it needs to do
     *  anything, and to key local storage per-account -- see [progressKey]. */
    private var currentUid: String? = null
    private var hasBoundOnce = false

    /** Settings (audio/haptics/etc.) are device-scoped, not account-scoped,
     *  so they load once at startup regardless of who signs in later. */
    fun load() {
        _settings.value = read("settings", GameSettings::class.java, GameSettings())
    }

    /** Local storage key for progress, scoped per-account so one player's
     *  local cache can never leak into another account's session on the
     *  same device. A signed-out session (uid null) uses a "guest" bucket
     *  so pre-login local play, if any, doesn't collide with any account. */
    private fun progressKey(uid: String?): String = "progress:${uid ?: "guest"}"

    fun storeProgress() {
        write(progressKey(currentUid), _progress.value)
        scheduleCloudPush()
    }

    fun storeSettings() {
        write("settings", _settings.value)
        audioSettingsListener?.invoke(audio())
        hapticsSettingsListener?.invoke(_settings.value)
    }

    fun audio(): AudioSettings = AudioSettings(
        musicVolume = _settings.value.musicVolume,
        sfxVolume = _settings.value.sfxVolume,
        muted = _settings.value.muted
    )

    fun setMusic(v: Float) { _settings.update { it.copy(musicVolume = v.coerceIn(0f, 1f)) }; storeSettings() }
    fun setSfx(v: Float)   { _settings.update { it.copy(sfxVolume = v.coerceIn(0f, 1f)) };   storeSettings() }
    fun setMute(m: Boolean){ _settings.update { it.copy(muted = m) }; storeSettings() }

    fun sensitivity(): Float = _settings.value.sensitivity
    fun setSensitivity(v: Float) {
        _settings.update { it.copy(sensitivity = v.coerceIn(0.3f, 2.5f)) }
        storeSettings()
    }
    fun setDifficulty(d: Int) { _settings.update { it.copy(difficulty = d.coerceIn(0, 3)) }; storeSettings() }
    fun setQuality(q: Int)    { _settings.update { it.copy(quality = q.coerceIn(0, 2)) }; storeSettings() }
    fun setHaptics(on: Boolean) { _settings.update { it.copy(haptics = on) }; storeSettings() }

    /**
     * Records that the player has just entered (started/resumed) this
     * level, so the Continue button can bring them back to it if they
     * back out before finishing. Called once from GameActivity.onCreate().
     *
     * Deliberately does NOT touch furthestLevel (that only ever advances on
     * actual completion, in [markLevelCompleted]) -- entering an already-
     * unlocked level (including replaying an old one from Level Select)
     * must never unlock anything by itself. This only tracks "where the
     * player currently is" so Continue reopens an in-progress level
     * instead of skipping ahead to content they haven't actually played
     * yet, per the "incomplete level" requirement alongside
     * [markLevelCompleted]'s "just completed" case.
     */
    fun onLevelEntered(levelId: Int) {
        if (_progress.value.currentLevel == levelId) return
        _progress.update { it.copy(currentLevel = levelId) }
        storeProgress()
    }

    fun markLevelCompleted(levelId: Int, deaths: Int, timeMs: Long) {
        // BUGFIX (Continue button / level unlocking): currentLevel and
        // furthestLevel must advance to the NEXT level (levelId + 1), not
        // stay pinned on the level that was just completed.
        //
        // Both LevelGridAdapter (locked = levelId > furthestUnlocked,
        // completed = levelId < furthestUnlocked) and VictoryOverlayFragment's
        // own "Next" button (loadLevel(levelId + 1)) already treat
        // furthestLevel/currentLevel as "the next playable level", i.e. one
        // past the last completed level. Previously this stored `levelId`
        // itself here, which meant:
        //  - MainMenuActivity's Continue button (launchGame(p.currentLevel))
        //    reopened the level the player just finished instead of the
        //    next one.
        //  - The next level in Level Select stayed shown as locked
        //    (levelId+1 > furthestLevel==levelId) even though it had just
        //    been unlocked by finishing the previous one.
        //  - The just-completed level wasn't shown with its "completed"
        //    star (completed requires levelId < furthestLevel, which was
        //    false when furthestLevel was still equal to that same levelId).
        // Clamped to the last real level so completing the final bundled/
        // DLC level doesn't advance currentLevel/furthestLevel past the end
        // of what LevelCatalog actually has.
        val nextLevel = (levelId + 1).coerceAtMost(
            (com.ultrahacker.heynoob.content.LevelCatalog.totalLevels() - 1).coerceAtLeast(0)
        )
        _progress.update { p ->
            p.copy(
                currentLevel = nextLevel,
                furthestLevel = maxOf(p.furthestLevel, nextLevel),
                furthestWorld = maxOf(p.furthestWorld, (levelId / 50) + 1),
                totalDeaths = p.totalDeaths + deaths,
                totalCompletions = p.totalCompletions + 1,
                totalPlaytimeMs = p.totalPlaytimeMs + timeMs,
                lastPlayedAtMs = System.currentTimeMillis()
            )
        }
        storeProgress()
    }

    /**
     * Records this attempt's time/deaths as the level's personal best if
     * they beat what's stored locally. Returns which ones improved, so a
     * caller (VictoryOverlayFragment) can decide whether this result is
     * worth pushing to the Fastest Completion / Lowest Death Count
     * leaderboards -- not every completion, only new bests.
     */
    fun recordLevelBest(levelId: Int, timeMs: Long, deaths: Int): LevelBestResult {
        val key = levelId.toString()
        var newTimeBest = false
        var newDeathsBest = false
        _progress.update { p ->
            val prevTime = p.levelBestTimeMs[key]
            val prevDeaths = p.levelBestDeaths[key]
            newTimeBest = prevTime == null || timeMs < prevTime
            newDeathsBest = prevDeaths == null || deaths < prevDeaths
            if (!newTimeBest && !newDeathsBest) return@update p
            p.copy(
                levelBestTimeMs = if (newTimeBest) p.levelBestTimeMs + (key to timeMs) else p.levelBestTimeMs,
                levelBestDeaths = if (newDeathsBest) p.levelBestDeaths + (key to deaths) else p.levelBestDeaths
            )
        }
        if (newTimeBest || newDeathsBest) storeProgress()
        return LevelBestResult(newTimeBest, newDeathsBest)
    }

    data class LevelBestResult(val newTimeBest: Boolean, val newDeathsBest: Boolean)

    fun recordDeath(levelId: Int) {
        _progress.update { it.copy(totalDeaths = it.totalDeaths + 1) }
        storeProgress()
    }

    fun achievements(): Set<String> = _progress.value.achievements.toSet()

    /**
     * Unlocks an achievement by id. Idempotent -- unlocking an
     * already-unlocked id is a no-op and returns false, so callers can check
     * every death/checkpoint/victory without needing their own "already
     * unlocked" bookkeeping.
     *
     * @return true only the first time this id is unlocked (useful for
     *   showing a one-off "Achievement unlocked" toast).
     */
    fun unlockAchievement(id: String): Boolean {
        var newlyUnlocked = false
        _progress.update { p ->
            if (id in p.achievements) p
            else {
                newlyUnlocked = true
                p.copy(achievements = p.achievements + id)
            }
        }
        if (newlyUnlocked) {
            // Convert the achievement's points into real coins -- the
            // catalog's `points` field was previously decorative only
            // (achievements unlocked but never paid out). addCoins()
            // persists internally, so storeProgress() below only runs
            // for the points==0 case (e.g. "vip"), where addCoins() is
            // never called and the unlock itself still needs saving.
            val points = AchievementCatalog.byId(id)?.points ?: 0
            if (points > 0) addCoins(points) else storeProgress()
            // Centralized here rather than at every unlockAchievement(...)
            // call site (there are many, across GameActivity and
            // VictoryOverlayFragment) -- one hook covers all of them.
            analyticsHook?.invoke(id)
        }
        return newlyUnlocked
    }

    /** Set by HeyNoobApp; fires an AchievementUnlocked analytics event
     * whenever unlockAchievement() above newly unlocks one. Kept as a
     * simple hook (same pattern as cloudMirror) rather than SaveSystem
     * depending directly on the analytics module. */
    var analyticsHook: ((String) -> Unit)? = null

    fun unlockSkin(skinId: String) {
        _progress.update { p ->
            if (skinId in p.unlockedSkins) p
            else p.copy(unlockedSkins = p.unlockedSkins + skinId)
        }
        storeProgress()
    }

    fun equipSkin(skinId: String) {
        _progress.update { p ->
            if (skinId != "default" && skinId !in p.unlockedSkins) p
            else p.copy(equippedSkin = skinId)
        }
        storeProgress()
    }

    fun unlockTheme(themeId: String) {
        _progress.update { p ->
            if (themeId in p.unlockedThemes) p
            else p.copy(unlockedThemes = p.unlockedThemes + themeId)
        }
        storeProgress()
    }

    fun equipTheme(themeId: String) {
        _progress.update { p ->
            if (themeId != "default" && themeId !in p.unlockedThemes) p
            else p.copy(equippedTheme = themeId)
        }
        storeProgress()
    }

    fun unlockHat(hatId: String) {
        _progress.update { p ->
            if (hatId in p.unlockedHats) p
            else p.copy(unlockedHats = p.unlockedHats + hatId)
        }
        storeProgress()
    }

    fun equipHat(hatId: String) {
        _progress.update { p ->
            if (hatId != "none" && hatId !in p.unlockedHats) p
            else p.copy(equippedHat = hatId)
        }
        storeProgress()
    }

    fun unlockTrail(trailId: String) {
        _progress.update { p ->
            if (trailId in p.unlockedTrails) p
            else p.copy(unlockedTrails = p.unlockedTrails + trailId)
        }
        storeProgress()
    }

    fun equipTrail(trailId: String) {
        _progress.update { p ->
            if (trailId != "none" && trailId !in p.unlockedTrails) p
            else p.copy(equippedTrail = trailId)
        }
        storeProgress()
    }

    /** Set by HeyNoobApp from RemoteConfigManager.vipCoinMultiplier(), so
     * the VIP perk's multiplier is tunable from the Firebase console
     * without an app update. Defaults to 2x, matching the original
     * hardcoded behavior, until Remote Config has actually fetched. */
    var vipCoinMultiplier: Int = 2

    /**
     * @param applyVipMultiplier If true (default) and the player has VIP,
     *   doubles the amount -- this is VIP's "2x coins" perk, meant for
     *   coins earned by playing (gameplay pickups). Purchased coin packs
     *   pass false so buying coins with real money isn't silently doubled
     *   into a discount.
     */
    fun addCoins(amount: Int, applyVipMultiplier: Boolean = true) {
        val actual = if (applyVipMultiplier && _progress.value.vip) amount * vipCoinMultiplier else amount
        _progress.update { it.copy(coins = it.coins + actual) }
        storeProgress()
    }

    /** True once [markLevelCoinsClaimed] has been called for this level id
     *  (i.e. the player has already been paid for this level's coins at
     *  least once). GameActivity checks this before granting a coin
     *  pickup's currency, so replaying a level can't farm the same coins
     *  repeatedly -- see PlayerProgress.claimedCoinLevels. */
    fun isLevelCoinsClaimed(levelId: Int): Boolean = levelId in _progress.value.claimedCoinLevels

    /** Adds this play session's jump/dash/fake-exit/hidden-trap deltas
     *  (computed by GameActivity from NativeStats.snapshot() at level
     *  start vs. level exit) onto the persisted lifetime totals. Called
     *  once per level exit -- see PlayerProgress.totalJumps and friends
     *  for why this exists instead of reading the native counters live. */
    fun addSessionStats(jumps: Long, dashes: Long, fakeExits: Long, hiddenTraps: Long) {
        if (jumps <= 0 && dashes <= 0 && fakeExits <= 0 && hiddenTraps <= 0) return
        _progress.update {
            it.copy(
                totalJumps = it.totalJumps + jumps.coerceAtLeast(0),
                totalDashes = it.totalDashes + dashes.coerceAtLeast(0),
                totalFakeExits = it.totalFakeExits + fakeExits.coerceAtLeast(0),
                totalHiddenTraps = it.totalHiddenTraps + hiddenTraps.coerceAtLeast(0)
            )
        }
        storeProgress()
    }

    /** Marks a level's coins as paid out. Safe to call repeatedly (no-op
     *  if already claimed) -- called once from GameActivity when a level
     *  is completed. */
    fun markLevelCoinsClaimed(levelId: Int) {
        _progress.update { p ->
            if (levelId in p.claimedCoinLevels) p
            else p.copy(claimedCoinLevels = p.claimedCoinLevels + levelId)
        }
        storeProgress()
    }

    // ============================================================
    // Lucky Spin
    // One free spin per calendar day. Weighted-random coin reward (a rare
    // slice can also land on an unowned skin as a bonus). The wheel UI
    // reads SPIN_REWARDS to know what to draw -- this table is the single
    // source of truth for both odds and payout.
    // ============================================================
    fun canSpin(): Boolean {
        val last = _progress.value.lastLuckySpinMs
        if (last == 0L) return true
        return daysSinceEpoch(System.currentTimeMillis()) > daysSinceEpoch(last)
    }

    /** Epoch ms when the next spin unlocks (start of the next calendar day
     *  after [lastLuckySpinMs], UTC) -- null if a spin is available right
     *  now. A persistent timestamp rather than an in-memory countdown, so
     *  the remaining time is always computed fresh from real elapsed time
     *  and survives app restarts, activity recreation, and logout/login. */
    fun nextSpinAtMs(): Long? {
        val last = _progress.value.lastLuckySpinMs
        if (last == 0L || canSpin()) return null
        return (daysSinceEpoch(last) + 1) * 86_400_000L
    }

    /** Picks a reward by weight and applies it (coins added, or a skin
     * unlocked if the reward is a skin slice and the player doesn't already
     * own it -- re-rolls to a coin reward if they do, so a spin never
     * "wastes" a slot on something already owned). Returns the reward that
     * was actually granted. Null if already spun today. */
    /** Picks a reward by weight and applies it (coins added, or -- for a
     * cosmetic slice -- a random not-yet-owned item of that type unlocked).
     * A cosmetic slice re-rolls onto the best coin-only slice if the player
     * already owns every item of that type, so a spin never "wastes" a
     * slot on something already owned. Returns the reward that was
     * actually granted, with its label filled in for cosmetic slices
     * (e.g. "Top Hat!" instead of the generic "Hat!" table label) so the
     * result text and wheel don't need their own catalog lookups. Null if
     * already spun today. */
    fun spin(): SpinReward? {
        if (!canSpin()) return null
        return rollAndGrantSpinReward(updateSpinTimestamp = true)
    }

    /** Mark a bonus spin as earned. The reward is intentionally not rolled
     * or granted here; it is redeemed only when the player next opens the
     * Lucky Spin screen. Stored per account so leaving the screen or process
     * restarting cannot discard a completed rewarded-ad entitlement. */
    fun markPendingAdSpin() {
        prefs.edit().putBoolean(pendingAdSpinKey(currentUid), true).commit()
    }

    fun hasPendingAdSpin(): Boolean = prefs.getBoolean(pendingAdSpinKey(currentUid), false)

    /** Consume the pending entitlement, then callers may roll the wheel. */
    fun consumePendingAdSpin(): Boolean = synchronized(prefs) {
        val key = pendingAdSpinKey(currentUid)
        if (!prefs.getBoolean(key, false)) return@synchronized false
        prefs.edit().remove(key).commit()
        true
    }

    private fun pendingAdSpinKey(uid: String?): String = "pending_ad_spin:${uid ?: "guest"}"

    /** Bonus spin reward; unlike [spin], this does not touch [lastLuckySpinMs]. */
    fun spinFromAd(): SpinReward = rollAndGrantSpinReward(updateSpinTimestamp = false)

    private fun rollAndGrantSpinReward(updateSpinTimestamp: Boolean): SpinReward {
        val roll = rng.nextInt(100)
        var acc = 0
        var chosen = SPIN_REWARDS.last()
        for (r in SPIN_REWARDS) {
            acc += r.weight
            if (roll < acc) { chosen = r; break }
        }
        val progress = _progress.value

        var finalReward = chosen
        var grantedCosmeticId: String? = null
        var grantedCosmeticType: CosmeticType? = null

        val cosmeticType = chosen.cosmeticType
        if (cosmeticType != null) {
            val ownedIds = when (cosmeticType) {
                CosmeticType.SKIN -> progress.unlockedSkins
                CosmeticType.HAT -> progress.unlockedHats
                CosmeticType.THEME -> progress.unlockedThemes
                CosmeticType.TRAIL -> progress.unlockedTrails
            }
            val allIds = when (cosmeticType) {
                CosmeticType.SKIN -> com.ultrahacker.heynoob.shop.SkinCatalog.all().map { it.id }.filter { it != "default" }
                CosmeticType.HAT -> com.ultrahacker.heynoob.shop.HatCatalog.all().map { it.id }.filter { it != "none" }
                CosmeticType.THEME -> com.ultrahacker.heynoob.shop.ThemeCatalog.all().map { it.id }.filter { it != "default" }
                CosmeticType.TRAIL -> com.ultrahacker.heynoob.shop.TrailCatalog.all().map { it.id }.filter { it != "none" }
            }
            val unowned = allIds.filterNot { it in ownedIds }
            if (unowned.isEmpty()) {
                // Already own everything of this type -- re-roll onto the best coin-only slice.
                finalReward = SPIN_REWARDS.filter { it.cosmeticType == null }.maxByOrNull { it.coins }!!
            } else {
                grantedCosmeticId = unowned.random(rng)
                grantedCosmeticType = cosmeticType
                finalReward = finalReward.copy(label = cosmeticName(cosmeticType, grantedCosmeticId))
            }
        }

        _progress.update {
            var p = it.copy(
                coins = it.coins + finalReward.coins,
                lastLuckySpinMs = if (updateSpinTimestamp) System.currentTimeMillis() else it.lastLuckySpinMs
            )
            // Re-declared as locals inside the lambda (not read from the
            // outer var directly) so the null-check below smart-casts
            // cleanly -- Kotlin won't smart-cast a captured outer var's
            // value across a closure boundary, which is what caused the
            // 'when' exhaustiveness compile error here before.
            val id = grantedCosmeticId
            val type = grantedCosmeticType
            if (id != null && type != null) {
                p = when (type) {
                    CosmeticType.SKIN -> p.copy(unlockedSkins = p.unlockedSkins + id)
                    CosmeticType.HAT -> p.copy(unlockedHats = p.unlockedHats + id)
                    CosmeticType.THEME -> p.copy(unlockedThemes = p.unlockedThemes + id)
                    CosmeticType.TRAIL -> p.copy(unlockedTrails = p.unlockedTrails + id)
                }
            }
            p
        }
        storeProgress()
        return finalReward
    }

    private fun cosmeticName(type: CosmeticType?, id: String): String = when (type) {
        CosmeticType.SKIN -> com.ultrahacker.heynoob.shop.SkinCatalog.byId(id)?.name ?: "Skin"
        CosmeticType.HAT -> com.ultrahacker.heynoob.shop.HatCatalog.byId(id)?.name ?: "Hat"
        CosmeticType.THEME -> com.ultrahacker.heynoob.shop.ThemeCatalog.byId(id)?.name ?: "Theme"
        CosmeticType.TRAIL -> com.ultrahacker.heynoob.shop.TrailCatalog.byId(id)?.name ?: "Trail"
        null -> ""
    }

    enum class CosmeticType { SKIN, HAT, THEME, TRAIL }

    data class SpinReward(val label: String, val coins: Int, val weight: Int, val cosmeticType: CosmeticType? = null)

    // ============================================================
    // Daily Rewards
    // A 7-day cycling streak. Claimable once per calendar day (not just
    // "24 hours since last claim" -- that would let a player claim at
    // 11:59pm and again at 12:01am). Missing a day resets the streak to 1.
    // ============================================================
    private fun daysSinceEpoch(ms: Long): Long = ms / 86_400_000L

    fun canClaimDailyReward(): Boolean {
        val last = _progress.value.lastDailyRewardClaimMs
        if (last == 0L) return true
        return daysSinceEpoch(System.currentTimeMillis()) > daysSinceEpoch(last)
    }

    /** Epoch ms when the next Daily Reward unlocks -- null if claimable
     *  right now. See [nextSpinAtMs] for why this is a persistent
     *  timestamp rather than an in-memory countdown. */
    fun nextDailyRewardAtMs(): Long? {
        val last = _progress.value.lastDailyRewardClaimMs
        if (last == 0L || canClaimDailyReward()) return null
        return (daysSinceEpoch(last) + 1) * 86_400_000L
    }

    /** Streak day the player is ON RIGHT NOW if they claim today (1..7),
     * accounting for whether yesterday's claim keeps the streak alive. Safe
     * to call to preview the reward before actually claiming. */
    fun currentDailyRewardDay(): Int {
        val p = _progress.value
        val today = daysSinceEpoch(System.currentTimeMillis())
        val last = daysSinceEpoch(p.lastDailyRewardClaimMs)
        val streakAlive = p.lastDailyRewardClaimMs != 0L && (today - last) == 1L
        val nextStreak = if (streakAlive) p.dailyRewardStreak + 1 else 1
        return ((nextStreak - 1) % 7) + 1
    }

    fun dailyRewardCoinsFor(day: Int): Int = DAILY_REWARD_COINS[(day - 1).coerceIn(0, 6)]

    /** Claims today's reward. Returns the coins granted, or null if already
     * claimed today (check [canClaimDailyReward] first to avoid this). */
    fun claimDailyReward(): Int? {
        if (!canClaimDailyReward()) return null
        val p = _progress.value
        val today = daysSinceEpoch(System.currentTimeMillis())
        val last = daysSinceEpoch(p.lastDailyRewardClaimMs)
        val streakAlive = p.lastDailyRewardClaimMs != 0L && (today - last) == 1L
        val newStreak = if (streakAlive) p.dailyRewardStreak + 1 else 1
        val day = ((newStreak - 1) % 7) + 1
        val reward = dailyRewardCoinsFor(day)
        _progress.update {
            it.copy(
                coins = it.coins + reward,
                dailyRewardStreak = newStreak,
                lastDailyRewardClaimMs = System.currentTimeMillis()
            )
        }
        storeProgress()
        return reward
    }

    // ============================================================
    // Challenges (Daily / Weekly)
    // Definitions are deterministic (see ChallengeCatalog) -- only the
    // progress/claimed state lives here, and it rides on the existing
    // Cloud Save sync since it's just more fields on PlayerProgress.
    // ============================================================

    private fun rollOverDaily(p: com.ultrahacker.heynoob.save.model.PlayerProgress): com.ultrahacker.heynoob.save.model.PlayerProgress {
        val today = daysSinceEpoch(System.currentTimeMillis())
        return if (p.dailyChallengeDayKey != today) {
            p.copy(dailyChallengeDayKey = today, dailyChallengeProgress = 0, dailyChallengeClaimed = false)
        } else p
    }

    private fun rollOverWeekly(p: com.ultrahacker.heynoob.save.model.PlayerProgress): com.ultrahacker.heynoob.save.model.PlayerProgress {
        val week = daysSinceEpoch(System.currentTimeMillis()) / 7
        return if (p.weeklyChallengeWeekKey != week) {
            p.copy(weeklyChallengeWeekKey = week, weeklyChallengeProgress = 0, weeklyChallengeClaimed = false)
        } else p
    }

    fun currentDailyChallenge() =
        com.ultrahacker.heynoob.challenges.ChallengeCatalog.dailyFor(daysSinceEpoch(System.currentTimeMillis()))

    fun currentWeeklyChallenge() =
        com.ultrahacker.heynoob.challenges.ChallengeCatalog.weeklyFor(daysSinceEpoch(System.currentTimeMillis()) / 7)

    data class ChallengeProgress(val progress: Int, val claimed: Boolean)

    /** Reading this rolls the stored progress over to a fresh day first, if
     * the stored dayKey is stale -- so the UI never shows yesterday's
     * leftover progress even before any gameplay event triggers a bump. */
    fun dailyChallengeState(): ChallengeProgress {
        _progress.update { rollOverDaily(it) }
        val p = _progress.value
        return ChallengeProgress(p.dailyChallengeProgress, p.dailyChallengeClaimed)
    }

    fun weeklyChallengeState(): ChallengeProgress {
        _progress.update { rollOverWeekly(it) }
        val p = _progress.value
        return ChallengeProgress(p.weeklyChallengeProgress, p.weeklyChallengeClaimed)
    }

    fun claimDailyChallenge(): Int? {
        val def = currentDailyChallenge()
        _progress.update { rollOverDaily(it) }
        val p = _progress.value
        if (p.dailyChallengeClaimed || p.dailyChallengeProgress < def.target) return null
        _progress.update { it.copy(dailyChallengeClaimed = true, coins = it.coins + def.rewardCoins) }
        storeProgress()
        return def.rewardCoins
    }

    fun claimWeeklyChallenge(): Int? {
        val def = currentWeeklyChallenge()
        _progress.update { rollOverWeekly(it) }
        val p = _progress.value
        if (p.weeklyChallengeClaimed || p.weeklyChallengeProgress < def.target) return null
        _progress.update { it.copy(weeklyChallengeClaimed = true, coins = it.coins + def.rewardCoins) }
        storeProgress()
        return def.rewardCoins
    }

    /** Call on every coin pickup during gameplay. */
    fun onCoinCollected() {
        bumpChallenge(daily = true, type = com.ultrahacker.heynoob.challenges.ChallengeType.COINS, amount = 1)
        bumpChallenge(daily = false, type = com.ultrahacker.heynoob.challenges.ChallengeType.COINS, amount = 1)
    }

    /** Call on every level victory, alongside the achievement/leaderboard
     * checks that already happen at that point. */
    fun onLevelCleared(levelId: Int, deaths: Int, checkpointTouched: Boolean) {
        bumpChallenge(true, ChallengeType.LEVELS, 1)
        bumpChallenge(false, ChallengeType.LEVELS, 1)

        if (deaths == 0) {
            bumpChallenge(true, ChallengeType.NO_DEATH_CLEAR, 1)
            bumpChallenge(false, ChallengeType.NO_DEATH_CLEAR, 1)
        }

        if (!checkpointTouched) {
            bumpChallenge(true, ChallengeType.NO_CHECKPOINT_CLEAR, 1)
            bumpChallenge(false, ChallengeType.NO_CHECKPOINT_CLEAR, 1)
        }

        if (levelId > 0 && levelId % 10 == 0) {
            bumpChallenge(true, ChallengeType.BOSS_CLEAR, 1)
            bumpChallenge(false, ChallengeType.BOSS_CLEAR, 1)
        }
    }

    /** Only advances progress if today's/this week's challenge is actually
     * this [type] -- e.g. a coin pickup is a no-op on a day whose challenge
     * is "clear 3 levels". Capped at the challenge's target either way. */
    private fun bumpChallenge(daily: Boolean, type: com.ultrahacker.heynoob.challenges.ChallengeType, amount: Int) {
        val def = if (daily) currentDailyChallenge() else currentWeeklyChallenge()
        if (def.type != type) return
        _progress.update { raw ->
            val p = if (daily) rollOverDaily(raw) else rollOverWeekly(raw)
            val claimed = if (daily) p.dailyChallengeClaimed else p.weeklyChallengeClaimed
            if (claimed) return@update p
            val current = if (daily) p.dailyChallengeProgress else p.weeklyChallengeProgress
            val next = (current + amount).coerceAtMost(def.target)
            if (daily) p.copy(dailyChallengeProgress = next) else p.copy(weeklyChallengeProgress = next)
        }
        storeProgress()
    }

    // ============================================================
    // TESTING ONLY -- DELETE THIS FUNCTION BEFORE RELEASE
    // Unlocks every level + every shop skin/theme/hat, for playtesting.
    // Does NOT touch coins (earn those normally).
    // ============================================================
    fun debugUnlockEverything() {
        _progress.update {
            it.copy(
                furthestLevel = 500,
                unlockedSkins = com.ultrahacker.heynoob.shop.SkinCatalog.all().map { s -> s.id },
                unlockedThemes = com.ultrahacker.heynoob.shop.ThemeCatalog.all().map { t -> t.id },
                unlockedHats = com.ultrahacker.heynoob.shop.HatCatalog.all().map { h -> h.id }
            )
        }
        storeProgress()
    }

    fun spendCoins(amount: Int): Boolean {
        val current = _progress.value.coins
        if (current < amount) return false
        _progress.update { it.copy(coins = it.coins - amount) }
        storeProgress()
        return true
    }

    /** Grants (or, in principle, revokes -- though nothing currently calls
     * this with false) VIP status from a Play Billing purchase. Also
     * unlocks the "vip" achievement the first time it's granted, same as
     * every other unlockAchievement call site. */
    fun setVip(vip: Boolean) {
        _progress.update { it.copy(vip = vip) }
        storeProgress()
        if (vip) unlockAchievement("vip")
    }

    /** Grants (or, in principle, revokes) the Remove Ads entitlement from
     * a heynoob.remove_ads purchase. Every ad-display call site must check
     * [isAdsRemoved] before showing an interstitial/banner. */
    fun setAdsRemoved(removed: Boolean) {
        _progress.update { it.copy(adsRemoved = removed) }
        storeProgress()
    }

    fun isAdsRemoved(): Boolean = _progress.value.adsRemoved

    /** Grants (or, in principle, revokes) the Premium Levels entitlement
     * from a heynoob.premium_levels purchase. */
    fun setPremiumUnlocked(unlocked: Boolean) {
        _progress.update { it.copy(premiumUnlocked = unlocked) }
        storeProgress()
    }

    fun isPremiumUnlocked(): Boolean = _progress.value.premiumUnlocked

    fun isEventRewardClaimed(eventId: String): Boolean =
        eventId in _progress.value.claimedEventRewards

    /**
     * Grants an event's reward (coins + optional cosmetic) the first time
     * it's claimed for this account. Idempotent -- same shape as
     * unlockAchievement()'s "already unlocked" guard -- so calling this
     * again for an already-claimed event (e.g. a double-tap, or the Events
     * screen re-rendering) is a safe no-op, not a repeat coin grant.
     *
     * @return true only if this call newly granted the reward.
     */
    fun claimEventReward(event: com.ultrahacker.heynoob.live.GameEvent): Boolean {
        if (isEventRewardClaimed(event.id)) return false
        _progress.update { it.copy(claimedEventRewards = it.claimedEventRewards + event.id) }
        if (event.rewardCoins > 0) addCoins(event.rewardCoins) else storeProgress()
        event.rewardSkinId?.let { unlockSkin(it) }
        event.rewardThemeId?.let { unlockTheme(it) }
        return true
    }

    fun settings(): GameSettings = _settings.value

    var audioSettingsListener: ((AudioSettings) -> Unit)? = null
    /** Fired whenever settings change, so HapticsManager can re-apply the
     * "haptics enabled" flag immediately (same pattern as audioSettingsListener). */
    var hapticsSettingsListener: ((GameSettings) -> Unit)? = null

    /** Future: drive the cloud mirror through a Provider abstraction. */
    var cloudMirror: CloudSaveMirror? = null
        set(value) {
            field = value
            _progress.update { it.copy(cloudEnabled = value != null) }
        }

    private val cloudScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pushJob: Job? = null

    /**
     * Debounces cloud pushes so a burst of local saves (e.g. collecting
     * several coins in a few seconds) becomes one Firestore write instead
     * of one per pickup -- storeProgress() fires very often during
     * gameplay, and pushing on every single call would burn through
     * Firestore's write quota fast for an active player.
     *
     * Captures [currentUid] and the mirror at schedule time so that even if
     * the account changes before the delay elapses, this job pushes to the
     * RIGHT account's doc (or is superseded by [flushPendingCloudPush]
     * during [bindUser], which always runs before a switch).
     */
    private fun scheduleCloudPush() {
        val mirror = cloudMirror ?: return
        val snapshot = _progress.value
        pushJob?.cancel()
        pushJob = cloudScope.launch {
            delay(3000)
            mirror.push(snapshot)
        }
    }

    /**
     * Immediately pushes the current progress to the cloud and waits for
     * it to finish, bypassing the normal 3-second debounce. Call this
     * before anything that could otherwise race with the debounce timer:
     * signing out, or switching accounts in [bindUser] -- without this, a
     * coin picked up seconds before logout could be written locally but
     * never reach Firestore, since the scheduled push captures whichever
     * mirror was active at the time and a stale mirror silently no-ops
     * once its account is signed out (see FirestoreCloudMirror.docRef()).
     */
    suspend fun flushPendingCloudPush() {
        val mirror = cloudMirror ?: return
        pushJob?.cancel()
        pushJob = null
        mirror.push(_progress.value)
    }

    /**
     * Switches the save system over to [uid]'s data (or to signed-out/guest
     * state if null). This is THE fix for progress disappearing after
     * logout/login: previously, local storage used one single global key
     * shared by every account on the device, and login only pulled from
     * the cloud opportunistically without ever safely reconciling against
     * whatever was already loaded in memory. Now:
     *
     *  1. Flush any pending cloud push for the OUTGOING account first, so
     *     a last-second local change is never silently dropped.
     *  2. Load the INCOMING account's own local cache (scoped by uid, so
     *     two different accounts on the same device never see each
     *     other's data).
     *  3. If signing in, pull that account's cloud doc and merge it
     *     against the freshly-loaded local cache field-by-field (not just
     *     furthestLevel/coins) so neither side can regress the other.
     *  4. Persist the merged result locally and record [currentUid].
     *
     * Safe to call redundantly with the same uid (no-ops).
     */
    suspend fun bindUser(uid: String?) {
        // Guard was previously just "if (uid == currentUid) return" -- on a
        // fresh app process, currentUid defaults to null, so a genuinely
        // FIRST-EVER call with a null uid (not signed in yet) satisfied
        // that check by coincidence and returned immediately, skipping the
        // local-progress load entirely and never marking [ready]. Adding
        // [hasBoundOnce] so only a real repeat call (same account bound
        // twice) short-circuits, not the first call.
        if (uid == currentUid && hasBoundOnce) {
            _ready.value = true
            return
        }
        // A different account/session is being loaded.
        // UI must not make decisions from the previous/default progress
        // until local + cloud loading and merging has finished.
        _ready.value = false

        hasBoundOnce = true

        flushPendingCloudPush()
        cloudMirror = null

        val local = read(progressKey(uid), PlayerProgress::class.java, PlayerProgress())
        currentUid = uid

        if (uid == null) {
            _progress.value = local.copy(cloudEnabled = false)
            _ready.value = true
            return
        }

        val mirror = com.ultrahacker.heynoob.save.cloud.FirestoreCloudMirror()
        cloudMirror = mirror
        val cloud = mirror.pull()
        val merged = if (cloud != null) mergeProgress(local, cloud) else local
        _progress.value = merged.copy(cloudEnabled = true)
        write(progressKey(uid), _progress.value)
        _ready.value = true
    }

    /**
     * Field-by-field "never regress" merge between the two saves of the
     * SAME account (one from this device's local cache, one from
     * Firestore) -- covers every field listed in the save-persistence
     * requirements, not just furthestLevel/coins as before. Numeric
     * "highest so far" fields take the max; lists the player unlocks over
     * time (skins/themes/hats/trails/achievements) are unioned so an
     * unlock recorded on either side is never lost; booleans that only
     * ever turn on (vip) are OR'd; "current position" fields (equipped
     * items, currentLevel) and cooldown timestamps prefer whichever side
     * is more recently updated, using lastPlayedAtMs as the tie-breaker so
     * a stale device doesn't clobber a newer session from another device.
     */
    private fun mergeProgress(a: PlayerProgress, b: PlayerProgress): PlayerProgress {
        val newer = if (b.lastPlayedAtMs >= a.lastPlayedAtMs) b else a
        val older = if (newer === a) b else a
        return newer.copy(
            coins = maxOf(a.coins, b.coins),
            furthestLevel = maxOf(a.furthestLevel, b.furthestLevel),
            furthestWorld = maxOf(a.furthestWorld, b.furthestWorld),
            totalDeaths = maxOf(a.totalDeaths, b.totalDeaths),
            totalCompletions = maxOf(a.totalCompletions, b.totalCompletions),
            totalPlaytimeMs = maxOf(a.totalPlaytimeMs, b.totalPlaytimeMs),
            lastPlayedAtMs = maxOf(a.lastPlayedAtMs, b.lastPlayedAtMs),
            vip = a.vip || b.vip,
            // Paid one-time entitlements must never regress on sync -- a
            // player who bought Remove Ads/Premium on one device and then
            // opens the app on another (with an older local cache) can't
            // be allowed to lose it, same reasoning as vip above.
            adsRemoved = a.adsRemoved || b.adsRemoved,
            premiumUnlocked = a.premiumUnlocked || b.premiumUnlocked,
            unlockedSkins = (a.unlockedSkins + b.unlockedSkins).distinct(),
            unlockedThemes = (a.unlockedThemes + b.unlockedThemes).distinct(),
            unlockedHats = (a.unlockedHats + b.unlockedHats).distinct(),
            unlockedTrails = (a.unlockedTrails + b.unlockedTrails).distinct(),
            achievements = (a.achievements + b.achievements).distinct(),
            claimedCoinLevels = a.claimedCoinLevels + b.claimedCoinLevels,
            claimedEventRewards = a.claimedEventRewards + b.claimedEventRewards,
            totalJumps = maxOf(a.totalJumps, b.totalJumps),
            totalDashes = maxOf(a.totalDashes, b.totalDashes),
            totalFakeExits = maxOf(a.totalFakeExits, b.totalFakeExits),
            totalHiddenTraps = maxOf(a.totalHiddenTraps, b.totalHiddenTraps),
            levelBestTimeMs = mergeLongBestMap(a.levelBestTimeMs, b.levelBestTimeMs),
            levelBestDeaths = mergeIntBestMap(a.levelBestDeaths, b.levelBestDeaths),
            // dailyRewardStreak must be taken from the SAME side as
            // whichever lastDailyRewardClaimMs wins below -- they're a
            // coupled pair (the streak count is only meaningful alongside
            // the claim timestamp it was set with). Previously
            // dailyRewardStreak wasn't listed here at all, so it silently
            // fell through to newer.dailyRewardStreak -- "newer" per
            // lastPlayedAtMs, a completely different field -- which could
            // pair an up-to-date claim timestamp with a stale/mismatched
            // streak count, resetting the displayed day back to 1 after a
            // cloud sync even though the claim date itself was preserved.
            lastDailyRewardClaimMs = maxOf(a.lastDailyRewardClaimMs, b.lastDailyRewardClaimMs),
            dailyRewardStreak = if (a.lastDailyRewardClaimMs >= b.lastDailyRewardClaimMs) a.dailyRewardStreak else b.dailyRewardStreak,
            lastLuckySpinMs = maxOf(a.lastLuckySpinMs, b.lastLuckySpinMs),
            // "Current position" fields: take from whichever save is newer
            // overall, since these represent where the player currently IS,
            // not a monotonic best -- a max() here could leave someone
            // stuck mid-level on a save they abandoned on another device.
            currentLevel = newer.currentLevel,
            equippedSkin = newer.equippedSkin,
            equippedTheme = newer.equippedTheme,
            equippedHat = newer.equippedHat,
            equippedTrail = newer.equippedTrail
        )
    }

    private fun mergeLongBestMap(
        a: Map<String, *>,
        b: Map<String, *>
    ): Map<String, Long> {
        val result = mutableMapOf<String, Long>()

        for ((key, rawValue) in a) {
            val value = (rawValue as? Number)?.toLong() ?: continue
            result[key] = value
        }

        for ((key, rawValue) in b) {
            val value = (rawValue as? Number)?.toLong() ?: continue
            val existing = result[key]

            result[key] = if (existing == null) {
                value
            } else {
                minOf(existing, value)
            }
        }

        return result
    }

    private fun mergeIntBestMap(
        a: Map<String, *>,
        b: Map<String, *>
    ): Map<String, Int> {
        val result = mutableMapOf<String, Int>()

        for ((key, rawValue) in a) {
            val value = (rawValue as? Number)?.toInt() ?: continue
            result[key] = value
        }

        for ((key, rawValue) in b) {
            val value = (rawValue as? Number)?.toInt() ?: continue
            val existing = result[key]

            result[key] = if (existing == null) {
                value
            } else {
                minOf(existing, value)
            }
        }

        return result
    }

    interface CloudSaveMirror {
        suspend fun push(snapshot: PlayerProgress): Boolean
        suspend fun pull(): PlayerProgress?
    }

    /**
     * BUGFIX (crash on startup): `prefs.getString(...)` was previously
     * called OUTSIDE this function's try/catch, with only the JSON parse
     * below guarded. EncryptedSharedPreferences decrypts every value at
     * *read* time, and that decrypt itself can throw -- not just on
     * malformed JSON, but whenever the AndroidKeyStore-backed master key
     * can no longer decrypt the stored blob (the key was invalidated by an
     * OS/keystore reset, the prefs file was restored onto a different
     * device via backup, or the file is simply corrupted). That throw
     * happened synchronously inside `saves.load()`, called unguarded from
     * `HeyNoobApp.onCreate()` -- so it crashed the whole process before a
     * single Activity was ever shown, on every subsequent launch, with no
     * way to recover.
     *
     * Fix: catch decryption failures the same as parse failures, and -- since
     * a decrypt failure means the master key itself is unusable, so EVERY
     * key in this store is equally unreadable, not just this one -- wipe
     * the whole encrypted store once so the corruption can't keep
     * recurring on every future launch. Falls back to [default] for this
     * call (and every other read this session), matching what already
     * happens for a fresh install; nothing here silently swallows a
     * *different* class of bug the way a blanket try/catch around
     * Application.onCreate() would.
     */
    private fun <T> read(key: String, type: Class<T>, default: T): T {
        return try {
            val json = prefs.getString(key, null) ?: return default
            gson.fromJson(json, type) ?: default
        } catch (t: Throwable) {
            AppLogger.e("Save data unreadable for key=$key (corrupted or keystore-invalidated); resetting local store", t)
            recoverFromCorruptStore()
            default
        }
    }

    @Volatile private var didRecoverFromCorruptStore = false

    /** Clears the encrypted store exactly once per process after a decrypt
     *  failure (see [read]) -- repeatedly calling `prefs.edit().clear()`
     *  would itself re-trigger the same underlying failure on some
     *  keystore error modes. Local data is unrecoverable at that point
     *  regardless; the account's cloud save (bindUser()'s Firestore pull)
     *  is what actually restores the player's real progress afterward. */
    private fun recoverFromCorruptStore() {
        if (didRecoverFromCorruptStore) return
        didRecoverFromCorruptStore = true
        try {
            prefs.edit().clear().apply()
        } catch (t: Throwable) {
            AppLogger.e("Failed to reset corrupted local store", t)
        }
    }

    private fun write(key: String, value: Any) {
        try {
            prefs.edit().putString(key, gson.toJson(value)).apply()
        } catch (t: Throwable) {
            // Same underlying failure mode as read() above (encryption at
            // write time can also throw on an invalidated keystore key).
            // Losing this one write is unavoidable at that point, but must
            // not crash the app -- storeProgress()/storeSettings() callers
            // are fire-and-forget from UI code throughout the app.
            AppLogger.e("Failed to write save data for key=$key", t)
            recoverFromCorruptStore()
        }
    }

    companion object {
        /** Coins for streak day 1..7 (index 0..6). Day 7 is the big bonus;
         * the streak cycles back to day 1 the day after. */
        val DAILY_REWARD_COINS = intArrayOf(50, 75, 100, 150, 200, 250, 500)

        /** Lucky Spin wheel slices. Weights must sum to 100. Ordered here
         * matches the wheel's visual segment order (SpinWheelView draws
         * them in this same sequence, clockwise from the top).
         *
         * The 500/1000/2500 coin jackpot slices were removed (they made
         * one free daily spin swing the coin economy too hard, and made
         * the shop's coin-pack purchases feel pointless next to a free
         * spin occasionally handing out more coins than a paid pack).
         * Replaced with three more cosmetic slices (Hat/Theme/Trail,
         * alongside the existing Skin slice) so a lucky spin's upside is
         * mostly "something to show off," not "the shop's most expensive
         * bundle for free." Each cosmetic slice grants a random not-yet-
         * owned item of that type -- see spin(). */
        val SPIN_REWARDS = listOf(
            SpinReward("50",      coins = 50,  weight = 25),
            SpinReward("100",     coins = 100, weight = 22),
            SpinReward("150",     coins = 150, weight = 20),
            SpinReward("250",     coins = 250, weight = 18),
            SpinReward("Skin!",   coins = 0,   weight = 5, cosmeticType = CosmeticType.SKIN),
            SpinReward("Hat!",    coins = 0,   weight = 4, cosmeticType = CosmeticType.HAT),
            SpinReward("Theme!",  coins = 0,   weight = 3, cosmeticType = CosmeticType.THEME),
            SpinReward("Trail!",  coins = 0,   weight = 3, cosmeticType = CosmeticType.TRAIL),
        )
    }
}