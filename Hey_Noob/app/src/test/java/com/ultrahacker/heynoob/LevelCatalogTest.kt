package com.ultrahacker.heynoob

import com.google.common.truth.Truth.assertThat
import com.ultrahacker.heynoob.content.LevelCatalog
import org.junit.Test

class LevelCatalogTest {

    @Test
    fun bundledLevels_atLeast500() {
        assertThat(LevelCatalog.BUNDLED_LEVELS).isAtLeast(500)
    }

    @Test
    fun difficulty_rampsByWorld() {
        // World 1 (levels 0-49) is easy except breathers.
        assertThat(LevelCatalog.difficultyFor(0)).isEqualTo(0)
        // World 4+ (level 150+) is hard.
        assertThat(LevelCatalog.difficultyFor(160)).isAtLeast(2)
        // Nightmare tier deep in.
        assertThat(LevelCatalog.difficultyFor(400)).isEqualTo(3)
    }

    @Test
    fun breatherLevels_areEasier() {
        // Level 159 is a breather (id % 10 == 9) inside a hard world.
        val breather = LevelCatalog.difficultyFor(159)
        val neighbor = LevelCatalog.difficultyFor(158)
        assertThat(breather).isLessThan(neighbor)
    }

    @Test
    fun worldMapping_isConsistent() {
        assertThat(LevelCatalog.worldOf(0)).isEqualTo(0)
        assertThat(LevelCatalog.worldOf(49)).isEqualTo(0)
        assertThat(LevelCatalog.worldOf(50)).isEqualTo(1)
    }

    @Test
    fun seed_isDeterministic() {
        assertThat(LevelCatalog.seedFor(42)).isEqualTo(LevelCatalog.seedFor(42))
        assertThat(LevelCatalog.seedFor(1)).isNotEqualTo(LevelCatalog.seedFor(2))
    }
}