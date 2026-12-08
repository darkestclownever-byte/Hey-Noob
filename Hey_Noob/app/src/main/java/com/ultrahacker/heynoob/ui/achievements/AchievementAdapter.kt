package com.ultrahacker.heynoob.ui.achievements

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.achievements.AchievementInfo
import com.ultrahacker.heynoob.databinding.ItemAchievementBinding
import com.ultrahacker.heynoob.ui.common.AchievementIcons

class AchievementAdapter : ListAdapter<AchievementInfo, AchievementAdapter.VH>(DIFF) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemAchievementBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    inner class VH(private val b: ItemAchievementBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(info: AchievementInfo) {
            val hiddenLocked = info.hidden && !info.unlocked
            b.achName.text = if (hiddenLocked) "???" else info.name
            b.achDesc.text = if (hiddenLocked) "Hidden achievement" else info.description
            b.achPoints.text = info.points.toString()

            val ctx = b.root.context
            val style = AchievementIcons.forId(info.id)

            if (info.unlocked) {
                val color = ContextCompat.getColor(ctx, style.color)
                b.achIcon.setImageResource(style.icon)
                b.achIcon.imageTintList = android.content.res.ColorStateList.valueOf(color)
                b.achIconChip.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
                b.achAccent.setBackgroundColor(color)
                b.root.alpha = 1.0f
            } else {
                val lockedColor = ContextCompat.getColor(ctx, R.color.text_disabled)
                b.achIcon.setImageResource(if (hiddenLocked) R.drawable.ic_lock else style.icon)
                b.achIcon.imageTintList = android.content.res.ColorStateList.valueOf(lockedColor)
                b.achIconChip.backgroundTintList = android.content.res.ColorStateList.valueOf(lockedColor)
                b.achAccent.setBackgroundColor(ContextCompat.getColor(ctx, R.color.divider))
                b.root.alpha = 0.7f
            }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<AchievementInfo>() {
            override fun areItemsTheSame(a: AchievementInfo, b: AchievementInfo) = a.id == b.id
            override fun areContentsTheSame(a: AchievementInfo, b: AchievementInfo) = a == b
        }
    }
}
