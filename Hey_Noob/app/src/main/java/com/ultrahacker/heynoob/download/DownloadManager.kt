package com.ultrahacker.heynoob.download

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.ultrahacker.heynoob.network.ContentApi
import com.ultrahacker.heynoob.network.DownloadProgress
import com.ultrahacker.heynoob.network.Manifest
import com.ultrahacker.heynoob.network.ManifestEntry
import com.ultrahacker.heynoob.security.IntegrityCheck
import com.ultrahacker.heynoob.security.SecurityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Content download manager.
 *
 * Flow of a download:
 *   1. License check (server authoritative) — abort if denied.
 *   2. Skip if an already-verified `.ok` file exists for the current version.
 *   3. Resumable range download with retry/backoff (handled in [ContentApi]).
 *   4. SHA-256 integrity verification against the manifest hash.
 *   5. Atomic rename `.part` -> `.ok`, then extraction for archive packs.
 *
 * Progress, speed, ETA and remaining size are surfaced via [state]; discrete
 * lifecycle transitions via [events].
 */
class DownloadManager(
    private val context: Context,
    private val security: SecurityManager
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val api = ContentApi.create()
    private val extractor = ArchiveExtractor()

    private val _state = MutableStateFlow(DownloadUiState())
    val state: StateFlow<DownloadUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<DownloadEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<DownloadEvent> = _events.asSharedFlow()

    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()
    @Volatile private var networkAvailable = true

    private val packsDir: File by lazy { File(context.filesDir, "packs").apply { mkdirs() } }
    private val installDir: File by lazy { File(context.filesDir, "content").apply { mkdirs() } }

    fun start() {
        scope.launch { refreshManifest() }
    }

    fun shutdown() {
        scope.coroutineContext[Job]?.cancel()
    }

    /** Called by [NetworkStateReceiver]. */
    fun onNetworkStateChanged(available: Boolean) {
        networkAvailable = available
        _events.tryEmit(DownloadEvent.NetworkChanged(available))
    }

    suspend fun refreshManifest(): List<ManifestEntry> {
        val token = security.fetchLicenseToken() ?: return emptyList()
        return runCatching {
            val manifest = api.manifest(token)
            _state.value = _state.value.copy(manifest = manifest)
            manifest.packs
        }.getOrDefault(emptyList())
    }

    fun isInstalled(pack: ManifestEntry): Boolean {
        val ok = File(packsDir, "${pack.id}.v${pack.version}.ok")
        return ok.exists()
    }

    fun cancel(packId: String) {
        cancelFlags[packId]?.set(true)
    }

    fun beginDownload(pack: ManifestEntry) {
        if (!networkAvailable) {
            _events.tryEmit(DownloadEvent.NetworkFailed(pack.id, "No network"))
            return
        }
        val cancel = AtomicBoolean(false)
        cancelFlags[pack.id] = cancel

        scope.launch {
            // 1. License gate (backend authoritative).
            val token = security.fetchLicenseToken()
            if (token == null) {
                _events.emit(DownloadEvent.LicenseDenied(pack.id))
                return@launch
            }

            val partFile = File(packsDir, "${pack.id}.v${pack.version}.part")
            val okFile = File(packsDir, "${pack.id}.v${pack.version}.ok")

            // 2. Already installed & valid?
            if (okFile.exists() && IntegrityCheck.verifyFile(okFile.absolutePath, pack.sha256)) {
                _events.emit(DownloadEvent.AlreadyInstalled(pack.id))
                return@launch
            }

            try {
                _events.emit(DownloadEvent.Started(pack.id))
                // 3. Resumable download.
                api.download(
                    pack = pack,
                    token = token,
                    target = partFile,
                    isCancelled = { cancel.get() }
                ) { progress ->
                    _state.value = _state.value.copy(active = progress)
                    _events.tryEmit(DownloadEvent.Progress(progress))
                }

                // 4. Integrity verification.
                _events.emit(DownloadEvent.Verifying(pack.id))
                if (!IntegrityCheck.verifyFile(partFile.absolutePath, pack.sha256)) {
                    partFile.delete()
                    _events.emit(DownloadEvent.IntegrityFailed(pack.id))
                    return@launch
                }

                // 5. Commit + extract.
                if (okFile.exists()) okFile.delete()
                if (!partFile.renameTo(okFile)) {
                    partFile.copyTo(okFile, overwrite = true)
                    partFile.delete()
                }

                if (pack.kind == "levels" || pack.kind == "audio" || pack.kind == "skins") {
                    val dest = File(installDir, pack.id).apply { mkdirs() }
                    val extracted = runCatching { extractor.extractZip(okFile, dest) }.getOrDefault(false)
                    if (!extracted) {
                        _events.emit(DownloadEvent.ExtractFailed(pack.id))
                        return@launch
                    }
                }

                _events.emit(DownloadEvent.Completed(pack.id, okFile.absolutePath))
            } catch (t: Throwable) {
                if (cancel.get()) {
                    _events.emit(DownloadEvent.Cancelled(pack.id))
                } else {
                    _events.emit(DownloadEvent.NetworkFailed(pack.id, t.message ?: "unknown"))
                }
            } finally {
                cancelFlags.remove(pack.id)
            }
        }
    }

    fun startService() {
        ContextCompat.startForegroundService(
            context, Intent(context, ContentDownloadService::class.java)
        )
    }
}

data class DownloadUiState(
    val manifest: Manifest = Manifest(),
    val active: DownloadProgress = DownloadProgress()
)

sealed class DownloadEvent {
    data class Started(val packId: String) : DownloadEvent()
    data class Progress(val progress: DownloadProgress) : DownloadEvent()
    data class Verifying(val packId: String) : DownloadEvent()
    data class Completed(val packId: String, val path: String) : DownloadEvent()
    data class AlreadyInstalled(val packId: String) : DownloadEvent()
    data class LicenseDenied(val packId: String) : DownloadEvent()
    data class IntegrityFailed(val packId: String) : DownloadEvent()
    data class ExtractFailed(val packId: String) : DownloadEvent()
    data class NetworkFailed(val packId: String, val reason: String) : DownloadEvent()
    data class Cancelled(val packId: String) : DownloadEvent()
    data class NetworkChanged(val available: Boolean) : DownloadEvent()
}