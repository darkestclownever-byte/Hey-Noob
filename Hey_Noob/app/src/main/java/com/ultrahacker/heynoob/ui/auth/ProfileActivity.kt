package com.ultrahacker.heynoob.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.auth.FirebaseAuthManager
import com.ultrahacker.heynoob.databinding.ActivityProfileBinding
import com.ultrahacker.heynoob.databinding.ItemStatRowBinding
import com.ultrahacker.heynoob.engine.AdaptiveMemory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Profile / dashboard. Shows the signed-in account, the player's adaptive
 * playstyle (from [AdaptiveMemory]) and a full lifetime-stats readout, plus the
 * Log Out action. Logging out returns to [LoginActivity].
 */
class ProfileActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileBinding
    private val authManager by lazy { FirebaseAuthManager(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnBack.setOnClickListener { finish() }

        bindIdentity()
        bindPlaystyle()
        bindStats()
        bindEmailVerification()

        binding.btnLogout.setOnClickListener { confirmLogout() }
    }

    /** Shows a "verify your email" banner for email/password accounts that
     *  haven't clicked the link yet. Google accounts are always considered
     *  verified (see [FirebaseAuthManager.isEmailVerified]) so they never
     *  see this. Reloads the user first in case they verified in another
     *  tab and just came back to the app. */
    private fun bindEmailVerification() {
        lifecycleScope.launch {
            authManager.reloadUser()
            applyVerificationBannerState()
        }
        binding.btnResendVerification.setOnClickListener {
            binding.btnResendVerification.isEnabled = false
            lifecycleScope.launch {
                authManager.sendEmailVerification()
                    .onSuccess {
                        android.widget.Toast.makeText(
                            this@ProfileActivity,
                            getString(com.ultrahacker.heynoob.R.string.profile_verification_sent),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                    .onFailure {
                        android.widget.Toast.makeText(
                            this@ProfileActivity, it.message ?: "Couldn't send email.",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                binding.btnResendVerification.isEnabled = true
            }
        }
    }

    private fun applyVerificationBannerState() {
        binding.verifyEmailBanner.visibility =
            if (authManager.isEmailVerified) android.view.View.GONE else android.view.View.VISIBLE
    }

    private fun bindIdentity() {
        val user = authManager.currentUser
        val name = user?.displayName?.takeIf { it.isNotBlank() }
            ?: user?.email?.substringBefore('@')
            ?: getString(com.ultrahacker.heynoob.R.string.profile_guest)
        binding.displayName.text = name
        binding.email.text = user?.email.orEmpty()
        binding.avatar.text = name.firstOrNull()?.uppercase() ?: "N"
        loadPlayerCode()
    }

    /** System-generated Player Code (distinct from the display name above)
     *  -- see FriendsManager.ensureFriendCode() / functions/index.js for
     *  how uniqueness is guaranteed server-side. Loading/retry-on-failure
     *  mirrors FriendsDialogFragment so this never gets stuck permanently
     *  blank if the first fetch fails (e.g. transient network issue). */
    private fun loadPlayerCode() {
        val app = application as HeyNoobApp
        binding.playerCodeValue.text = getString(com.ultrahacker.heynoob.R.string.friends_code_loading)
        binding.playerCodeValue.setOnClickListener(null)
        lifecycleScope.launch {
            val code = app.friends.ensureFriendCode()
            if (code != null) {
                binding.playerCodeValue.text = code
                binding.playerCodeValue.setOnClickListener(null)
            } else {
                binding.playerCodeValue.text =
                    getString(com.ultrahacker.heynoob.R.string.friends_code_error_tap_retry)
                binding.playerCodeValue.setOnClickListener { loadPlayerCode() }
            }
        }
    }

    private fun bindPlaystyle() {
        binding.playstyleValue.text = when (AdaptiveMemory.archetype()) {
            AdaptiveMemory.Archetype.COLLECTOR -> "Collector"
            AdaptiveMemory.Archetype.CAUTIOUS -> "Cautious"
            AdaptiveMemory.Archetype.SPEEDRUNNER -> "Speedrunner"
            AdaptiveMemory.Archetype.AGGRESSIVE -> "Reckless"
            else -> "Still learning you…"
        }
    }

    private fun bindStats() {
        val app = application as HeyNoobApp
        // BUGFIX (old data not loading): see StatsActivity/LevelSelectActivity
        // for the full explanation -- reading app.saves.progress.value here
        // synchronously could still be the pre-load default if HeyNoobApp's
        // async bindUser() (local load + cloud merge) hadn't finished yet,
        // showing "0" everywhere (and, worse, VIP-off) right after a fresh
        // launch even though real progress existed.
        lifecycleScope.launch {
            app.saves.ready.first { it }
            bindStatsRows(app.saves.progress.value)
        }
    }

    private fun bindStatsRows(progress: com.ultrahacker.heynoob.save.model.PlayerProgress) {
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

        val inflater = LayoutInflater.from(this)
        binding.statsContainer.removeAllViews()
        rows.forEachIndexed { index, (label, value) ->
            val row = ItemStatRowBinding.inflate(inflater, binding.statsContainer, false)
            row.statLabel.text = label
            row.statValue.text = value
            val style = com.ultrahacker.heynoob.ui.common.StatIcons.forLabel(label)
            val color = androidx.core.content.ContextCompat.getColor(this, style.color)
            row.statIcon.setImageResource(style.icon)
            row.statIcon.imageTintList = android.content.res.ColorStateList.valueOf(color)
            row.statIconChip.backgroundTintList = android.content.res.ColorStateList.valueOf(color)
            binding.statsContainer.addView(row.root)
            if (index < rows.size - 1) {
                inflater.inflate(
                    com.ultrahacker.heynoob.R.layout.item_stat_divider, binding.statsContainer, true
                )
            }
        }
    }

    private fun confirmLogout() {
        AlertDialog.Builder(this)
            .setMessage(getString(com.ultrahacker.heynoob.R.string.profile_logout_confirm))
            .setPositiveButton(getString(com.ultrahacker.heynoob.R.string.profile_logout)) { _, _ -> doLogout() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun doLogout() {
        lifecycleScope.launch {
            // Guarantee the last few seconds of local progress actually
            // reach Firestore before we sign out -- without this, a coin
            // picked up just before logout could be saved locally but
            // never pushed, since the debounced auto-push silently no-ops
            // once the account is signed out (see SaveSystem KDoc).
            val app = application as HeyNoobApp
            app.saves.flushPendingCloudPush()

            // Also sign out the Google client so the account picker reappears.
            runCatching { authManager.googleSignInClient(this@ProfileActivity).signOut() }
            authManager.signOut()
            val intent = Intent(this@ProfileActivity, LoginActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(intent)
            finish()
        }
    }

    private fun formatTime(ms: Long): String {
        val totalSec = ms / 1000
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }
}
