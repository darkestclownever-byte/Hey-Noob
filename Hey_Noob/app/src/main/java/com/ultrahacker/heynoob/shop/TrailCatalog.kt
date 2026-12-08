package com.ultrahacker.heynoob.shop


/**
 * Public trail catalog for the shop screen. Trails are a cosmetic motion
 * effect left behind the player while running/jumping. Unlock state is
 * authoritative in [com.ultrahacker.heynoob.save.SaveSystem]; this object is
 * only the display + pricing catalog -- same pattern as SkinCatalog,
 * ThemeCatalog, and HatCatalog.
 */
data class TrailInfo(
    val id: String,
    val name: String,
    val description: String,
    val priceCoins: Int,
    val rarity: Rarity,
    val unlocked: Boolean = false,
    val equipped: Boolean = false
)

object TrailCatalog {

    private val defs = listOf(
        TrailInfo("none", "No Trail", "Just you. No flair.", 0, Rarity.DEFAULT),
        TrailInfo("dust", "Dust Puff", "A little cloud with every step.", 2000, Rarity.COMMON),
        TrailInfo("sparkle", "Sparkle", "Faint glitter, fades fast.", 3000, Rarity.COMMON),
        TrailInfo("bubbles", "Bubbles", "Floats up behind you. Doesn't mean anything.", 3500, Rarity.COMMON),
        TrailInfo("flame", "Flame Trail", "Looks fast. You are not faster.", 6000, Rarity.RARE),
        TrailInfo("frost", "Frost Trail", "Cold, crisp, purely cosmetic.", 6500, Rarity.RARE),
        TrailInfo("static", "Static", "Crackles like it's glitching. It's fine.", 9000, Rarity.EPIC),
        TrailInfo("void", "Void Rift", "A little tear in the world follows you.", 13000, Rarity.EPIC),
        TrailInfo("rainbow", "Rainbow Comet", "For those who cleared World 10 in style.", 20000, Rarity.LEGENDARY),
        TrailInfo("architect_ink", "Architect's Ink", "Leaves the same ink the traps are drawn in.", 25000, Rarity.LEGENDARY)
    )

    fun all(): List<TrailInfo> = defs

    fun withState(unlockedIds: Set<String>, equippedId: String): List<TrailInfo> =
        defs.map { it.copy(unlocked = it.id == "none" || it.id in unlockedIds, equipped = it.id == equippedId) }

    fun byId(id: String): TrailInfo? = defs.firstOrNull { it.id == id }
}
