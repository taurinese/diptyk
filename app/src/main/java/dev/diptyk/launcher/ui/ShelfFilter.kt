package dev.diptyk.launcher.ui

import androidx.annotation.StringRes
import dev.diptyk.launcher.R
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.state.LibraryMetadataStore

enum class ShelfFilterMode(@StringRes val label: Int) {
    ALL(R.string.shelf_all),
    FAVORITES(R.string.shelf_favorites),
    RECENTS(R.string.shelf_recent),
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
