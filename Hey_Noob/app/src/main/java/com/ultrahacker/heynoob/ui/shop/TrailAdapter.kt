package com.ultrahacker.heynoob.ui.shop

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ItemShopTrailBinding
import com.ultrahacker.heynoob.shop.Rarity
import com.ultrahacker.heynoob.shop.TrailInfo

/**
 * Renders the coin-priced trail catalog. Same buy/equip pattern as
 * ShopAdapter/ThemeAdapter/HatAdapter -- [onBuy]/[onEquip] are wired by
 * ShopActivity, which owns the actual SaveSystem calls.
 */
class TrailAdapter(
    private val onBuy: (TrailInfo) -> Unit,
    private val onEquip: (TrailInfo) -> Unit
) : ListAdapter<TrailInfo, TrailAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemShopTrailBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    inner class VH(private val b: ItemShopTrailBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(info: TrailInfo) {
            b.trailName.text = info.name
            b.trailDesc.text = info.description
            b.trailRarity.text = info.rarity.name
            val color = ContextCompat.getColor(b.root.context, rarityColor(info.rarity))
            b.trailRarity.setTextColor(color)
            b.trailPreview.setTrail(info.id)
            b.trailIconChip.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            b.root.alpha = if (info.unlocked) 1.0f else 0.75f

            when {
                info.equipped -> {
                    b.trailAction.text = b.root.context.getString(R.string.shop_equipped)
                    b.trailAction.isEnabled = false
                    b.trailAction.setOnClickListener(null)
                }
                info.unlocked -> {
                    b.trailAction.text = b.root.context.getString(R.string.shop_equip)
                    b.trailAction.isEnabled = true
                    b.trailAction.setOnClickListener { onEquip(info) }
                }
                else -> {
                    b.trailAction.text = info.priceCoins.toString()
                    b.trailAction.isEnabled = true
                    b.trailAction.setOnClickListener { onBuy(info) }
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
        private val DIFF = object : DiffUtil.ItemCallback<TrailInfo>() {
            override fun areItemsTheSame(a: TrailInfo, b: TrailInfo) = a.id == b.id
            override fun areContentsTheSame(a: TrailInfo, b: TrailInfo) = a == b
        }
    }
}
