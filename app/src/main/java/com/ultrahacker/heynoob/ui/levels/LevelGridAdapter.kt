package com.ultrahacker.heynoob.ui.levels

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.content.LevelCatalog
import com.ultrahacker.heynoob.databinding.ItemLevelCellBinding
import com.ultrahacker.heynoob.ui.common.addPressFeedback
import com.ultrahacker.heynoob.ui.common.playEntrance

/**
 * Grid adapter for level cells. Uses ListAdapter with DiffUtil for smooth,
 * flicker-free world switching.
 */
class LevelGridAdapter(
    private var furthestUnlocked: Int,
    private var premiumUnlocked: Boolean = false,
    private val onClick: (Int) -> Unit
) : ListAdapter<Int, LevelGridAdapter.VH>(DIFF) {

    // Tracks which adapter positions have already played their entrance
    // animation, so scrolling back up over a recycled row doesn't replay it.
    // Cleared on every submit() -- switching worlds re-plays the cascade for
    // the new grid, which reads as an intentional refresh rather than a bug.
    private val animatedPositions = mutableSetOf<Int>()

    fun submit(levels: List<Int>) {
        animatedPositions.clear()
        submitList(levels)
    }

    fun updateProgress(furthestUnlocked: Int, premiumUnlocked: Boolean) {
        if (this.furthestUnlocked == furthestUnlocked && this.premiumUnlocked == premiumUnlocked) return
        this.furthestUnlocked = furthestUnlocked
        this.premiumUnlocked = premiumUnlocked
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemLevelCellBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.bind(getItem(position))
        if (animatedPositions.add(position)) {
            holder.itemView.playEntrance(position)
        } else {
            // Already played once -- a recycled view might still carry the
            // pre-entrance alpha/offset, so snap it back to normal instantly.
            holder.itemView.alpha = 1f
            holder.itemView.translationY = 0f
        }
    }

    inner class VH(private val b: ItemLevelCellBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(levelId: Int) {
            val locked = levelId > furthestUnlocked && !premiumUnlocked
            val completed = levelId < furthestUnlocked
            val isBoss = LevelCatalog.isBoss(levelId)
            b.levelNumber.text = (levelId + 1).toString()
            b.lockIcon.visibility = if (locked) View.VISIBLE else View.GONE
            b.levelNumber.visibility = if (locked) View.INVISIBLE else View.VISIBLE
            b.completedStar.visibility = if (completed) View.VISIBLE else View.GONE
            b.bossBadge.visibility = if (isBoss && !locked) View.VISIBLE else View.GONE
            b.cellBg.setBackgroundResource(
                when {
                    locked -> R.drawable.level_locked_bg
                    isBoss -> R.drawable.level_boss_bg
                    completed -> R.drawable.level_completed_bg
                    else -> R.drawable.level_unlocked_bg
                }
            )
            // Gold background needs dark text to stay readable; every other
            // background uses the standard light text color.
            b.levelNumber.setTextColor(
                if (isBoss && !locked) 0xFF2B1B00.toInt()
                else ContextCompat.getColor(b.root.context, R.color.text_primary)
            )
            b.root.setOnClickListener {
                if (!locked) onClick(levelId)
            }
            b.root.addPressFeedback()
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<Int>() {
            override fun areItemsTheSame(a: Int, b: Int) = a == b
            override fun areContentsTheSame(a: Int, b: Int) = a == b
        }
    }
}