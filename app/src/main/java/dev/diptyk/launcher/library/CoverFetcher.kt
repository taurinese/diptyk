package dev.diptyk.launcher.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.Collections

/**
 * Generates fuzzy No-Intro / Redump candidate names and downloads missing official boxart
 * asynchronously without blocking UI or Filament rendering.
 */
class CoverFetcher(private val coverCache: CoverCache) {

    private val inFlight: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

    suspend fun fetchMissingCovers(
        games: List<GameEntry>,
        onCoverReady: (GameEntry, File) -> Unit,
    ) = withContext(Dispatchers.IO) {
        for (game in games) {
            ensureActive()
            if (!inFlight.add(game.id)) continue
            try {
                val candidates = candidateNames(game.rawFileName)
                val file = try {
                    if (coverCache.resolveLocalOnly(game) != null) continue
                    coverCache.resolveWithCandidates(game, candidates) { ensureActive() }
                } catch (_: java.io.IOException) {
                    continue
                } catch (_: SecurityException) {
                    continue
                }
                ensureActive()
                if (file != null) {
                    onCoverReady(game, file)
                }
            } finally {
                inFlight.remove(game.id)
            }
        }
    }

    companion object {
        private val FORBIDDEN_LIBRETRO_CHARS = Regex("""[&*/:`<>?\\|"]""")
        private val EXTRA_TAG_REGEX = Regex(
            """\s*\((?:Rev\s*[^)]*|Disc\s*[^)]*|Disk\s*[^)]*|v\d[^)]*|Beta[^)]*|Proto[^)]*|Demo|En(?:,[A-Za-z]{2})+)\)|\s*\[[^\]]*]""",
            RegexOption.IGNORE_CASE,
        )
        private val REGION_TAG_REGEX = Regex("""\s*\((USA|Europe|Japan|World|France|Germany|Spain|Italy|USA,\s*Europe)\)\s*""", RegexOption.IGNORE_CASE)
        private val WHITESPACE_REGEX = Regex("""\s+""")

        fun candidateNames(rawFileName: String): List<String> {
            val trimmed = rawFileName.trim()
            if (trimmed.isEmpty()) return emptyList()

            val ordered = LinkedHashSet<String>()
            ordered.add(trimmed)

            val libretroExact = sanitizeForLibretro(trimmed)
            ordered.add(libretroExact)

            val spaced = trimmed.replace('_', ' ').replace(WHITESPACE_REGEX, " ").trim()
            val cleaned = sanitizeForLibretro(spaced.replace(EXTRA_TAG_REGEX, "").replace(WHITESPACE_REGEX, " ").trim())
            if (cleaned.isNotEmpty()) {
                ordered.add(cleaned)
            }

            val baseTitle = sanitizeForLibretro(
                spaced
                    .replace(EXTRA_TAG_REGEX, "")
                    .replace(REGION_TAG_REGEX, " ")
                    .replace(WHITESPACE_REGEX, " ")
                    .trim(),
            )
            if (baseTitle.isNotEmpty()) {
                val detectedRegion = REGION_TAG_REGEX.find(spaced)?.groupValues?.getOrNull(1)
                if (detectedRegion != null) {
                    ordered.add("$baseTitle ($detectedRegion)")
                }
                for (region in listOf("USA", "Europe", "World", "Japan")) {
                    ordered.add("$baseTitle ($region)")
                }
                ordered.add(baseTitle)
            }

            return ordered.filter { it.isNotEmpty() }
        }

        private fun sanitizeForLibretro(name: String): String =
            name.replace(FORBIDDEN_LIBRETRO_CHARS, "_")
                .replace(WHITESPACE_REGEX, " ")
                .trim()
    }
}
