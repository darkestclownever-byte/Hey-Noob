package com.ultrahacker.heynoob.ui.stats

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.databinding.ActivityStatsBinding
import com.ultrahacker.heynoob.databinding.ItemStatRowBinding
import com.ultrahacker.heynoob.ui.common.StatIcons
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Statistics screen. Aggregates lifetime stats from the native engine + the
 * local save. Rows are generated dynamically so adding new metrics is trivial.
 */
class StatsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        val app = application as HeyNoobApp
        // BUGFIX (old data not loading): this used to read
        // app.saves.progress.value synchronously here, which -- on a fresh
        // process -- can still be the pre-load default PlayerProgress()
        // (all zeros) if HeyNoobApp's async bindUser() (local load + cloud
        // merge) hasn't finished yet. Opening Stats right after the splash
        // screen (a fixed short delay, not tied to that load) reliably hit
        // this and showed "0" for everything even though real progress
        // existed. Waiting for saves.ready first (same pattern already
        // used by MainMenuActivity/ShopActivity) guarantees this only ever
        // renders the real, fully-loaded progress.
        lifecycleScope.launch {
            app.saves.ready.first { it }
            val progress = app.saves.progress.value
            val rows = listOf(
                "Levels completed" to progress.furthestLevel.toString(),
                "Total deaths" to progress.totalDeaths.toString(),
                "Coins collected" to progress.coins.toString(),
                "Furthest world" to progress.furthestWorld.toString(),
                "Play time" to formatTime(progress.totalPlaytimeMs),
                "Total jumps" to progress.totalJumps.toString(),
                "Total dashes" to progress.totalDashes.toString(),
                "Fake exits triggered" to progress.totalFakeExits.toString(),
                "Hidden traps sprung" to progress.totalHiddenTraps.toString()
            )

            val inflater = LayoutInflater.from(this@StatsActivity)
            binding.statsContainer.removeAllViews()
            rows.forEachIndexed { index, (label, value) ->
                val row = ItemStatRowBinding.inflate(inflater, binding.statsContainer, false)
                row.statLabel.text = label
                row.statValue.text = value
                val style = StatIcons.forLabel(label)
                val color = ContextCompat.getColor(this@StatsActivity, style.color)
                row.statIcon.setImageResource(style.icon)
                row.statIcon.imageTintList = ColorStateList.valueOf(color)
                row.statIconChip.backgroundTintList = ColorStateList.valueOf(color)
                binding.statsContainer.addView(row.root)
                if (index < rows.size - 1) {
                    inflater.inflate(
                        com.ultrahacker.heynoob.R.layout.item_stat_divider, binding.statsContainer, true
                    )
                }
            }
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
}
