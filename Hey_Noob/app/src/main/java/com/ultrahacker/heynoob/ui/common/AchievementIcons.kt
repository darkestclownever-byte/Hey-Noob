package com.ultrahacker.heynoob.ui.common

import com.ultrahacker.heynoob.R

/**
 * Icon + color-chip mapping for achievement cards, keyed by the existing
 * AchievementInfo.id (see AchievementCatalog). Purely a visual choice per
 * existing id -- does not add, remove, or rename any achievement.
 */
object AchievementIcons {
    data class Style(val icon: Int, val color: Int)

    private val byId = mapOf(
        "first_blood" to Style(R.drawable.ic_skull, R.color.stat_skull),
        "ten_deaths" to Style(R.drawable.ic_skull, R.color.stat_skull),
        "no_checkpoint" to Style(R.drawable.ic_flag, R.color.brand_secondary),
        "fake_out" to Style(R.drawable.ic_exit, R.color.stat_exit),
        "speed_50" to Style(R.drawable.ic_dash, R.color.stat_globe),
        "world_one" to Style(R.drawable.ic_globe, R.color.brand_primary),
        "world_five" to Style(R.drawable.ic_globe, R.color.stat_dash),
        "all_coins" to Style(R.drawable.ic_coin, R.color.stat_coin),
        "dash_master" to Style(R.drawable.ic_dash, R.color.stat_dash),
        "survivor" to Style(R.drawable.ic_check, R.color.stat_globe),
        "explorer" to Style(R.drawable.ic_trap, R.color.stat_trap),
        "vip" to Style(R.drawable.ic_star, R.color.brand_secondary)
    )

    private val fallback = Style(R.drawable.ic_star, R.color.brand_secondary)

    fun forId(id: String): Style = byId[id] ?: fallback
}
