package com.ultrahacker.heynoob.ui.download

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ultrahacker.heynoob.databinding.ItemDownloadPackBinding
import com.ultrahacker.heynoob.network.DownloadProgress
import com.ultrahacker.heynoob.network.ManifestEntry

/**
 * Adapter for the downloadable-pack list.
 */
class DownloadPackAdapter(
    private val isInstalled: (ManifestEntry) -> Boolean,
    private val onDownload: (ManifestEntry) -> Unit,
    private val onCancel: (ManifestEntry) -> Unit
) : ListAdapter<ManifestEntry, DownloadPackAdapter.VH>(DIFF) {

    private val installed = mutableSetOf<String>()

    fun markInstalled(packId: String) {
        installed += packId
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemDownloadPackBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(getItem(position))

    inner class VH(private val b: ItemDownloadPackBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(pack: ManifestEntry) {
            b.packTitle.text = pack.title
            b.packMeta.text = "${DownloadProgress.formatBytes(pack.sizeBytes)} · v${pack.version}"
            val done = pack.id in installed || isInstalled(pack)
            b.packAction.text = if (done) "Installed" else
                b.root.context.getString(com.ultrahacker.heynoob.R.string.download_start)
            b.packAction.isEnabled = !done
            b.packAction.setOnClickListener { onDownload(pack) }
        }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ManifestEntry>() {
            override fun areItemsTheSame(a: ManifestEntry, b: ManifestEntry) = a.id == b.id
            override fun areContentsTheSame(a: ManifestEntry, b: ManifestEntry) = a == b
        }
    }
}