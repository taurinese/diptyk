package dev.diptyk.launcher.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidAppsFilterTest {

    private fun app(pkg: String, label: String, isGame: Boolean = false) =
        AndroidAppInfo(label = label, packageName = pkg, isGame = isGame)

    @Test
    fun `filterBySearch matches label case-insensitively`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game"),
            app("com.example.beta", "Beta App"),
            app("com.example.gamma", "Gamma Game"),
        )
        val result = AndroidAppsFilter.filterBySearch(apps, "alpha")
        assertEquals(1, result.size)
        assertEquals("Alpha Game", result[0].label)
    }

    @Test
    fun `filterBySearch matches package name`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game"),
            app("com.example.beta", "Beta App"),
        )
        val result = AndroidAppsFilter.filterBySearch(apps, "com.example.beta")
        assertEquals(1, result.size)
        assertEquals("Beta App", result[0].label)
    }

    @Test
    fun `filterBySearch returns all when query is blank`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game"),
            app("com.example.beta", "Beta App"),
        )
        assertEquals(apps, AndroidAppsFilter.filterBySearch(apps, ""))
        assertEquals(apps, AndroidAppsFilter.filterBySearch(apps, "   "))
    }

    @Test
    fun `filterBySearch returns empty when no match`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game"),
            app("com.example.beta", "Beta App"),
        )
        val result = AndroidAppsFilter.filterBySearch(apps, "nonexistent")
        assertTrue(result.isEmpty())
    }

    @Test
    fun `filterGamesOnly returns only games`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game", isGame = true),
            app("com.example.beta", "Beta App", isGame = false),
            app("com.example.gamma", "Gamma Game", isGame = true),
        )
        val result = AndroidAppsFilter.filterGamesOnly(apps)
        assertEquals(2, result.size)
        assertTrue(result.all { it.isGame })
    }

    @Test
    fun `filterGamesOnly returns all when showGamesOnly is false`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game", isGame = true),
            app("com.example.beta", "Beta App", isGame = false),
        )
        assertEquals(apps, AndroidAppsFilter.filterByGameMode(apps, false))
    }

    @Test
    fun `filterByGameMode returns only games when true`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game", isGame = true),
            app("com.example.beta", "Beta App", isGame = false),
        )
        val result = AndroidAppsFilter.filterByGameMode(apps, true)
        assertEquals(1, result.size)
        assertTrue(result[0].isGame)
    }

    @Test
    fun `sortByLocale sorts alphabetically`() {
        val apps = listOf(
            app("com.example.zebra", "Zebra"),
            app("com.example.alpha", "Alpha"),
            app("com.example.beta", "Beta"),
        )
        val sorted = AndroidAppsFilter.sortByLocale(apps)
        assertEquals(listOf("Alpha", "Beta", "Zebra"), sorted.map { it.label })
    }

    @Test
    fun `combined filter search and game mode`() {
        val apps = listOf(
            app("com.example.alpha", "Alpha Game", isGame = true),
            app("com.example.beta", "Beta Game", isGame = true),
            app("com.example.gamma", "Gamma App", isGame = false),
        )
        val searched = AndroidAppsFilter.filterBySearch(apps, "game")
        val gamesOnly = AndroidAppsFilter.filterByGameMode(searched, true)
        assertEquals(2, gamesOnly.size)
        assertTrue(gamesOnly.all { it.isGame })
    }
}
