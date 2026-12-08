package com.ultrahacker.heynoob.live

/**
 * Future live-ops surface. These interfaces are intentionally thin so features
 * (leaderboards, daily rewards, events, battle pass, seasonal content) can be
 * added without touching gameplay code. The backend is authoritative for all of
 * them; clients only render and submit.
 */

interface Leaderboard {
    suspend fun submit(levelId: Int, timeMs: Long, deaths: Int): Boolean
    suspend fun top(levelId: Int, limit: Int = 100): List<LeaderboardEntry>
}

data class LeaderboardEntry(val rank: Int, val name: String, val timeMs: Long, val deaths: Int)

interface DailyRewards {
    suspend fun claimToday(): RewardResult
    suspend fun streak(): Int
}

data class RewardResult(val granted: Boolean, val coins: Int, val skinId: String?)

interface DailyChallenge {
    /** Deterministic level id/seed for a given date (YYYYMMDD). */
    fun challengeSeed(dateYyyyymmdd: Int): Long
    suspend fun submitResult(dateYyyymmdd: Int, timeMs: Long, deaths: Int): Boolean
}

interface BattlePass {
    suspend fun currentSeason(): Int
    suspend fun tier(): Int
    suspend fun addXp(amount: Int): Int
    suspend fun isPremium(): Boolean
}

interface EventsFeed {
    suspend fun activeEvents(): List<GameEvent>
}

/**
 * @param rewardCoins Coins granted the first time a signed-in player claims
 *   this event via SaveSystem.claimEventReward -- 0 means no coin reward.
 * @param rewardSkinId / rewardThemeId Optional cosmetic unlocked on claim,
 *   by id (see SkinCatalog) -- null means none.
 */
data class GameEvent(
    val id: String,
    val title: String,
    val startMs: Long,
    val endMs: Long,
    val kind: String,
    val description: String = "",
    val rewardCoins: Int = 0,
    val rewardSkinId: String? = null,
    val rewardThemeId: String? = null
)

/** Default no-op registry so the app runs without any live backend. */
object LiveOps {
    var leaderboard: Leaderboard? = null
    var dailyRewards: DailyRewards? = null
    var dailyChallenge: DailyChallenge? = null
    var battlePass: BattlePass? = null
    var events: EventsFeed? = null
}