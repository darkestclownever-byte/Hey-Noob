package com.ultrahacker.heynoob.ui.leaderboard

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.DialogFriendsBinding
import com.ultrahacker.heynoob.databinding.ItemFriendRequestBinding
import com.ultrahacker.heynoob.leaderboard.FriendRequest
import kotlinx.coroutines.launch

/**
 * "Friends" dialog: shows the player's own friend code (shareable), a field
 * to add someone else's code, and any incoming pending requests to accept
 * or decline. All mutations go through [HeyNoobApp.friends], which calls
 * the Cloud Functions in functions/index.js -- nothing here writes to
 * Firestore directly.
 *
 * Set [onFriendsChanged] before showing if the caller wants to know when to
 * refresh (e.g. the Friends leaderboard tab reloading after a request is
 * accepted).
 */
class FriendsDialogFragment : DialogFragment() {

    private var _binding: DialogFriendsBinding? = null
    private val binding get() = _binding!!

    var onFriendsChanged: (() -> Unit)? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = DialogFriendsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = true

        val app = requireActivity().application as HeyNoobApp

        loadMyCode(app)
        loadPendingRequests(app)

        binding.btnShareCode.setOnClickListener {
            val code = binding.myFriendCode.text?.toString().orEmpty()
            if (code.isBlank()) return@setOnClickListener
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, getString(R.string.friends_share_text_fmt, code))
            }
            startActivity(Intent.createChooser(shareIntent, getString(R.string.friends_title)))
        }

        binding.btnSendRequest.setOnClickListener {
            val code = binding.friendCodeInput.text?.toString().orEmpty().trim()
            if (code.length < 4) {
                showStatus(getString(R.string.friends_code_hint))
                return@setOnClickListener
            }
            binding.btnSendRequest.isEnabled = false
            lifecycleScope.launch {
                val error = app.friends.sendFriendRequest(code)
                binding.btnSendRequest.isEnabled = true
                if (error == null) {
                    binding.friendCodeInput.text?.clear()
                    showStatus(getString(R.string.friends_request_sent), isError = false)
                } else {
                    showStatus(error)
                }
            }
        }

        binding.btnFriendsClose.setOnClickListener { dismiss() }
    }

    private fun loadMyCode(app: HeyNoobApp) {
        binding.myFriendCode.text = getString(R.string.friends_code_loading)
        binding.myFriendCode.setOnClickListener(null)
        lifecycleScope.launch {
            val code = app.friends.ensureFriendCode()
            if (code != null) {
                binding.myFriendCode.text = code
                binding.myFriendCode.setOnClickListener(null)
            } else {
                binding.myFriendCode.text = getString(R.string.friends_code_error_tap_retry)
                binding.myFriendCode.setOnClickListener { loadMyCode(app) }
            }
        }
    }

    private fun loadPendingRequests(app: HeyNoobApp) {
        lifecycleScope.launch {
            val pending = app.friends.fetchPendingRequests()
            binding.pendingRequestsLabel.isVisible = pending.isNotEmpty()
            binding.pendingRequestsContainer.removeAllViews()
            for (req in pending) {
                addRequestRow(app, req)
            }
        }
    }

    private fun addRequestRow(app: HeyNoobApp, req: FriendRequest) {
        val rowBinding = ItemFriendRequestBinding.inflate(
            layoutInflater, binding.pendingRequestsContainer, false
        )
        rowBinding.requestName.text = req.fromDisplayName
        rowBinding.btnAccept.setOnClickListener {
            respond(app, req, accept = true, rowView = rowBinding.root)
        }
        rowBinding.btnDecline.setOnClickListener {
            respond(app, req, accept = false, rowView = rowBinding.root)
        }
        binding.pendingRequestsContainer.addView(rowBinding.root)
    }

    private fun respond(app: HeyNoobApp, req: FriendRequest, accept: Boolean, rowView: View) {
        rowView.isEnabled = false
        lifecycleScope.launch {
            val ok = app.friends.respondToRequest(req.fromUid, accept)
            if (ok) {
                binding.pendingRequestsContainer.removeView(rowView)
                binding.pendingRequestsLabel.isVisible = binding.pendingRequestsContainer.childCount > 0
                if (accept) onFriendsChanged?.invoke()
            }
        }
    }

    private fun showStatus(message: String, isError: Boolean = true) {
        binding.friendRequestStatus.text = message
        binding.friendRequestStatus.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                requireContext(),
                if (isError) R.color.status_error else R.color.status_success
            )
        )
        binding.friendRequestStatus.isVisible = true
    }

    override fun onDismiss(dialog: android.content.DialogInterface) {
        super.onDismiss(dialog)
        onFriendsChanged?.invoke()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "friends"
    }
}
