package com.ultrahacker.heynoob.ui.levels

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.tabs.TabLayout
import com.ultrahacker.heynoob.GameActivity
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.content.LevelCatalog
import com.ultrahacker.heynoob.databinding.ActivityLevelSelectBinding
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Level selection grid, split into worlds (50 levels each). Locked levels are
 * dimmed until the player reaches them; completed levels show a star.
 */
class LevelSelectActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLevelSelectBinding
    private lateinit var adapter: LevelGridAdapter

    private val levelsPerWorld = 50
    private var worldCount = 10

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLevelSelectBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as HeyNoobApp
        binding.toolbar.setNavigationOnClickListener { finish() }

        // BUGFIX (old data not loading / unlocked levels): previously read
        // app.saves.progress.value synchronously here, so opening Level
        // Select before HeyNoobApp's async bindUser() (local load + cloud
        // merge) finished could bake the pre-load default furthestLevel=0
        // into the adapter -- showing every level locked, even ones the
        // player had already unlocked. Waiting for saves.ready first (same
        // pattern as MainMenuActivity/ShopActivity) guarantees this only
        // ever builds the grid from the real, fully-loaded progress.
        lifecycleScope.launch {
            app.saves.ready.first { it }
            val progress = app.saves.progress.value
            worldCount = (LevelCatalog.totalLevels() + levelsPerWorld - 1) / levelsPerWorld

            adapter = LevelGridAdapter(
                furthestUnlocked = progress.furthestLevel,
                premiumUnlocked = progress.premiumUnlocked,
                onClick = { levelId ->
                    startActivity(Intent(this@LevelSelectActivity, GameActivity::class.java).apply {
                        putExtra(GameActivity.EXTRA_LEVEL_ID, levelId)
                    })
                    overridePendingTransition(
                        com.ultrahacker.heynoob.R.anim.fade_scale_in,
                        android.R.anim.fade_out
                    )
                }
            )
            binding.levelGrid.layoutManager = GridLayoutManager(this@LevelSelectActivity, 5)
            binding.levelGrid.adapter = adapter

            binding.worldTabs.removeAllTabs()
            for (w in 0 until worldCount) {
                binding.worldTabs.addTab(
                    binding.worldTabs.newTab().setText(getString(com.ultrahacker.heynoob.R.string.level_world, w + 1))
                )
            }
            binding.worldTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) = showWorld(tab.position)
                override fun onTabUnselected(tab: TabLayout.Tab) {}
                override fun onTabReselected(tab: TabLayout.Tab) {}
            })
            showWorld(0)

            lifecycleScope.launch {
                app.saves.progress.collect { updated ->
                    adapter.updateProgress(updated.furthestLevel, updated.premiumUnlocked)
                }
            }
        }
    }

    private fun showWorld(world: Int) {
        val start = world * levelsPerWorld
        val end = minOf(start + levelsPerWorld, LevelCatalog.totalLevels())
        adapter.submit((start until end).toList())
    }
}