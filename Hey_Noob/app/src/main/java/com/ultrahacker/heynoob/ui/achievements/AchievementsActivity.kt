package com.ultrahacker.heynoob.ui.achievements

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.achievements.AchievementCatalog
import com.ultrahacker.heynoob.databinding.ActivityAchievementsBinding

/**
 * Achievements list. Reads the catalog + unlocked state (mirrored from the
 * native engine / server) and renders progress.
 */
class AchievementsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAchievementsBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAchievementsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        val adapter = AchievementAdapter()
        binding.achievementList.layoutManager = LinearLayoutManager(this)
        binding.achievementList.adapter = adapter
        // Was AchievementCatalog.all() before -- every achievement always
        // rendered as locked=false regardless of actual save data, because
        // nothing ever read the real unlocked set. This is the actual state.
        val saves = (application as HeyNoobApp).saves
        val list = AchievementCatalog.withUnlocked(saves.achievements())
        adapter.submitList(list)

        val unlocked = list.count { it.unlocked }
        val total = list.size
        binding.unlockedCount.text = "$unlocked / $total UNLOCKED"
        binding.unlockedProgress.progress = if (total > 0) (unlocked * 100) / total else 0
    }
}
