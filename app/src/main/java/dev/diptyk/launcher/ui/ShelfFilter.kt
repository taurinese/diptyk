package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LibraryMetadataStore

enum class ShelfFilterMode(val label: String) {
    ALL("TOUS"),
    FAVORITES("FAVORIS"),
    RECENTS("RÉCENTS"),
}

object ShelfFilter {
    fun apply(
        games: List<GameEntry>,
        mode: ShelfFilterMode,
        metadata: LibraryMetadataStore?,
    ): List<GameEntry> {
        if (metadata == null) return games
        return when (mode) {
            ShelfFilterMode.ALL -> games
            ShelfFilterMode.FAVORITES -> games.filter { metadata.isFavorite(it.id) }
            ShelfFilterMode.RECENTS -> games
                .filter { metadata.lastPlayedAt(it.id) > 0L }
                .sortedByDescending { metadata.lastPlayedAt(it.id) }
        }
    }
}
