package com.ultrahacker.heynoob.ads

import android.app.Activity
import android.app.AlertDialog
import com.ultrahacker.heynoob.R

/** Acknowledgement gate for rewards earned from a completed rewarded ad. */
object RewardClaimDialog {
    fun show(activity: Activity, message: String, onClaim: () -> Unit) {
        if (activity.isFinishing || activity.isDestroyed) return

        AlertDialog.Builder(activity)
            .setTitle(R.string.reward_claim_title)
            .setMessage(message)
            .setPositiveButton(R.string.reward_claim_button) { dialog, _ ->
                onClaim()
                dialog.dismiss()
            }
            .setCancelable(false)
            .show()
            .setCanceledOnTouchOutside(false)
    }
}
