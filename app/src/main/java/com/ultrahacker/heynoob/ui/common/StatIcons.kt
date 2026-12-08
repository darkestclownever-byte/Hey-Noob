package com.ultrahacker.heynoob.ui.common

import com.ultrahacker.heynoob.R

/**
 * Icon + color-chip mapping for the redesigned stat rows (Profile + Stats
 * screens share the exact same 9 metrics, so the mapping lives here once).
 * Purely visual -- does not change which stats are shown or their values.
 */
object StatIcons {
    data class Style(val icon: Int, val color: Int)

    private val byLabel = mapOf(
        "Levels completed" to Style(R.drawable.ic_flag, R.color.stat_flag),
        "Total deaths" to Style(R.drawable.ic_skull, R.color.stat_skull),
        "Coins collected" to Style(R.drawable.ic_coin, R.color.stat_coin),
        "Furthest world" to Style(R.drawable.ic_globe, R.color.stat_globe),
        "Play time" to Style(R.drawable.ic_clock, R.color.stat_clock),
        "Total jumps" to Style(R.drawable.ic_arrow_up, R.color.stat_jump),
        "Total dashes" to Style(R.drawable.ic_dash, R.color.stat_dash),
        "Fake exits triggered" to Style(R.drawable.ic_exit, R.color.stat_exit),
        "Hidden traps sprung" to Style(R.drawable.ic_trap, R.color.stat_trap)
    )

    private val fallback = Style(R.drawable.ic_stats, R.color.brand_secondary)

    fun forLabel(label: String): Style = byLabel[label] ?: fallback
}
