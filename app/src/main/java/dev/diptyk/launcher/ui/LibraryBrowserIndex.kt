package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.state.GameProgressStore
import dev.diptyk.launcher.state.GameStatus
import dev.diptyk.launcher.state.LibraryMetadataStore
import java.text.Normalizer

internal sealed interface LibraryFilter {
    data object All : LibraryFilter
    data object Favorites : LibraryFilter
    data object Recent : LibraryFilter
    data object Year : LibraryFilter
    data object Genre : LibraryFilter
    data object Playtime : LibraryFilter
    data class Status(val status: GameStatus) : LibraryFilter
    data class Collection(val name: String) : LibraryFilter
}

/** One normalized title index per open browser. Keystrokes do not reread files or normalize 10k names. */
internal class LibraryBrowserIndex(
    games: List<GameEntry>,
    private val metadata: LibraryMetadataStore,
    private val progress: GameProgressStore,
    val details: Map<String, dev.diptyk.launcher.library.GameMetadata> = emptyMap(),
) {
    private data class Entry(val game: GameEntry, val title: String, val search: String, val genre: String?)

    private val entries = games.map { game ->
        val title = fold(game.title)
        val system = SystemRegistry.specFor(game.systemId)
        val extra = details[game.id]
        val tags = extra?.let {
            fold(listOfNotNull(it.year, it.genre, it.developer, it.publisher, it.region).joinToString(" "))
        }.orEmpty()
        Entry(game, title, "$title ${fold(system.displayName)} ${game.systemId.folderName} $tags", extra?.genre?.let(::fold))
    }.sortedWith(compareBy({ it.title }, { it.game.id }))

    private val byYear by lazy { entries.sortedByDescending { details[it.game.id]?.year } }
    private val byGenre by lazy {
        entries.sortedWith(compareBy<Entry> { it.genre.isNullOrBlank() }.thenBy { it.genre })
    }
    private val recent by lazy {
        entries.map { it to metadata.lastPlayedAt(it.game.id) }
            .filter { it.second > 0L }.sortedByDescending { it.second }.map { it.first }
    }
    private val byPlaytime by lazy {
        entries.map { it to metadata.playtimeMs(it.game.id) }
            .sortedByDescending { it.second }.map { it.first }
    }

    fun find(text: String, filter: LibraryFilter = LibraryFilter.All): List<GameEntry> {
        val words = fold(text).split(whitespace).filter(String::isNotBlank)
        val source = when (filter) {
            LibraryFilter.Year -> byYear
            LibraryFilter.Genre -> byGenre
            LibraryFilter.Recent -> recent
            LibraryFilter.Playtime -> byPlaytime
            else -> entries
        }
        val allowed = when (filter) {
            LibraryFilter.Favorites -> metadata.favoriteIds()
            is LibraryFilter.Collection -> progress.members(filter.name)
            else -> null
        }
        return source.mapNotNull { entry ->
            val game = entry.game
            if (allowed != null && game.id !in allowed) return@mapNotNull null
            if (words.any { it !in entry.search }) return@mapNotNull null
            if (filter is LibraryFilter.Status && progress.status(game.id) != filter.status) return@mapNotNull null
            game
        }
    }

    fun letters(games: List<GameEntry>): Map<String, Int> {
        val positions = sortedMapOf<String, Int>()
        games.forEachIndexed { index, game ->
            val first = fold(game.title.take(1)).uppercase().takeIf { it.firstOrNull() in 'A'..'Z' } ?: "#"
            positions.putIfAbsent(first, index)
        }
        return positions
    }

    private companion object {
        val marks = Regex("\\p{M}+")
        val whitespace = Regex("\\s+")
        fun fold(value: String) = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(marks, "")
    }
}
