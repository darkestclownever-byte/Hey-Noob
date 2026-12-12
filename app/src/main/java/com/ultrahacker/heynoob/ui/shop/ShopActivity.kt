package com.ultrahacker.heynoob.ui.shop

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.core.view.isVisible
import com.google.android.material.tabs.TabLayout
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.billing.BillingState
import com.ultrahacker.heynoob.ads.RewardClaimDialog
import com.ultrahacker.heynoob.databinding.ActivityShopBinding
import com.ultrahacker.heynoob.shop.HatCatalog
import com.ultrahacker.heynoob.shop.HatInfo
import com.ultrahacker.heynoob.shop.SkinCatalog
import com.ultrahacker.heynoob.shop.SkinInfo
import com.ultrahacker.heynoob.shop.ThemeCatalog
import com.ultrahacker.heynoob.shop.ThemeInfo
import com.ultrahacker.heynoob.shop.TrailCatalog
import com.ultrahacker.heynoob.shop.TrailInfo
import kotlinx.coroutines.launch

/**
 * Shop: spend coins earned in-game to unlock/equip skins, hats, environment
 * themes, and trails, or buy more coins (and other real-money products)
 * through Google Play Billing.
 *
 * Categories are switched via categoryTabs rather than one long stacked
 * scroll -- each tab just toggles which RecyclerView is visible; all four
 * lists stay populated underneath so switching tabs is instant.
 *
 * Soft-currency purchases go straight through SaveSystem (client-authoritative
 * for now, matches the rest of the save data). Real-money purchases go through
 * HeyNoobApp.billing (BillingManager) -- server-side purchase validation is a
 * backend concern noted in BillingManager's own docs, not duplicated here.
 */
class ShopActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShopBinding
    private lateinit var skinAdapter: ShopAdapter
    private lateinit var themeAdapter: ThemeAdapter
    private lateinit var hatAdapter: HatAdapter
    private lateinit var trailAdapter: TrailAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityShopBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as HeyNoobApp

        binding.btnBack.setOnClickListener { finish() }

        skinAdapter = ShopAdapter(
            onBuy = { skin -> buySkin(app, skin) },
            onEquip = { skin -> app.saves.equipSkin(skin.id) }
        )
        binding.skinList.layoutManager = LinearLayoutManager(this)
        binding.skinList.adapter = skinAdapter

        themeAdapter = ThemeAdapter(
            onBuy = { theme -> buyTheme(app, theme) },
            onEquip = { theme -> app.saves.equipTheme(theme.id) }
        )
        binding.themeList.layoutManager = LinearLayoutManager(this)
        binding.themeList.adapter = themeAdapter

        hatAdapter = HatAdapter(
            onBuy = { hat -> buyHat(app, hat) },
            onEquip = { hat -> app.saves.equipHat(hat.id) }
        )
        binding.hatList.layoutManager = LinearLayoutManager(this)
        binding.hatList.adapter = hatAdapter

        trailAdapter = TrailAdapter(
            onBuy = { trail -> buyTrail(app, trail) },
            onEquip = { trail -> app.saves.equipTrail(trail.id) }
        )
        binding.trailList.layoutManager = LinearLayoutManager(this)
        binding.trailList.adapter = trailAdapter

        // Tab order matches activity_shop.xml: Skins, Hats, Themes, Trails.
        val categoryLists = listOf(binding.skinList, binding.hatList, binding.themeList, binding.trailList)
        binding.categoryTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                categoryLists.forEachIndexed { i, list -> list.isVisible = i == tab.position }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        binding.btnCoinsSmall.setOnClickListener { launchPurchase(app, "heynoob.coins.small") }
        binding.btnWatchAdCoins.setOnClickListener { watchAdForFreeCoins(app) }
        binding.btnCoinsMedium.setOnClickListener { launchPurchase(app, "heynoob.coins.medium") }
        binding.btnCoinsLarge.setOnClickListener { launchPurchase(app, "heynoob.coins.large") }
        binding.btnVipMonthly.setOnClickListener { launchPurchase(app, "heynoob.vip.monthly") }
        binding.btnVipYearly.setOnClickListener { launchPurchase(app, "heynoob.vip.yearly") }
        binding.btnRemoveAds.setOnClickListener { launchPurchase(app, "heynoob.remove_ads") }
        binding.btnPremiumLevels.setOnClickListener { launchPurchase(app, "heynoob.premium_levels") }

        if (app.billing.state.value.connected && app.billing.state.value.catalogLoaded) {
            app.billing.loadCatalog()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.billing.state.collect { billingState -> updateBillingUi(billingState) }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.saves.progress.collect { progress ->
                    binding.coinBalanceValue.text = progress.coins.toString()
                    if (progress.vip) {
                        binding.vipLabel.text = getString(R.string.shop_vip_active)
                        binding.btnVipMonthly.isVisible = false
                        binding.btnVipYearly.isVisible = false
                    } else {
                        binding.vipLabel.text = getString(R.string.shop_vip_pitch)
                        binding.btnVipMonthly.isVisible = true
                        binding.btnVipYearly.isVisible = true
                    }
                    if (progress.adsRemoved) {
                        binding.removeAdsLabel.text = getString(R.string.shop_remove_ads_active)
                        binding.btnRemoveAds.isVisible = false
                    } else {
                        binding.removeAdsLabel.text = getString(R.string.shop_remove_ads_pitch)
                        binding.btnRemoveAds.isVisible = true
                    }
                    if (progress.premiumUnlocked) {
                        binding.premiumLevelsLabel.text = getString(R.string.shop_premium_levels_active)
                        binding.btnPremiumLevels.isVisible = false
                    } else {
                        binding.premiumLevelsLabel.text = getString(R.string.shop_premium_levels_pitch)
                        binding.btnPremiumLevels.isVisible = true
                    }
                    skinAdapter.submitList(
                        SkinCatalog.withState(progress.unlockedSkins.toSet(), progress.equippedSkin)
                    )
                    themeAdapter.submitList(
                        ThemeCatalog.withState(progress.unlockedThemes.toSet(), progress.equippedTheme)
                    )
                    hatAdapter.submitList(
                        HatCatalog.withState(progress.unlockedHats.toSet(), progress.equippedHat)
                    )
                    trailAdapter.submitList(
                        TrailCatalog.withState(progress.unlockedTrails.toSet(), progress.equippedTrail)
                    )
                }
            }
        }
    }

    private fun updateBillingUi(state: BillingState) {
        val products = state.products.associateBy { it.productId }
        val visibleProductIds = listOf(
            "heynoob.coins.small", "heynoob.coins.medium", "heynoob.coins.large",
            "heynoob.vip.monthly", "heynoob.vip.yearly", "heynoob.remove_ads",
            "heynoob.premium_levels"
        )

        fun priceFor(productId: String): String? {
            val details = products[productId] ?: return null
            return if (productId.startsWith("heynoob.vip.")) {
                details.subscriptionOfferDetails
                    ?.firstOrNull()
                    ?.pricingPhases
                    ?.pricingPhaseList
                    ?.lastOrNull()
                    ?.formattedPrice
            } else {
                details.oneTimePurchaseOfferDetailsList
                    ?.firstOrNull()
                    ?.formattedPrice
                    ?: details.oneTimePurchaseOfferDetails?.formattedPrice
            }
        }

        fun updateButton(button: android.widget.Button, productId: String, baseLabel: String) {
            val price = priceFor(productId)
            button.text = if (price != null) "$baseLabel · $price" else baseLabel
            button.isEnabled = state.connected && price != null
        }

        updateButton(binding.btnCoinsSmall, "heynoob.coins.small", getString(R.string.shop_buy))
        updateButton(binding.btnCoinsMedium, "heynoob.coins.medium", getString(R.string.shop_buy))
        updateButton(binding.btnCoinsLarge, "heynoob.coins.large", getString(R.string.shop_buy))
        updateButton(binding.btnVipMonthly, "heynoob.vip.monthly", getString(R.string.shop_vip_monthly))
        updateButton(binding.btnVipYearly, "heynoob.vip.yearly", getString(R.string.shop_vip_yearly))
        updateButton(binding.btnRemoveAds, "heynoob.remove_ads", getString(R.string.shop_remove_ads_buy))
        updateButton(binding.btnPremiumLevels, "heynoob.premium_levels", getString(R.string.shop_premium_levels_buy))

        val availableCount = visibleProductIds.count { priceFor(it) != null }
        val statusRes = when {
            !state.setupComplete -> R.string.shop_billing_connecting
            !state.connected -> R.string.shop_billing_unavailable
            !state.catalogLoaded -> R.string.shop_billing_loading
            availableCount == 0 -> R.string.shop_billing_unavailable
            availableCount < visibleProductIds.size -> R.string.shop_billing_some_missing
            else -> null
        }
        binding.billingStatus.isVisible = statusRes != null
        if (statusRes != null) binding.billingStatus.setText(statusRes)
    }

    private fun launchPurchase(app: HeyNoobApp, productId: String) {
        if (!app.billing.purchase(this, productId)) {
            Toast.makeText(this, R.string.shop_purchase_failed, Toast.LENGTH_SHORT).show()
        }
    }

    /** Watch a rewarded ad for a small free-coins grant -- no daily cap
     * currently, just the natural friction of watching a full ad each
     * time, same reasoning as the Lucky Spin bonus-spin button. */
    private fun watchAdForFreeCoins(app: HeyNoobApp) {
        val reward = com.ultrahacker.heynoob.ads.RewardedAdManager.AD_REWARD_COINS
        binding.btnWatchAdCoins.isEnabled = false
        app.rewardedAds.showAd(
            activity = this,
            onReward = {
                if (!isFinishing && !isDestroyed) {
                    val rewardLabel = getString(R.string.reward_claim_coins_fmt, reward)
                    RewardClaimDialog.show(
                        this,
                        getString(R.string.reward_claim_prompt_fmt, rewardLabel)
                    ) {
                        app.saves.addCoins(reward)
                        app.audio.playSfx("reward_win")
                        if (!isFinishing && !isDestroyed) binding.btnWatchAdCoins.isEnabled = true
                    }
                }
            },
            onUnavailable = {
                if (!isFinishing && !isDestroyed) {
                    binding.btnWatchAdCoins.isEnabled = true
                    Toast.makeText(this, R.string.watch_ad_not_ready, Toast.LENGTH_SHORT).show()
                }
            },
            onDismissed = {
                if (!isFinishing && !isDestroyed) binding.btnWatchAdCoins.isEnabled = true
            }
        )
    }

    private fun buySkin(app: HeyNoobApp, skin: SkinInfo) {
        if (skin.unlocked) return
        if (app.saves.spendCoins(skin.priceCoins)) {
            app.saves.unlockSkin(skin.id)
        } else {
            Toast.makeText(this, R.string.shop_not_enough_coins, Toast.LENGTH_SHORT).show()
        }
    }

    private fun buyTheme(app: HeyNoobApp, theme: ThemeInfo) {
        if (theme.unlocked) return
        if (app.saves.spendCoins(theme.priceCoins)) {
            app.saves.unlockTheme(theme.id)
        } else {
            Toast.makeText(this, R.string.shop_not_enough_coins, Toast.LENGTH_SHORT).show()
        }
    }

    private fun buyHat(app: HeyNoobApp, hat: HatInfo) {
        if (hat.unlocked) return
        if (app.saves.spendCoins(hat.priceCoins)) {
            app.saves.unlockHat(hat.id)
        } else {
            Toast.makeText(this, R.string.shop_not_enough_coins, Toast.LENGTH_SHORT).show()
        }
    }

    private fun buyTrail(app: HeyNoobApp, trail: TrailInfo) {
        if (trail.unlocked) return
        if (app.saves.spendCoins(trail.priceCoins)) {
            app.saves.unlockTrail(trail.id)
        } else {
            Toast.makeText(this, R.string.shop_not_enough_coins, Toast.LENGTH_SHORT).show()
        }
    }

    // Watch-ad coin amount now lives centrally in
    // RewardedAdManager.AD_REWARD_COINS so Shop/Daily Reward/Lucky Spin
    // can never drift out of sync -- see that file to retune it.
}
