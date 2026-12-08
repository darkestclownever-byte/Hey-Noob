package com.ultrahacker.heynoob.ui.leaderboard

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ItemLeaderboardEntryBinding
import com.ultrahacker.heynoob.leaderboard.LeaderboardEntry

enum class LeaderboardValueFormat { LEVEL_NUMBER, TIME, DEATHS }

/**
 * Plain (non-ListAdapter) adapter -- the whole board is replaced wholesale
 * on every fetch rather than diffed, since leaderboard fetches are full
 * re-queries (top N by a sort field), not incremental updates.
 *
 * [showRankDelta] is only true for the Friends board -- it renders the
 * up/down arrow + position count from [LeaderboardEntry.rankDelta] next to
 * each row's rank. Global/per-level boards leave it off since there's no
 * "last time I checked" baseline that makes sense for a top-N-of-everyone
 * board the way it does for a small, stable friends list.
 */
class LeaderboardAdapter(
    private val format: LeaderboardValueFormat,
    private val myUid: String?,
    private val showRankDelta: Boolean = false
) : RecyclerView.Adapter<LeaderboardAdapter.VH>() {

    private var entries: List<LeaderboardEntry> = emptyList()

    fun submit(newEntries: List<LeaderboardEntry>) {
        entries = newEntries
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemLeaderboardEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun getItemCount() = entries.size

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(position, entries[position])

    inner class VH(private val b: ItemLeaderboardEntryBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(position: Int, entry: LeaderboardEntry) {
            val rank = position + 1
            b.lbRank.text = rank.toString()
            b.lbName.text = entry.displayName
            b.lbAvatar.text = entry.displayName.firstOrNull()?.uppercase() ?: "?"
            b.lbValue.text = when (format) {
                LeaderboardValueFormat.LEVEL_NUMBER -> "Level ${entry.value + 1}"
                LeaderboardValueFormat.TIME -> {
                    val s = entry.value / 1000
                    "%02d:%02d".format(s / 60, s % 60)
                }
                LeaderboardValueFormat.DEATHS -> "${entry.value} deaths"
            }
            val context = b.root.context
            val rankColor = when (rank) {
                1 -> R.color.status_warning
                2 -> R.color.text_secondary
                3 -> R.color.stat_dash
                else -> R.color.text_secondary
            }
            b.lbRank.setTextColor(ContextCompat.getColor(context, rankColor))
            val avatarColor = when (rank) {
                1 -> R.color.status_warning
                2 -> R.color.text_disabled
                3 -> R.color.stat_dash
                else -> R.color.brand_primary
            }
            b.lbAvatar.backgroundTintList =
                android.content.res.ColorStateList.valueOf(ContextCompat.getColor(context, avatarColor))

            val isMe = entry.uid == myUid
            b.root.setBackgroundColor(
                if (isMe) 0x33FFD54A.toInt() else android.graphics.Color.TRANSPARENT
            )

            val delta = entry.rankDelta
            if (showRankDelta && delta != null && delta != 0) {
                b.lbDeltaContainer.isVisible = true
                val context = b.root.context
                if (delta > 0) {
                    b.lbDeltaIcon.setImageResource(R.drawable.ic_arrow_up)
                    b.lbDeltaValue.text = delta.toString()
                    b.lbDeltaValue.setTextColor(ContextCompat.getColor(context, R.color.status_success))
                } else {
                    b.lbDeltaIcon.setImageResource(R.drawable.ic_arrow_down)
                    b.lbDeltaValue.text = (-delta).toString()
                    b.lbDeltaValue.setTextColor(ContextCompat.getColor(context, R.color.status_error))
                }
            } else {
                b.lbDeltaContainer.isVisible = false
            }
        }
    }
}
