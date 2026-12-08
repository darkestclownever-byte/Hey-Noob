package com.ultrahacker.heynoob.content

import android.content.Context
import java.io.File

/**
 * Loads level JSON from three sources, in priority order:
 *   1. Downloaded content packs (filesDir/content/<pack>/levels/NNN.json).
 *   2. Bundled APK assets (assets/levels/NNN.json).
 *   3. Procedural fallback (handled natively when no JSON is found).
 *
 * The raw JSON string is handed to the native engine, which parses it with
 * `hn_level_from_json`.
 */
class LevelLoader(private val context: Context) {

    private val contentDir = File(context.filesDir, "content")

    fun loadJson(levelId: Int): String? {
        val file = "%03d.json".format(levelId)

        // 1. Downloaded packs.
        if (contentDir.isDirectory) {
            contentDir.listFiles()?.forEach { pack ->
                val f = File(pack, "levels/$file")
                if (f.exists()) return runCatching { f.readText() }.getOrNull()
            }
        }

        // 2. Bundled assets.
        return runCatching {
            context.assets.open("levels/$file").bufferedReader().use { it.readText() }
        }.getOrNull()
    }

    fun hasLevel(levelId: Int): Boolean {
        val file = "%03d.json".format(levelId)
        return runCatching {
            context.assets.open("levels/$file").close(); true
        }.getOrDefault(false)
    }
}