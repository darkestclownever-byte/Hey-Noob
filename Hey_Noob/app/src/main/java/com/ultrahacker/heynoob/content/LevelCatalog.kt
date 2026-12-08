package com.ultrahacker.heynoob.content

/**
 * Level catalog. Describes how many levels exist (bundled + downloaded) and
 * how they map to worlds. The native engine can generate any level id
 * deterministically from a seed, so the catalog is really about *presentation*
 * (which are unlocked, which come from DLC packs).
 */
object LevelCatalog {

    /** Bundled levels shipped inside the APK. */
    const val BUNDLED_LEVELS = 500

    /** Levels added by downloaded packs (updated at runtime). */
    @Volatile
    private var dlcLevels = 0

    const val LEVELS_PER_WORLD = 50

    fun totalLevels(): Int = BUNDLED_LEVELS + dlcLevels

    fun worldCount(): Int = (totalLevels() + LEVELS_PER_WORLD - 1) / LEVELS_PER_WORLD

    fun worldOf(levelId: Int): Int = levelId / LEVELS_PER_WORLD

    /** Boss Challenge levels appear every 10 levels (10, 20, 30 ... 490),
     * replacing what would otherwise be a normal level at that id. Matches
     * the generator's build_boss_level() placement. */
    fun isBoss(levelId: Int): Boolean = levelId > 0 && levelId % 10 == 0

    fun addDlcLevels(count: Int) { dlcLevels += count }

    /**
     * Difficulty tier for a given level. Ramps up every world, with periodic
     * "breather" levels to keep the curve from being punishing.
     */
    fun difficultyFor(levelId: Int): Int {
        val world = worldOf(levelId)
        val base = when {
            world < 1 -> 0      // World 1: easy
            world < 3 -> 1      // Worlds 2-3: normal
            world < 6 -> 2      // Worlds 4-6: hard
            else -> 3           // 7+: nightmare
        }
        // Every 10th level is a breather (one tier easier, min 0).
        return if (levelId % 10 == 9) (base - 1).coerceAtLeast(0) else base
    }

    /** Deterministic seed for a level so generation is reproducible. */
    fun seedFor(levelId: Int): Long =
        (levelId.toLong() * 2654435761L) xor 0x9E3779B97F4A7C15uL.toLong()
}