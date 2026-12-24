package dev.diptyk.launcher.library

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GameMetadataStoreTest {

    @Test
    fun `saves and retrieves full metadata for a game`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_1")

        val metadata = GameMetadata(
            title = "Metroid Prime Remastered",
            description = "A sci-fi action adventure",
            year = 2023,
            genre = "Action Adventure",
            developer = "Nintendo",
            publisher = "Nintendo",
            players = "1",
            region = "NTSC-U",
            localScreenshotPath = "/sdcard/screens/metroid.jpg",
            coverOverridePath = "/sdcard/covers/metroid.png",
        )

        store.save("gc:Metroid Prime", metadata)

        val retrieved = store.load("gc:Metroid Prime")
        assertEquals(metadata, retrieved)
    }

    @Test
    fun `returns null for game with no saved metadata`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_2")

        assertNull(store.load("gc:Unknown Game"))
    }

    @Test
    fun `partial metadata saves and retrieves correctly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_3")

        val metadata = GameMetadata(
            title = "Zelda",
            year = 2021,
        )

        store.save("snes:Zelda", metadata)

        val retrieved = store.load("snes:Zelda")
        assertEquals("Zelda", retrieved?.title)
        assertEquals(2021, retrieved?.year)
        assertNull(retrieved?.description)
        assertNull(retrieved?.genre)
    }

    @Test
    fun `overwrites existing metadata on save`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_4")

        store.save("gc:Test", GameMetadata(title = "Old Title", year = 2000))
        store.save("gc:Test", GameMetadata(title = "New Title", year = 2024))

        val retrieved = store.load("gc:Test")
        assertEquals("New Title", retrieved?.title)
        assertEquals(2024, retrieved?.year)
    }

    @Test
    fun `clear removes metadata for a game`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_5")

        store.save("gc:Test", GameMetadata(title = "Test"))
        assertTrue(store.load("gc:Test") != null)

        store.clear("gc:Test")
        assertNull(store.load("gc:Test"))
    }

    @Test
    fun `persists across store instances`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store1 = GameMetadataStore(context, "test_game_metadata_6")
        store1.save("gc:Persist", GameMetadata(title = "Persistent", year = 2024))

        val store2 = GameMetadataStore(context, "test_game_metadata_6")
        val retrieved = store2.load("gc:Persist")
        assertEquals("Persistent", retrieved?.title)
        assertEquals(2024, retrieved?.year)
    }

    @Test
    fun `metadata with only screenshot path`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_7")

        val metadata = GameMetadata(
            localScreenshotPath = "/sdcard/shots/game.png",
        )
        store.save("psx:Game", metadata)

        val retrieved = store.load("psx:Game")
        assertEquals("/sdcard/shots/game.png", retrieved?.localScreenshotPath)
        assertNull(retrieved?.title)
    }

    @Test
    fun `metadata with only cover override path`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = GameMetadataStore(context, "test_game_metadata_8")

        val metadata = GameMetadata(
            coverOverridePath = "/sdcard/covers/override.jpg",
        )
        store.save("ps2:Game", metadata)

        val retrieved = store.load("ps2:Game")
        assertEquals("/sdcard/covers/override.jpg", retrieved?.coverOverridePath)
        assertNull(retrieved?.title)
    }
}
