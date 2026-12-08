package com.ultrahacker.heynoob.shop

/**
 * Public environment-theme catalog for the shop screen. Same pattern as
 * SkinCatalog -- unlock state is authoritative in SaveSystem, this object is
 * only the display + pricing catalog. Themes are purely a cosmetic recolor
 * of the background gradient (see hn_render.c's clear_gradient()); they
 * don't change level layout, difficulty, or the world/story theme names
 * used by the level generator.
 */
data class ThemeInfo(
    val id: String,
    val name: String,
    val description: String,
    val priceCoins: Int,
    val rarity: Rarity,
    val unlocked: Boolean = false,
    val equipped: Boolean = false
)

object ThemeCatalog {

    private val defs = listOf(
        ThemeInfo("default", "Midnight", "The one you started with.", 0, Rarity.DEFAULT),
        ThemeInfo("neon_dusk", "Neon Dusk", "Purple haze, questionable choices.", 2000, Rarity.COMMON),
        ThemeInfo("frostbite", "Frostbite", "Cold. The traps don't care.", 2500, Rarity.COMMON),
        ThemeInfo("toxic_waste", "Toxic Waste", "Don't ask what's in the fog.", 3000, Rarity.COMMON),
        ThemeInfo("blood_moon", "Blood Moon", "Nothing bad has ever happened under a blood moon.", 5000, Rarity.RARE),
        ThemeInfo("golden_hour", "Golden Hour", "Prettiest lighting for your worst runs.", 7500, Rarity.RARE),
        ThemeInfo("deep_space", "Deep Space", "No one can hear you rage-quit.", 9000, Rarity.EPIC),
        ThemeInfo("retro_wave", "Retro Wave", "Synthwave sunset, timeless disappointment.", 12000, Rarity.EPIC),
        ThemeInfo("volcanic", "Volcanic", "For those who cleared World 10 and want everyone to know.", 20000, Rarity.LEGENDARY),
        ThemeInfo("void", "The Void", "Built the traps, wore the skin, now live in nothing.", 25000, Rarity.LEGENDARY)
    )

    fun all(): List<ThemeInfo> = defs

    fun withState(unlockedIds: Set<String>, equippedId: String): List<ThemeInfo> =
        defs.map { it.copy(unlocked = it.id == "default" || it.id in unlockedIds, equipped = it.id == equippedId) }

    fun byId(id: String): ThemeInfo? = defs.firstOrNull { it.id == id }
}
