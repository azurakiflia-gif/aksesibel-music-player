package com.kiffly.music.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun isNewerVersion_comparesSemanticVersionsCorrectly() {
        assertTrue(AppUpdateManager.isNewerVersion("1.0.6", "1.0.5"))
        assertTrue(AppUpdateManager.isNewerVersion("1.1.0", "1.0.9"))
        assertTrue(AppUpdateManager.isNewerVersion("2.0.0", "1.9.9"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.5", "1.0.5"))
        assertFalse(AppUpdateManager.isNewerVersion("1.0.4", "1.0.5"))
    }

    @Test
    fun isMandatoryUpdate_defaultsToMandatoryForAnyNewerVersion() {
        assertTrue(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "- Perbaikan bug dan peningkatan stabilitas",
                currentVersion = "1.0.5",
                remoteVersion = "1.0.6"
            )
        )
        assertFalse(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "- Rilis sama",
                currentVersion = "1.0.5",
                remoteVersion = "1.0.5"
            )
        )
    }

    @Test
    fun isMandatoryUpdate_respectsOptionalAndMinVersionMarkers() {
        assertFalse(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "[OPSIONAL]\n- Tambah tema baru",
                currentVersion = "1.0.5",
                remoteVersion = "1.0.6"
            )
        )
        assertFalse(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "[OPTIONAL] Update minor",
                currentVersion = "1.0.5",
                remoteVersion = "1.0.6"
            )
        )
        assertTrue(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "[MIN_VERSION: 1.0.6]\n- Perubahan API wajib",
                currentVersion = "1.0.5",
                remoteVersion = "1.0.7"
            )
        )
        assertFalse(
            AppUpdateManager.isMandatoryUpdate(
                releaseNotes = "[MIN_VERSION: 1.0.6]\n- Perubahan API wajib",
                currentVersion = "1.0.6",
                remoteVersion = "1.0.7"
            )
        )
    }

    @Test
    fun parseChangelogBullets_stripsControlMarkersAndLinks() {
        val raw = """
            Pembaruan v1.0.6
            [WAJIB]
            [MIN_VERSION: 1.0.6]
            ### Fitur Baru
            - Pembaruan wajib saat membuka aplikasi
            * Peningkatan stabilitas pemutar
            https://github.com/example/release
        """.trimIndent()

        val bullets = AppUpdateManager.parseChangelogBullets(raw)
        assertEquals(
            listOf(
                "Fitur Baru",
                "Pembaruan wajib saat membuka aplikasi",
                "Peningkatan stabilitas pemutar"
            ),
            bullets
        )
    }
}
