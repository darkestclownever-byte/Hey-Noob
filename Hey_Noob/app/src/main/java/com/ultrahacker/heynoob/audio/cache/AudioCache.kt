package com.ultrahacker.heynoob.audio.cache

import android.content.Context
import java.io.File

/**
 * LRU disk cache for downloaded audio. Bounded by total size; older entries
 * are evicted first.
 */
class AudioCache(private val context: Context) {

    private val dir: File = File(context.cacheDir, "audio").apply { mkdirs() }
    private val maxBytes: Long = 64L * 1024 * 1024 // 64 MB

    private val entries = LinkedHashMap<String, Long>(16, 0.75f, true)

    fun fileFor(name: String): File = File(dir, name)

    fun put(name: String, src: File) {
        val dst = fileFor(name)
        src.copyTo(dst, overwrite = true)
        entries[name] = dst.length()
        evictIfNeeded()
    }

    fun get(name: String): File? {
        val f = fileFor(name)
        return if (f.exists()) { entries[name] = f.length(); f } else null
    }

    fun evictAll() {
        dir.listFiles()?.forEach { it.delete() }
        entries.clear()
    }

    private fun evictIfNeeded() {
        var total = entries.values.sum()
        if (total <= maxBytes) return
        val it = entries.keys.iterator()
        while (it.hasNext() && total > maxBytes) {
            val k = it.next()
            fileFor(k).delete()
            total -= entries[k] ?: 0
            entries.remove(k)
        }
    }
}