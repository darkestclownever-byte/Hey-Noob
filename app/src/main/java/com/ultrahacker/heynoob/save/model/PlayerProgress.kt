package com.ultrahacker.heynoob.save.model

data class PlayerProgress(
    val currentLevel: Int = 0,
    val furthestLevel: Int = 0,
    val furthestWorld: Int = 1,
    val coins: Int = 0,
    val totalDeaths: Int = 0,
    val totalCompletions: Int = 0,
    val totalPlaytimeMs: Long = 0,
    val lastPlayedAtMs: Long = 0L,
    val unlockedSkins: List<String> = emptyList(),
    val equippedSkin: String = "default",
    val unlockedThemes: List<String> = emptyList(),
    val equippedTheme: String = "default",
    val unlockedHats: List<String> = emptyList(),
    val equippedHat: String = "none",
    val unlockedTrails: List<String> = emptyList(),
    val equippedTrail: String = "none",
    val achievements: List<String> = emptyList(),
    val vip: Boolean = false,
    /** Timestamp when Play Billing last confirmed the VIP entitlement state. */
    val vipEntitlementUpdatedAtMs: Long = 0L,
    /** One-time entitlement from the heynoob.remove_ads purchase. Once true,
     *  no interstitial/banner ad should be shown anywhere in the app for
     *  this account -- checked at every ad-display call site, not just
     *  granted and forgotten. */
    val adsRemoved: Boolean = false,
    /** One-time entitlement from the heynoob.premium_levels purchase. */
    val premiumUnlocked: Boolean = false,
    val cloudEnabled: Boolean = false,
    val lastDailyRewardClaimMs: Long = 0L,
    val dailyRewardStreak: Int = 0,
    val lastLuckySpinMs: Long = 0L,
    /** Per-level personal bests, keyed by level id as a string (Gson map
     * keys must be strings). Drives whether a level completion is worth
     * pushing to the Fastest Completion / Lowest Death Count leaderboards --
     * only new personal bests get submitted, not every attempt. */
    val levelBestTimeMs: Map<String, Long> = emptyMap(),
    val levelBestDeaths: Map<String, Int> = emptyMap(),
    /** Daily/weekly challenge state. dayKey/weekKey record which day/week
     * the stored progress belongs to; SaveSystem rolls progress/claimed
     * back to 0/false automatically once the key no longer matches today. */
    val dailyChallengeDayKey: Long = 0L,
    val dailyChallengeProgress: Int = 0,
    val dailyChallengeClaimed: Boolean = false,
    val weeklyChallengeWeekKey: Long = 0L,
    val weeklyChallengeProgress: Int = 0,
    val weeklyChallengeClaimed: Boolean = false,
    /** Level ids whose coin pickups have already paid out real currency at
     *  least once. Coin pickups are granted live, per-pickup, during play
     *  (see GameActivity's GameEngine.onCoin) rather than batched at level
     *  end, so this is what stops a player from replaying an already-
     *  played level to farm the same coins over and over -- once a level
     *  id is in this set, future coin pickups in that level still show
     *  their sound/particle feedback but no longer add to saves.coins. */
    val claimedCoinLevels: Set<Int> = emptySet(),
    /** Lifetime jump/dash/fake-exit/hidden-trap totals shown on Profile
     *  and Stats. These used to be read live from NativeStats.snapshot()
     *  (native engine in-process counters) directly in those screens --
     *  which reset to 0 every time the app process restarts, since
     *  nothing ever copied them into persisted save data. Always showed 0
     *  unless you happened to check Stats/Profile in the same process as
     *  an active or very recent play session. GameActivity now folds the
     *  native counters' delta into these fields on every level exit (see
     *  SaveSystem.addSessionStats), same lock-in point as the coin claim
     *  above, so these are real historical totals. */
    val totalJumps: Long = 0,
    val totalDashes: Long = 0,
    val totalFakeExits: Long = 0,
    val totalHiddenTraps: Long = 0,
    /** Ids of seasonal/limited-time events (see live/FirestoreEventsFeed)
     *  whose reward has already been claimed -- stops a player re-claiming
     *  the same event's coins/cosmetic every time they revisit the Events
     *  screen while it's still running. */
    val claimedEventRewards: Set<String> = emptySet()
)