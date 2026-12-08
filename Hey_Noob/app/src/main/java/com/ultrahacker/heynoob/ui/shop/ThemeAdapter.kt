package com.ultrahacker.heynoob.ui.shop

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ItemShopSkinBinding
import com.ultrahacker.heynoob.shop.Rarity
import com.ultrahacker.heynoob.shop.ThemeInfo

/**
 * Renders the coin-priced environment-theme catalog. Same pattern and same
 * item layout as ShopAdapter (skins) -- only the data type differs. Tapping
 * the action button either buys (spends coins, unlocks) or equips (free,
 * once owned) -- [onBuy] / [onEquip] are wired by ShopActivity.
 */
class ThemeAdapter(
    private val onBuy: (ThemeInfo) -> Unit,
    private val onEquip: (ThemeInfo) -> Unit
) : ListAdapter<ThemeInfo, ThemeAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemShopSkinBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    inner class VH(private val b: ItemShopSkinBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(info: ThemeInfo) {
            b.skinName.text = info.name
            b.skinDesc.text = info.description
            b.skinRarity.text = info.rarity.name
            val color = ContextCompat.getColor(b.root.context, rarityColor(info.rarity))
            b.skinRarity.setTextColor(color)
            b.skinPreview.setTheme(info.id)
            b.skinIconChip.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            b.root.alpha = if (info.unlocked) 1.0f else 0.75f

            when {
                info.equipped -> {
                    b.skinAction.text = b.root.context.getString(R.string.shop_equipped)
                    b.skinAction.isEnabled = false
                    b.skinAction.setOnClickListener(null)
                }
                info.unlocked -> {
                    b.skinAction.text = b.root.context.getString(R.string.shop_equip)
                    b.skinAction.isEnabled = true
                    b.skinAction.setOnClickListener { onEquip(info) }
                }
                else -> {
                    b.skinAction.text = info.priceCoins.toString()
                    b.skinAction.isEnabled = true
                    b.skinAction.setOnClickListener { onBuy(info) }
                }
            }
        }

        private fun rarityColor(r: Rarity): Int = when (r) {
            Rarity.DEFAULT -> R.color.text_disabled
            Rarity.COMMON -> R.color.text_secondary
            Rarity.RARE -> R.color.brand_secondary
            Rarity.EPIC -> R.color.brand_accent
            Rarity.LEGENDARY -> R.color.status_warn
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ThemeInfo>() {
            override fun areItemsTheSame(a: ThemeInfo, b: ThemeInfo) = a.id == b.id
            override fun areContentsTheSame(a: ThemeInfo, b: ThemeInfo) = a == b
        }
    }
}
