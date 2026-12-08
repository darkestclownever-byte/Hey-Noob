package com.ultrahacker.heynoob.network

import com.google.gson.Gson
import okhttp3.CertificatePinner
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * HTTP client for content manifest + range-resumable downloads.
 *
 * Security:
 *  - HTTPS only (enforced by network_security_config.xml).
 *  - Optional certificate pinning via [CertificatePinner]; fill in the pins
 *    for your production host before shipping.
 *  - Every request carries the license bearer token from [LicenseClient];
 *    the server authorizes each pack (premium gating happens server-side).
 */
class ContentApi private constructor(
    private val client: OkHttpClient,
    private val baseUrl: String
) {

    private val gson = Gson()

    /** Fetch and parse the content manifest. Requires a license token. */
    @Throws(IOException::class)
    fun manifest(token: String): Manifest {
        val req = Request.Builder()
            .url("$baseUrl/v1/manifest.json")
            .header("Authorization", "Bearer $token")
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Manifest HTTP ${resp.code}")
            val text = resp.body?.string() ?: throw IOException("Empty manifest")
            return gson.fromJson(text, Manifest::class.java)
        }
    }

    /**
     * Resumable download using HTTP Range. Retries with exponential backoff on
     * transient network failures.
     *
     * @return true when the byte stream completed; integrity is verified by
     *         the caller (DownloadManager) after this returns.
     */
    @Throws(IOException::class)
    fun download(
        pack: ManifestEntry,
        token: String,
        target: File,
        maxRetries: Int = 4,
        isCancelled: () -> Boolean = { false },
        onProgress: (DownloadProgress) -> Unit
    ): Boolean {
        var attempt = 0
        var lastError: IOException? = null
        while (attempt <= maxRetries) {
            if (isCancelled()) throw IOException("cancelled")
            try {
                return downloadOnce(pack, token, target, isCancelled, onProgress)
            } catch (io: IOException) {
                lastError = io
                attempt++
                if (attempt > maxRetries) break
                // Exponential backoff: 0.5s, 1s, 2s, 4s
                val backoff = (500L * (1L shl (attempt - 1))).coerceAtMost(8000L)
                Thread.sleep(backoff)
            }
        }
        throw lastError ?: IOException("download failed")
    }

    private fun downloadOnce(
        pack: ManifestEntry,
        token: String,
        target: File,
        isCancelled: () -> Boolean,
        onProgress: (DownloadProgress) -> Unit
    ): Boolean {
        target.parentFile?.mkdirs()
        val existing = if (target.exists()) target.length() else 0L
        val req = Request.Builder()
            .url(pack.url)
            .header("Authorization", "Bearer $token")
            .apply { if (existing in 1 until pack.sizeBytes) header("Range", "bytes=$existing-") }
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 206) throw IOException("HTTP ${resp.code}")
            val resumed = resp.code == 206
            val startAt = if (resumed) existing else 0L
            val total = pack.sizeBytes
            val body = resp.body ?: throw IOException("Empty body")

            RandomAccessFile(target, "rw").use { raf ->
                if (total > 0) raf.setLength(total)
                raf.seek(startAt)
                body.byteStream().use { src ->
                    val buf = ByteArray(64 * 1024)
                    var downloaded = startAt
                    var read: Int
                    var lastSampleTime = System.currentTimeMillis()
                    var lastSampleBytes = downloaded

                    while (src.read(buf).also { read = it } > 0) {
                        if (isCancelled()) throw IOException("cancelled")
                        raf.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastSampleTime >= 200) {
                            val bytesDelta = downloaded - lastSampleBytes
                            val timeDelta = max(1L, now - lastSampleTime)
                            val speed = bytesDelta * 1000L / timeDelta
                            val remaining = (total - downloaded).coerceAtLeast(0)
                            val eta = if (speed > 0) remaining / speed else 0
                            onProgress(
                                DownloadProgress(pack.id, downloaded, total, speed, eta)
                            )
                            lastSampleTime = now
                            lastSampleBytes = downloaded
                        }
                    }
                    onProgress(DownloadProgress(pack.id, downloaded, total, 0, 0))
                }
            }
        }
        return true
    }

    companion object {
        private const val DEFAULT_BASE_URL = "https://content.hey-noob.example"

        /**
         * Build the client. Add your production cert pins to [pins].
         * Leaving pins empty falls back to system trust anchors (still HTTPS).
         */
        fun create(
            baseUrl: String = DEFAULT_BASE_URL,
            pins: List<String> = emptyList()
        ): ContentApi {
            val builder = OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .callTimeout(0, TimeUnit.SECONDS)
                .retryOnConnectionFailure(true)
                .addInterceptor(Interceptor { chain ->
                    val req = chain.request().newBuilder()
                        .header("User-Agent", "HeyNoob/1.0 (Android)")
                        .build()
                    chain.proceed(req)
                })

            if (pins.isNotEmpty()) {
                val host = baseUrl.removePrefix("https://").substringBefore('/')
                val cp = CertificatePinner.Builder().apply {
                    pins.forEach { add(host, it) }
                }.build()
                builder.certificatePinner(cp)
            }
            return ContentApi(builder.build(), baseUrl)
        }
    }
}