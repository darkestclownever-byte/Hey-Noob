package com.ultrahacker.heynoob.ui.leaderboard

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.tabs.TabLayout
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.ActivityLeaderboardBinding
import com.ultrahacker.heynoob.leaderboard.LeaderboardEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Global leaderboard (ranked by furthest level reached), a "This Level"
 * board (Fastest Completion / Lowest Death Count), and a Friends board
 * scoped to the player's own friend list (see FriendsDialogFragment /
 * FriendsManager for how the friend graph itself is built).
 */
class LeaderboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLeaderboardBinding
    private lateinit var app: HeyNoobApp
    private var levelId: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityLeaderboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as HeyNoobApp
        // BUGFIX (old data not loading): see StatsActivity/LevelSelectActivity
        // for why reading app.saves.progress.value synchronously here could
        // pick up the pre-load default (furthestLevel=0), pinning the
        // "This Level" board to Level 1 instead of the player's real
        // furthest level right after a fresh launch.
        levelId = app.saves.progress.value.furthestLevel

        binding.btnBack.setOnClickListener { finish() }
        binding.leaderboardList.layoutManager = LinearLayoutManager(this)
        binding.levelLabel.text = getString(R.string.leaderboard_showing_level, levelId + 1)

        lifecycleScope.launch {
            app.saves.ready.first { it }
            levelId = app.saves.progress.value.furthestLevel
            binding.levelLabel.text = getString(R.string.leaderboard_showing_level, levelId + 1)
        }

        binding.boardTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val onLevelTab = tab.position == 1
                val onFriendsTab = tab.position == 2
                binding.levelBoardToggle.isVisible = onLevelTab
                binding.levelLabel.isVisible = onLevelTab
                binding.btnAddFriend.isVisible = onFriendsTab
                binding.rivalCalloutText.isVisible = false
                when (tab.position) {
                    0 -> loadGlobalBoard()
                    1 -> loadLevelBoard(fastest = binding.btnFastest.isChecked)
                    else -> loadFriendsBoard()
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        binding.levelBoardToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) loadLevelBoard(fastest = checkedId == binding.btnFastest.id)
        }

        binding.btnAddFriend.setOnClickListener {
            val dialog = FriendsDialogFragment()
            dialog.onFriendsChanged = { loadFriendsBoard() }
            dialog.show(supportFragmentManager, FriendsDialogFragment.TAG)
        }

        binding.levelBoardToggle.isVisible = false
        binding.levelLabel.isVisible = false
        binding.btnAddFriend.isVisible = false
        loadGlobalBoard()
    }

    private fun loadGlobalBoard() {
        val adapter = LeaderboardAdapter(LeaderboardValueFormat.LEVEL_NUMBER, app.auth.currentUser?.uid)
        binding.leaderboardList.adapter = adapter
        binding.emptyState.text = getString(R.string.leaderboard_empty)
        lifecycleScope.launch {
            val entries = app.leaderboard.fetchGlobal()
            showEntries(adapter, entries)
        }
    }

    private fun loadLevelBoard(fastest: Boolean) {
        val format = if (fastest) LeaderboardValueFormat.TIME else LeaderboardValueFormat.DEATHS
        val adapter = LeaderboardAdapter(format, app.auth.currentUser?.uid)
        binding.leaderboardList.adapter = adapter
        binding.emptyState.text = getString(R.string.leaderboard_empty)
        lifecycleScope.launch {
            val entries = if (fastest) {
                app.leaderboard.fetchLevelFastest(levelId)
            } else {
                app.leaderboard.fetchLevelLowestDeaths(levelId)
            }
            showEntries(adapter, entries)
        }
    }

    private fun loadFriendsBoard() {
        val myUid = app.auth.currentUser?.uid
        val adapter = LeaderboardAdapter(LeaderboardValueFormat.LEVEL_NUMBER, myUid, showRankDelta = true)
        binding.leaderboardList.adapter = adapter
        binding.emptyState.text = getString(R.string.leaderboard_friends_empty)
        lifecycleScope.launch {
            val entries = app.friends.fetchFriendsLeaderboard()
            showEntries(adapter, entries)
            showRivalCallout(entries, myUid)
        }
    }

    /** Special touch on the Friends board: tells the player exactly how far
     *  they are from the friend directly ahead of them, or congratulates
     *  them if they're already in the lead. Hidden on every other board --
     *  it only makes sense against a small, known set of rivals. */
    private fun showRivalCallout(entries: List<LeaderboardEntry>, myUid: String?) {
        val myIndex = entries.indexOfFirst { it.uid == myUid }
        if (myIndex < 0 || entries.size < 2) {
            binding.rivalCalloutText.isVisible = false
            return
        }
        if (myIndex == 0) {
            binding.rivalCalloutText.text = getString(R.string.leaderboard_rival_you_lead)
        } else {
            val rival = entries[myIndex - 1]
            val gap = rival.value - entries[myIndex].value
            if (gap <= 0) {
                binding.rivalCalloutText.isVisible = false
                return
            }
            binding.rivalCalloutText.text =
                getString(R.string.leaderboard_rival_ahead_fmt, rival.displayName, gap)
        }
        binding.rivalCalloutText.isVisible = true
    }

    private fun showEntries(adapter: LeaderboardAdapter, entries: List<LeaderboardEntry>) {
        adapter.submit(entries)
        binding.emptyState.isVisible = entries.isEmpty()
        binding.leaderboardList.isVisible = entries.isNotEmpty()
        showYourRank(entries)
    }

    /** Persistent footer: your position in the board that's currently on
     *  screen, sourced from the same [entries] list already fetched --
     *  hidden if you're not in the current result set (e.g. outside the
     *  fetched top N, or not signed in). */
    private fun showYourRank(entries: List<LeaderboardEntry>) {
        val myUid = app.auth.currentUser?.uid
        val index = entries.indexOfFirst { it.uid == myUid }
        if (index < 0) {
            binding.yourRankCard.isVisible = false
            return
        }
        val entry = entries[index]
        binding.yourRankAvatar.text = entry.displayName.firstOrNull()?.uppercase() ?: "?"
        binding.yourRankName.text = entry.displayName
        binding.yourRankValue.text = "#${index + 1}"
        binding.yourRankCard.isVisible = true
    }
}
