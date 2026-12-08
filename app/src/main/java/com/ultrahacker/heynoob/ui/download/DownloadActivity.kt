package com.ultrahacker.heynoob.ui.download

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.ultrahacker.heynoob.HeyNoobApp
import com.ultrahacker.heynoob.databinding.ActivityDownloadBinding
import com.ultrahacker.heynoob.download.DownloadEvent
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Download screen. Lists downloadable packs from the server manifest and shows
 * live progress: percentage, speed, ETA and remaining size.
 */
class DownloadActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadBinding
    private lateinit var adapter: DownloadPackAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as HeyNoobApp
        val downloads = app.downloads

        binding.toolbar.setNavigationOnClickListener { finish() }

        adapter = DownloadPackAdapter(
            isInstalled = { downloads.isInstalled(it) },
            onDownload = { downloads.beginDownload(it) },
            onCancel = { downloads.cancel(it.id) }
        )
        binding.packList.layoutManager = LinearLayoutManager(this)
        binding.packList.adapter = adapter

        // Load manifest.
        lifecycleScope.launch {
            val packs = downloads.refreshManifest()
            adapter.submitList(packs)
        }

        // Observe progress.
        lifecycleScope.launch {
            downloads.state.collectLatest { state ->
                val p = state.active
                binding.downloadProgress.progress = p.percent
                binding.currentPackLabel.text = if (p.packId.isEmpty()) {
                    getString(com.ultrahacker.heynoob.R.string.download_title)
                } else p.packId
                binding.speedLabel.text = p.formattedSpeed()
                binding.etaLabel.text = getString(
                    com.ultrahacker.heynoob.R.string.download_eta, p.formattedEta()
                )
                binding.remainingLabel.text = p.formattedRemaining()
            }
        }

        // Observe discrete events.
        lifecycleScope.launch {
            downloads.events.collectLatest { event ->
                when (event) {
                    is DownloadEvent.Completed -> adapter.markInstalled(event.packId)
                    is DownloadEvent.IntegrityFailed ->
                        toast(getString(com.ultrahacker.heynoob.R.string.download_integrity_failed))
                    is DownloadEvent.LicenseDenied ->
                        toast(getString(com.ultrahacker.heynoob.R.string.download_license_missing))
                    is DownloadEvent.NetworkFailed ->
                        toast(getString(com.ultrahacker.heynoob.R.string.download_network_failed))
                    else -> {}
                }
            }
        }
    }

    private fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}