package com.ultrahacker.heynoob.ui.events

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ActivityEventsBinding
import kotlinx.coroutines.launch

/**
 * Shows currently-running seasonal / limited-time events (see
 * live/FirestoreEventsFeed for how they're sourced -- admin-authored in
 * Firestore, no app update needed to publish one) and lets the player
 * claim each one's reward once.
 */
class EventsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEventsBinding
    private lateinit var app: HeyNoobApp
    private lateinit var adapter: EventsAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEventsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        app = application as HeyNoobApp

        binding.btnBack.setOnClickListener { finish() }

        adapter = EventsAdapter(
            isClaimed = { eventId -> app.saves.isEventRewardClaimed(eventId) },
            onClaim = { event ->
                val granted = app.saves.claimEventReward(event)
                if (granted) {
                    val msg = when {
                        event.rewardCoins > 0 -> getString(R.string.watch_ad_coins_granted_fmt, event.rewardCoins)
                        else -> getString(R.string.events_claimed)
                    }
                    android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
                }
                adapter.notifyDataSetChanged() // refresh claimed state on the button just tapped
            }
        )
        binding.eventsList.layoutManager = LinearLayoutManager(this)
        binding.eventsList.adapter = adapter

        binding.swipeRefresh.setOnRefreshListener { loadEvents() }
        loadEvents()
    }

    private fun loadEvents() {
        binding.swipeRefresh.isRefreshing = true
        lifecycleScope.launch {
            val active = app.events.activeEvents()
            adapter.submit(active)
            binding.emptyState.isVisible = active.isEmpty()
            binding.swipeRefresh.isRefreshing = false
        }
    }
}
