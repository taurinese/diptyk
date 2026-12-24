package dev.diptyk.launcher.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.diptyk.launcher.library.GameMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GameMetadataEditorDialogTest {

    @Test
    fun `creates dialog with game title and existing metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val gameId = "gc:Metroid Prime"
        val gameTitle = "Metroid Prime"
        val existing = GameMetadata(
            title = "Metroid Prime Remastered",
            description = "Sci-fi action",
            year = 2023,
            genre = "Action",
        )

        val dialog = GameMetadataEditorDialog(context, gameId, gameTitle, existing)
        assertNotNull(dialog)
        assertEquals(gameId, dialog.gameId)
        assertEquals(gameTitle, dialog.gameTitle)
    }

    @Test
    fun `creates dialog with null metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialog = GameMetadataEditorDialog(context, "snes:Zelda", "Zelda", null)
        assertNotNull(dialog)
        assertEquals("snes:Zelda", dialog.gameId)
        assertEquals("Zelda", dialog.gameTitle)
    }

    @Test
    fun `collects edited metadata from dialog fields`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialog = GameMetadataEditorDialog(context, "gc:Test", "Test Game", null)

        // Simulate user entering data
        dialog.setTitle("Updated Title")
        dialog.setDescription("A great game")
        dialog.setYear(2024)
        dialog.setGenre("RPG")
        dialog.setDeveloper("Dev Studio")
        dialog.setPublisher("Pub Co")
        dialog.setPlayers("2")
        dialog.setRegion("PAL")
        dialog.setScreenshotPath("/sdcard/shots/test.png")
        dialog.setCoverOverridePath("/sdcard/covers/test.png")

        val metadata = dialog.collectMetadata()
        assertEquals("Updated Title", metadata.title)
        assertEquals("A great game", metadata.description)
        assertEquals(2024, metadata.year)
        assertEquals("RPG", metadata.genre)
        assertEquals("Dev Studio", metadata.developer)
        assertEquals("Pub Co", metadata.publisher)
        assertEquals("2", metadata.players)
        assertEquals("PAL", metadata.region)
        assertEquals("/sdcard/shots/test.png", metadata.localScreenshotPath)
        assertEquals("/sdcard/covers/test.png", metadata.coverOverridePath)
    }

    @Test
    fun `collectMetadata returns null fields for empty inputs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialog = GameMetadataEditorDialog(context, "gc:Test", "Test", null)

        val metadata = dialog.collectMetadata()
        assertNull(metadata.title)
        assertNull(metadata.description)
        assertNull(metadata.year)
        assertNull(metadata.genre)
        assertNull(metadata.developer)
        assertNull(metadata.publisher)
        assertNull(metadata.players)
        assertNull(metadata.region)
        assertNull(metadata.localScreenshotPath)
        assertNull(metadata.coverOverridePath)
    }

    @Test
    fun `year parsing handles invalid input`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialog = GameMetadataEditorDialog(context, "gc:Test", "Test", null)

        dialog.setYearText("not a year")
        val metadata = dialog.collectMetadata()
        assertNull(metadata.year)
    }

    @Test
    fun `year parsing handles valid input`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dialog = GameMetadataEditorDialog(context, "gc:Test", "Test", null)

        dialog.setYearText("1999")
        val metadata = dialog.collectMetadata()
        assertEquals(1999, metadata.year)
    }

    @Test
    fun `prePopulates fields from existing metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val existing = GameMetadata(
            title = "Existing Title",
            description = "Existing desc",
            year = 2010,
            genre = "Platformer",
        )
        val dialog = GameMetadataEditorDialog(context, "gc:Test", "Test", existing)

        assertEquals("Existing Title", dialog.getTitleText())
        assertEquals("Existing desc", dialog.getDescriptionText())
        assertEquals("2010", dialog.getYearText())
        assertEquals("Platformer", dialog.getGenreText())
    }
}
