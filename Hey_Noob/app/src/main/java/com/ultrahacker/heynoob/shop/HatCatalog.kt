package com.ultrahacker.heynoob.shop


/**
 * Public hat (head accessory) catalog for the shop screen. Same pattern as
 * SkinCatalog/ThemeCatalog -- unlock state is authoritative in SaveSystem,
 * this object is only the display + pricing catalog. Hats layer on top of
 * whichever skin is equipped -- purely cosmetic, no gameplay effect.
 */
data class HatInfo(
    val id: String,
    val name: String,
    val description: String,
    val priceCoins: Int,
    val rarity: Rarity,
    val unlocked: Boolean = false,
    val equipped: Boolean = false
)

object HatCatalog {

    private val defs = listOf(
        HatInfo("none", "No Hat", "Bare-headed and proud.", 0, Rarity.DEFAULT),
        HatInfo("party_hat", "Party Hat", "It's someone's birthday. Probably not yours.", 1500, Rarity.COMMON),
        HatInfo("bandana", "Bandana", "Peak disguise, tier two.", 1500, Rarity.COMMON),
        HatInfo("headphones", "Headphones", "Can't hear the traps coming.", 2000, Rarity.COMMON),
        HatInfo("top_hat", "Top Hat", "Dapper. Doesn't help with jumps.", 3500, Rarity.RARE),
        HatInfo("wizard_hat", "Wizard Hat", "Grants zero magical abilities.", 5000, Rarity.RARE),
        HatInfo("flower_crown", "Flower Crown", "Wholesome. The spikes disagree.", 6000, Rarity.RARE),
        HatInfo("crown", "Crown", "You are, in fact, not royalty.", 10000, Rarity.EPIC),
        HatInfo("halo", "Halo", "Ironic, given the hidden traps.", 15000, Rarity.EPIC),
        HatInfo("devil_horns", "Devil Horns", "Finally, accurate.", 20000, Rarity.LEGENDARY)
    )

    fun all(): List<HatInfo> = defs

    fun withState(unlockedIds: Set<String>, equippedId: String): List<HatInfo> =
        defs.map { it.copy(unlocked = it.id == "none" || it.id in unlockedIds, equipped = it.id == equippedId) }

    fun byId(id: String): HatInfo? = defs.firstOrNull { it.id == id }
}
