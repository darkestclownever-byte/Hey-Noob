package com.ultrahacker.heynoob

import com.google.common.truth.Truth.assertThat
import com.ultrahacker.heynoob.network.DownloadProgress
import org.junit.Test

class DownloadProgressTest {

    @Test
    fun fraction_isZero_whenTotalUnknown() {
        val p = DownloadProgress(totalBytes = 0, downloadedBytes = 100)
        assertThat(p.fraction).isEqualTo(0f)
    }

    @Test
    fun fraction_computesCorrectly() {
        val p = DownloadProgress(totalBytes = 200, downloadedBytes = 50)
        assertThat(p.fraction).isEqualTo(0.25f)
        assertThat(p.percent).isEqualTo(25)
    }

    @Test
    fun formatBytes_scalesUnits() {
        assertThat(DownloadProgress.formatBytes(512)).isEqualTo("512 B")
        assertThat(DownloadProgress.formatBytes(2048)).isEqualTo("2 KB")
        assertThat(DownloadProgress.formatBytes(5L * 1024 * 1024)).contains("MB")
    }

    @Test
    fun eta_formatsMinutesSeconds() {
        val p = DownloadProgress(etaSeconds = 75)
        assertThat(p.formattedEta()).isEqualTo("1:15")
    }

    @Test
    fun eta_unknownWhenZero() {
        assertThat(DownloadProgress(etaSeconds = 0).formattedEta()).isEqualTo("--:--")
    }
}