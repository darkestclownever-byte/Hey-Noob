package com.ultrahacker.heynoob.shop


/**
 * Public skin catalog for the shop screen. Unlock state is authoritative in
 * [com.ultrahacker.heynoob.save.SaveSystem]; this object is only the display
 * + pricing catalog, same pattern as AchievementCatalog.
 *
 * Prices are in soft currency (coins earned in-game). Real-money products
 * (coin packs, VIP, remove ads) are a separate catalog driven by
 * [com.ultrahacker.heynoob.billing.BillingManager] -- see ShopActivity.
 */
data class SkinInfo(
    val id: String,
    val name: String,
    val description: String,
    val priceCoins: Int,
    val rarity: Rarity,
    val unlocked: Boolean = false,
    val equipped: Boolean = false
)

enum class Rarity { DEFAULT, COMMON, RARE, EPIC, LEGENDARY }

object SkinCatalog {

    private val defs = listOf(
        SkinInfo("default", "Classic Noob", "The one you started with.", 0, Rarity.DEFAULT),
        SkinInfo("cardboard_box", "Cardboard Box", "Peak disguise technology.", 2000, Rarity.COMMON),
        SkinInfo("traffic_cone", "Traffic Cone", "Announces every fall in advance.", 2500, Rarity.COMMON),
        SkinInfo("rubber_duck", "Rubber Duck", "Squeaks on every death.", 3000, Rarity.COMMON),
        SkinInfo("ghost", "Ghost", "You've died enough times to earn this.", 5000, Rarity.RARE),
        SkinInfo("golden_noob", "Golden Noob", "Shiny. Doesn't help you jump better.", 7500, Rarity.RARE),
        SkinInfo("glitch", "Glitch", "Looks like a rendering bug. Isn't.", 9000, Rarity.EPIC),
        SkinInfo("troll_face", "The Troll", "Wear the face doing this to you.", 12000, Rarity.EPIC),
        SkinInfo("noob_prime", "Noob Prime", "For those who cleared World 10.", 20000, Rarity.LEGENDARY),
        SkinInfo("architect", "The Architect", "You built the traps. Now wear them.", 25000, Rarity.LEGENDARY)
    )

    fun all(): List<SkinInfo> = defs

    fun withState(unlockedIds: Set<String>, equippedId: String): List<SkinInfo> =
        defs.map { it.copy(unlocked = it.id == "default" || it.id in unlockedIds, equipped = it.id == equippedId) }

    fun byId(id: String): SkinInfo? = defs.firstOrNull { it.id == id }
}
