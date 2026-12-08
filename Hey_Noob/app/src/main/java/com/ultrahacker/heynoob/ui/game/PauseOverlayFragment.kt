package com.ultrahacker.heynoob.ui.game

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import com.ultrahacker.heynoob.R
import com.ultrahacker.heynoob.databinding.FragmentPauseBinding
import com.ultrahacker.heynoob.engine.GameEngine

/**
 * Pause overlay. Presented as a dialog fragment over the gameplay surface.
 * Resume/restart/quit route through [GameEngine].
 */
class PauseOverlayFragment : DialogFragment() {

    private var _binding: FragmentPauseBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        setStyle(STYLE_NO_FRAME, R.style.Theme_HeyNoob)
        _binding = FragmentPauseBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        isCancelable = true

        binding.btnResume.setOnClickListener {
            GameEngine.resume()
            dismiss()
        }
        binding.btnRestart.setOnClickListener {
            GameEngine.restart()
            dismiss()
        }
        binding.btnQuit.setOnClickListener {
            GameEngine.unloadLevel()
            requireActivity().finish()
        }
    }

    override fun onCancel(dialog: android.content.DialogInterface) {
        GameEngine.resume()
        super.onCancel(dialog)
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        const val TAG = "pause_overlay"
    }
}