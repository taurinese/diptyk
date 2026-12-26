package dev.diptyk.launcher.backup

import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class BackupNotificationTest {

    private fun context() = ApplicationProvider.getApplicationContext<android.content.Context>()

    // --- English: export ---

    @Test
    @Config(qualifiers = "en")
    fun `export zero skipped shows plain success in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 0)
        assertEquals("Backup created", msg)
    }

    @Test
    @Config(qualifiers = "en")
    fun `export one skipped shows singular in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 1)
        assertEquals("Backup created · 1 device-specific game skipped", msg)
    }

    @Test
    @Config(qualifiers = "en")
    fun `export many skipped shows plural in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 5)
        assertEquals("Backup created · 5 device-specific games skipped", msg)
    }

    // --- English: restore ---

    @Test
    @Config(qualifiers = "en")
    fun `restore zero skipped shows plain success in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 0)
        assertEquals("Settings restored", msg)
    }

    @Test
    @Config(qualifiers = "en")
    fun `restore one skipped shows singular in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 1)
        assertEquals("Settings restored · 1 device-specific game skipped", msg)
    }

    @Test
    @Config(qualifiers = "en")
    fun `restore many skipped shows plural in English`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 3)
        assertEquals("Settings restored · 3 device-specific games skipped", msg)
    }

    // --- English: failure ---

    @Test
    @Config(qualifiers = "en")
    fun `failure shows error in English for export and restore`() {
        val expected = "Backup or restore failed. Check the file and available storage."
        assertEquals(expected, BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = null))
        assertEquals(expected, BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = null))
    }

    // --- French: export ---

    @Test
    @Config(qualifiers = "fr")
    fun `export zero skipped shows plain success in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 0)
        assertEquals("Sauvegarde créée", msg)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `export one skipped shows singular in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 1)
        assertEquals("Sauvegarde créée · 1 jeu propre à cet appareil ignoré", msg)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `export many skipped shows plural in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = 5)
        assertEquals("Sauvegarde créée · 5 jeux propres à cet appareil ignorés", msg)
    }

    // --- French: restore ---

    @Test
    @Config(qualifiers = "fr")
    fun `restore zero skipped shows plain success in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 0)
        assertEquals("Réglages restaurés", msg)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `restore one skipped shows singular in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 1)
        assertEquals("Réglages restaurés · 1 jeu propre à cet appareil ignoré", msg)
    }

    @Test
    @Config(qualifiers = "fr")
    fun `restore many skipped shows plural in French`() {
        val msg = BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = 3)
        assertEquals("Réglages restaurés · 3 jeux propres à cet appareil ignorés", msg)
    }

    // --- French: failure ---

    @Test
    @Config(qualifiers = "fr")
    fun `failure shows error in French for export and restore`() {
        val expected = "Échec de la sauvegarde ou de la restauration. Vérifie le fichier et l’espace disponible."
        assertEquals(expected, BackupDocuments.notificationMessage(context(), restore = false, skippedDeviceGames = null))
        assertEquals(expected, BackupDocuments.notificationMessage(context(), restore = true, skippedDeviceGames = null))
    }
}
