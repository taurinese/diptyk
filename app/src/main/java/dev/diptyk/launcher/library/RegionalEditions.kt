package dev.diptyk.launcher.library

import java.text.Normalizer

/** Lowercase, strip combining marks, collapse whitespace, trim. Shared with settings backups. */
internal fun foldEditionText(value: String): String =
    Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .replace(WHITESPACE_RUN, " ")
        .trim()

private val COMBINING_MARKS = Regex("\\p{M}+")
private val WHITESPACE_RUN = Regex("\\s+")

/** One regional edition of a game: the entry plus its human-readable region label. */
data class EditionMember(val game: GameEntry, val regionLabel: String)

/**
 * A set of regional editions sharing the same system, base title, and non-region tags
 * (edition, revision, disc, etc.). The [key] is stable across rebuilds and orderings.
 */
data class EditionGroup(
    val key: String,
    val systemId: SystemId,
    val baseTitle: String,
    val members: List<EditionMember>,
)

/**
 * Conservative regional edition grouping.
 *
 * Two games are related only when all of the following hold:
 * - Same system.
 * - Both original filenames carry at least one explicit well-known region token
 *   inside balanced `(...)` or `[...]` tags.
 * - Same base title once every bracket tag is removed (accent-folded, lowercased).
 * - Same non-region tags (revision, disc, edition, ...) in the same order.
 * - No region token appears in more than one member (ambiguous sets never group).
 *
 * No fuzzy matching. Bare `NTSC` or `PAL` are not region tokens (ambiguous between
 * NTSC-U/NTSC-J and PAL-A/PAL-E). A tag mixing region and non-region tokens
 * (e.g. `(USA, Rev 1)`) is treated as a non-region tag. Filenames with unmatched
 * or mismatched delimiters never group. A group forms only when at least two games
 * share a key and every region token is unique across members, so missing,
 * ambiguous, or duplicate matches never hide a game.
 */
class RegionalEditionIndex(games: List<GameEntry>) {

    private val groups: Map<String, EditionGroup>

    init {
        val parsed = games.mapNotNull { game ->
            val stem = parseStem(game.rawFileName) ?: return@mapNotNull null
            if (stem.regionLabels.isEmpty()) null else game to stem
        }
        val byKey = parsed.groupBy { (game, stem) ->
            "${game.systemId.folderName}|${foldEditionText(stem.baseTitle)}|${encodeTags(stem.nonRegionTags)}"
        }
        groups = byKey.filter { it.value.size > 1 }.values.mapNotNull { members ->
            // Reject ambiguous sets: any region token appearing in 2+ members.
            val tokenCounts = members
                .flatMap { it.second.regionLabels }
                .groupingBy { it }
                .eachCount()
            if (tokenCounts.any { it.value > 1 }) return@mapNotNull null

            val sorted = members.sortedWith(compareBy({ it.second.regionLabels.joinToString(",") }, { it.first.id }))
            val first = sorted.first()
            val group = EditionGroup(
                key = "${first.first.systemId.folderName}|${foldEditionText(first.second.baseTitle)}|${encodeTags(first.second.nonRegionTags)}",
                systemId = first.first.systemId,
                baseTitle = first.second.baseTitle,
                members = sorted.map { (game, stem) ->
                    EditionMember(game, stem.regionLabels.joinToString(", "))
                },
            )
            sorted.map { it.first.id to group }
        }.flatten().toMap()
    }

    /** The edition group containing [gameId], or null when the game has no related editions. */
    fun groupOf(gameId: String): EditionGroup? = groups[gameId]

    /** True when [gameId] belongs to a group with at least two members. */
    fun hasEditions(gameId: String): Boolean = groups.containsKey(gameId)

    private data class ParsedStem(
        val baseTitle: String,
        val regionLabels: List<String>,
        val nonRegionTags: List<String>,
    )

    /**
     * Parse a filename stem into base title, region labels, and non-region tags.
     * Returns null when delimiters are unmatched/mismatched, when the base title
     * is empty after tag stripping (no identifiable title), or when a tag has
     * empty comma-separated parts (e.g. `(USA,)`).
     */
    private fun parseStem(stem: String): ParsedStem? {
        val tags = TAG_REGEX.findAll(stem).map { it.value.trim() }.toList()
        val baseTitle = stem.replace(TAG_REGEX, "").trim()
        // Reject stems with leftover delimiters: unmatched or mismatched pairs.
        if (baseTitle.any { it == '(' || it == ')' || it == '[' || it == ']' }) return null
        // Reject stems with no identifiable title beyond tags.
        if (baseTitle.isEmpty()) return null
        val regionLabels = mutableListOf<String>()
        val nonRegionTags = mutableListOf<String>()
        for (tag in tags) {
            val inner = tag.substring(1, tag.length - 1).trim()
            if (inner.isEmpty()) continue
            val parts = inner.split(",").map { it.trim() }
            // Reject tags with empty comma-separated parts: `(USA,)`, `(,USA)`, `(A,,B)`.
            if (parts.any { it.isEmpty() }) {
                nonRegionTags += foldEditionText(inner)
                continue
            }
            val labels = parts.mapNotNull { REGION_TOKENS[foldEditionText(it)] }
            if (labels.size == parts.size) {
                regionLabels += labels
            } else {
                nonRegionTags += foldEditionText(inner)
            }
        }
        return ParsedStem(baseTitle, regionLabels, nonRegionTags)
    }

    private companion object {
        // Only balanced pairs: `(...)` with no nested parens, `[...]` with no nested brackets.
        val TAG_REGEX = Regex("""\s*(?:\([^()]*\)|\[[^\[\]]*\])""")
        /**
         * Collision-free encoding of non-region tags. Length-prefixing ensures
         * `["a,b"]` (one tag) never conflates with `["a", "b"]` (two tags).
         */
        fun encodeTags(tags: List<String>): String =
            tags.joinToString("") { "${it.length}:$it" }

        /**
         * Well-known region tokens from No-Intro / Redump / GoodTools naming conventions.
         * Bare `NTSC` and `PAL` are deliberately excluded: they are ambiguous between
         * regional variants (NTSC-U vs NTSC-J, PAL-A vs PAL-E).
         */
        val REGION_TOKENS = mapOf(
            "usa" to "USA", "us" to "USA", "u.s." to "USA", "u.s.a." to "USA",
            "ntsc-u" to "USA", "ntsc-u/c" to "USA",
            "europe" to "Europe", "eur" to "Europe", "eu" to "Europe",
            "japan" to "Japan", "jpn" to "Japan", "jap" to "Japan", "jp" to "Japan",
            "ntsc-j" to "Japan",
            "world" to "World",
            "asia" to "Asia",
            "australia" to "Australia", "aus" to "Australia",
            "brazil" to "Brazil",
            "canada" to "Canada",
            "china" to "China",
            "france" to "France",
            "germany" to "Germany",
            "italy" to "Italy",
            "korea" to "Korea",
            "netherlands" to "Netherlands",
            "spain" to "Spain",
            "sweden" to "Sweden",
            "uk" to "UK", "united kingdom" to "UK",
            "taiwan" to "Taiwan",
            "hong kong" to "Hong Kong",
            "russia" to "Russia",
        )
    }
}
