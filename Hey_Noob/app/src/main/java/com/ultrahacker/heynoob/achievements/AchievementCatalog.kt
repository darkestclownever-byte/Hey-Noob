package com.ultrahacker.heynoob.achievements

/**
 * Public achievement info for the UI. Mirrors the native catalog in
 * `hn_achievements.c`; the two are kept in sync by id.
 *
 * Unlocked state is authoritative on the backend + native engine; this object
 * is only for display and can be refreshed via [withUnlocked].
 */
data class AchievementInfo(
    val id: String,
    val name: String,
    val description: String,
    val points: Int,
    val hidden: Boolean,
    val unlocked: Boolean = false
)

object AchievementCatalog {

    private val defs = listOf(
        AchievementInfo("first_blood", "First Death", "Die for the first time.", 5, false),
        AchievementInfo("ten_deaths", "Stubborn", "Die 10 times in one level.", 10, true),
        AchievementInfo("no_checkpoint", "Trust Fall", "Clear a level without a checkpoint.", 20, false),
        AchievementInfo("fake_out", "Tricked", "Touch a fake exit.", 10, true),
        AchievementInfo("speed_50", "Quick Feet", "Clear level 50 under par time.", 25, false),
        AchievementInfo("world_one", "World 1 Cleared", "Complete all World 1 levels.", 30, false),
        AchievementInfo("world_five", "World 5 Cleared", "Complete all World 5 levels.", 50, false),
        AchievementInfo("all_coins", "Coin Hoarder", "Collect all coins in a level.", 15, true),
        AchievementInfo("dash_master", "Dash Master", "Dash 100 times total.", 20, false),
        AchievementInfo("survivor", "Survivor", "Clear a level on first attempt.", 40, true),
        AchievementInfo("explorer", "Explorer", "Find 10 hidden traps.", 25, true),
        AchievementInfo("vip", "VIP", "Unlock the VIP membership.", 0, true)
    )

    fun all(): List<AchievementInfo> = defs

    fun withUnlocked(unlockedIds: Set<String>): List<AchievementInfo> =
        defs.map { it.copy(unlocked = it.id in unlockedIds) }

    fun byId(id: String): AchievementInfo? = defs.firstOrNull { it.id == id }
}