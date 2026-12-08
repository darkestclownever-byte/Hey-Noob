package com.ultrahacker.heynoob.ui.events

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ItemEventBinding
import com.ultrahacker.heynoob.live.GameEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Plain (non-ListAdapter) adapter, same reasoning as LeaderboardAdapter --
 * the events list is wholesale-replaced on every fetch/claim, not diffed.
 */
class EventsAdapter(
    private val isClaimed: (String) -> Boolean,
    private val onClaim: (GameEvent) -> Unit
) : RecyclerView.Adapter<EventsAdapter.VH>() {

    private var events: List<GameEvent> = emptyList()
    private val dateFmt = SimpleDateFormat("MMM d", Locale.getDefault())

    fun submit(newEvents: List<GameEvent>) {
        events = newEvents
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemEventBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(events[position])

    override fun getItemCount() = events.size

    inner class VH(private val b: ItemEventBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(event: GameEvent) {
            b.eventTitle.text = event.title
            b.eventDesc.text = event.description
            b.eventDesc.visibility = if (event.description.isBlank()) android.view.View.GONE else android.view.View.VISIBLE
            b.eventEnds.text = b.root.context.getString(
                R.string.events_ends_fmt, dateFmt.format(Date(event.endMs))
            )

            val claimed = isClaimed(event.id)
            b.btnClaimEvent.isEnabled = !claimed
            b.btnClaimEvent.text = when {
                claimed -> b.root.context.getString(R.string.events_claimed)
                event.rewardCoins > 0 -> b.root.context.getString(R.string.events_claim_fmt, event.rewardCoins)
                else -> b.root.context.getString(R.string.events_claim_cosmetic)
            }
            b.btnClaimEvent.setOnClickListener { onClaim(event) }
        }
    }
}
