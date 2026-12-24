package dev.diptyk.launcher.library

import java.io.File
import java.nio.file.Files

data class GameEntry(
    val id: String,
    val systemId: SystemId,
    val title: String,
    val rawFileName: String,
    val romFile: File,
    /** Path of the ROM relative to its system folder, `/` separated (e.g. `backup/F-Zero GX.rvz`). */
    val relativePath: String = romFile.name,
)

/** Outcome of scanning one root or one system folder. */
enum class ScanStatus {
    /** Directory read successfully and produced at least one game. */
    SCANNED,

    /** Path does not exist. */
    MISSING,

    /** Path exists but is a regular file, not a directory. */
    NOT_A_DIRECTORY,

    /** Directory exists but cannot be listed (permissions, detached storage). */
    INACCESSIBLE,

    /** Directory is readable but holds nothing playable. */
    EMPTY,

    /** Directory holds files but none with an extension the system supports. */
    UNSUPPORTED,

    /** Root was already covered by an earlier root; it was not scanned again. */
    DUPLICATE,
}

/** Entry skipped while walking a system folder, kept for diagnostics. */
enum class ScanIssueKind {
    HIDDEN,
    SYMLINK,
    CYCLE,
    DUPLICATE_PATH,
    UNREADABLE_DIRECTORY,
}

data class ScanIssue(val kind: ScanIssueKind, val path: String)

data class SystemScanReport(
    val systemId: SystemId,
    val directories: List<String>,
    val status: ScanStatus,
    val gameCount: Int,
    val unsupportedFiles: List<String> = emptyList(),
    val issues: List<ScanIssue> = emptyList(),
)

data class RootScanReport(
    val path: String,
    val canonicalPath: String?,
    val status: ScanStatus,
    val gameCount: Int,
    val duplicateOf: String? = null,
    val systemFolders: List<String> = emptyList(),
    val systems: List<SystemScanReport> = emptyList(),
    val issues: List<ScanIssue> = emptyList(),
)

/**
 * Structured result of a scan: the games plus why each root/system folder produced none.
 *
 * [issues] aggregates root-level and per-system skip records.
 */
data class ScanReport(
    val games: List<GameEntry>,
    val roots: List<RootScanReport>,
) {
    val issues: List<ScanIssue>
        get() = roots.flatMap { root -> root.issues + root.systems.flatMap { it.issues } }
}

/**
 * Recursive ROM scanner over one or more roots.
 *
 * A root is either a library root holding `<systemId>` folders (`/sdcard/ROMs`) or a system folder
 * itself (`/sdcard/ROMs/ps2`). Within a system folder subdirectories are walked recursively while
 * hidden entries, symlinks and already visited directories are skipped.
 *
 * Ids are `"<systemId>:<stem>"` (the historical format) whenever that is unambiguous. Colliding stems
 * are disambiguated by subfolder, then extension, then root, so favorites and playtime keyed by id
 * stay stable for anything that was already unique.
 */
class RomScanner(roots: List<File>) {

    constructor(romsRoot: File) : this(listOf(romsRoot))

    constructor() : this(DEFAULT_ROOTS)

    val roots: List<File> = roots.toList()

    fun scanAll(): List<GameEntry> = scan().games

    fun scanSystem(systemId: SystemId): List<GameEntry> =
        scanInternal(listOf(SystemRegistry.specFor(systemId))).games

    /** Full scan with per-root and per-system diagnostics. */
    fun scan(): ScanReport = scanInternal(SystemRegistry.all)

    private fun scanInternal(specs: List<SystemSpec>): ScanReport {
        val state = ScanState()
        val reports = roots.mapIndexed { index, root -> scanRoot(root, index, specs, state) }
        return ScanReport(games = state.toGames(specs), roots = reports)
    }

    private fun scanRoot(root: File, index: Int, specs: List<SystemSpec>, state: ScanState): RootScanReport {
        val path = root.absolutePath

        if (!root.exists()) {
            return RootScanReport(path, null, ScanStatus.MISSING, gameCount = 0)
        }
        if (!root.isDirectory) {
            return RootScanReport(path, canonicalOf(root), ScanStatus.NOT_A_DIRECTORY, gameCount = 0)
        }

        val canonical = canonicalOf(root)
        if (canonical != null && !state.markRootSeen(canonical)) {
            val firstSeen = state.firstRootPath(canonical)
            return RootScanReport(
                path = path,
                canonicalPath = canonical,
                status = ScanStatus.DUPLICATE,
                gameCount = 0,
                duplicateOf = firstSeen,
            )
        }
        canonical?.let { state.rememberRoot(it, path) }

        if (!root.canRead()) {
            return RootScanReport(path, canonical, ScanStatus.INACCESSIBLE, gameCount = 0)
        }

        val rootIssues = mutableListOf<ScanIssue>()
        val systemDirs = resolveSystemDirs(root, rootIssues)
        val sawEntry = root.list()?.isNotEmpty()
            ?: return RootScanReport(path, canonical, ScanStatus.INACCESSIBLE, 0)

        var totalGames = 0
        val systems = specs.map { spec ->
            val dir = systemDirs[spec.id]
            val report = scanSystemFolder(spec, dir, index, state)
            totalGames += report.gameCount
            report
        }

        val status = when {
            totalGames > 0 -> ScanStatus.SCANNED
            systems.any { it.status == ScanStatus.INACCESSIBLE } -> ScanStatus.INACCESSIBLE
            systems.any { it.status == ScanStatus.UNSUPPORTED } -> ScanStatus.UNSUPPORTED
            !sawEntry -> ScanStatus.EMPTY
            systemDirs.isEmpty() -> ScanStatus.UNSUPPORTED
            else -> ScanStatus.EMPTY
        }

        return RootScanReport(
            path = path,
            canonicalPath = canonical,
            status = status,
            gameCount = totalGames,
            systemFolders = systemDirs.values.map { it.absolutePath }.sorted(),
            systems = systems,
            issues = rootIssues,
        )
    }

    private fun resolveSystemDirs(root: File, issues: MutableList<ScanIssue>): Map<SystemId, File> {
        SystemRegistry.byFolderName(root.name)?.let { spec -> return mapOf(spec.id to root) }

        val children = root.listFiles() ?: return emptyMap()
        val found = LinkedHashMap<SystemId, File>()
        for (child in children.sortedBy { it.name }) {
            if (child.name.startsWith(".")) {
                issues += ScanIssue(ScanIssueKind.HIDDEN, child.absolutePath)
                continue
            }
            if (isSymlink(child)) {
                issues += ScanIssue(ScanIssueKind.SYMLINK, child.absolutePath)
                continue
            }
            if (!child.isDirectory) continue
            val spec = SystemRegistry.byFolderName(child.name) ?: continue
            found.putIfAbsent(spec.id, child)
        }
        return found
    }

    private fun scanSystemFolder(
        spec: SystemSpec,
        dir: File?,
        rootIndex: Int,
        state: ScanState,
    ): SystemScanReport {
        if (dir == null) {
            return SystemScanReport(spec.id, emptyList(), ScanStatus.MISSING, gameCount = 0)
        }
        val canonicalDir = canonicalOf(dir)
        val directories = listOf(canonicalDir ?: dir.absolutePath)

        if (!dir.exists()) {
            return SystemScanReport(spec.id, directories, ScanStatus.MISSING, gameCount = 0)
        }
        if (!dir.isDirectory) {
            return SystemScanReport(spec.id, directories, ScanStatus.NOT_A_DIRECTORY, gameCount = 0)
        }
        if (!dir.canRead()) {
            return SystemScanReport(spec.id, directories, ScanStatus.INACCESSIBLE, gameCount = 0)
        }

        val accumulator = SystemAccumulator(rootIndex)
        walk(spec, dir, "", accumulator, state)
        accumulator.groupDiscs(dir)
        state.collect(accumulator.games)

        val status = when {
            accumulator.games.isNotEmpty() -> ScanStatus.SCANNED
            accumulator.issues.any { it.kind == ScanIssueKind.UNREADABLE_DIRECTORY } -> ScanStatus.INACCESSIBLE
            accumulator.filesSeen == 0 -> ScanStatus.EMPTY
            else -> ScanStatus.UNSUPPORTED
        }

        return SystemScanReport(
            systemId = spec.id,
            directories = directories,
            status = status,
            gameCount = accumulator.games.size,
            unsupportedFiles = accumulator.unsupported.sorted(),
            issues = accumulator.issues,
        )
    }

    private fun walk(
        spec: SystemSpec,
        startDir: File,
        prefix: String,
        accumulator: SystemAccumulator,
        state: ScanState,
    ) {
        val visited = mutableSetOf<String>()
        canonicalOf(startDir)?.let { visited += it }

        val queue = mutableListOf(startDir to prefix)
        var head = 0
        while (head < queue.size) {
            val (dir, dirPrefix) = queue[head++]
            val children = dir.listFiles()
            if (children == null) {
                accumulator.issues += ScanIssue(ScanIssueKind.UNREADABLE_DIRECTORY, dir.absolutePath)
                continue
            }
            for (child in children.sortedBy { it.name }) {
                val childPath = "$dirPrefix${child.name}"
                if (child.name.startsWith(".")) {
                    accumulator.issues += ScanIssue(ScanIssueKind.HIDDEN, child.absolutePath)
                    continue
                }
                if (isSymlink(child)) {
                    accumulator.issues += ScanIssue(ScanIssueKind.SYMLINK, child.absolutePath)
                    continue
                }
                if (child.isDirectory) {
                    val canonical = canonicalOf(child)
                    if (canonical == null) {
                        accumulator.issues += ScanIssue(ScanIssueKind.UNREADABLE_DIRECTORY, child.absolutePath)
                        continue
                    }
                    if (!visited.add(canonical)) {
                        accumulator.issues += ScanIssue(ScanIssueKind.CYCLE, child.absolutePath)
                        continue
                    }
                    if (!child.canRead()) {
                        accumulator.issues += ScanIssue(ScanIssueKind.UNREADABLE_DIRECTORY, child.absolutePath)
                        continue
                    }
                    queue += child to "$childPath/"
                    continue
                }
                if (!child.isFile) continue

                accumulator.filesSeen++
                if (child.extension.lowercase() !in spec.extensions) {
                    accumulator.unsupported += childPath
                    continue
                }
                val canonical = canonicalOf(child) ?: child.absolutePath
                if (!state.markFileSeen(canonical)) {
                    accumulator.issues += ScanIssue(ScanIssueKind.DUPLICATE_PATH, child.absolutePath)
                    continue
                }
                accumulator.games += CandidateGame(
                    systemId = spec.id,
                    rootIndex = accumulator.rootIndex,
                    file = child,
                    relativePath = childPath,
                )
            }
        }
    }

    private class SystemAccumulator(val rootIndex: Int) {
        val games = mutableListOf<CandidateGame>()
        val unsupported = mutableListOf<String>()
        val issues = mutableListOf<ScanIssue>()
        var filesSeen = 0

        /** Group after the complete walk, before counting games or assigning IDs. */
        fun groupDiscs(dir: File) {
            if (games.none { it.extension == "cue" || it.extension == "m3u" }) return
            val hidden = mutableSetOf<String>()
            val discs = games.asSequence()
                .filter { it.extension != "m3u" && it.extension != "cue" }
                .associateTo(mutableMapOf()) { it.relativePath to it.file }

            val cues = games.filter { it.extension == "cue" }
            if (cues.isNotEmpty()) {
                val tracks = discs.filterTo(mutableMapOf()) { it.value.extension.equals("iso", ignoreCase = true) }
                for (path in unsupported) {
                    if (path.substringAfterLast('.').lowercase() in TRACK_EXTENSIONS) tracks[path] = dir.resolve(path)
                }
                for (cue in cues) {
                    // Unverified CUEs stay visible as before, but cannot claim tracks or join playlists.
                    val refs = DiscReferences.read(cue.file, cue.relativePath, tracks) ?: continue
                    discs[cue.relativePath] = cue.file
                    hidden += refs
                }
                unsupported.removeAll(hidden)
            }

            for (playlist in games) {
                if (playlist.extension != "m3u") continue
                val refs = DiscReferences.read(playlist.file, playlist.relativePath, discs)
                if (refs == null) {
                    unsupported += playlist.relativePath
                    hidden += playlist.relativePath
                } else {
                    hidden += refs
                }
            }
            games.removeAll { it.relativePath in hidden }
        }
    }

    private class CandidateGame(
        val systemId: SystemId,
        val rootIndex: Int,
        val file: File,
        val relativePath: String,
    ) {
        val stem: String = file.nameWithoutExtension
        val extension: String = file.extension.lowercase()
        val relativeStem: String = stripExtension(relativePath)
    }

    /** Mutable state shared by all roots of one scan. */
    private class ScanState {
        private val rootPaths = mutableSetOf<String>()
        private val firstRootByPath = mutableMapOf<String, String>()
        private val filePaths = mutableSetOf<String>()
        private val candidates = mutableListOf<CandidateGame>()

        fun markRootSeen(canonicalPath: String): Boolean = rootPaths.add(canonicalPath)

        fun rememberRoot(canonicalPath: String, path: String) {
            firstRootByPath.putIfAbsent(canonicalPath, path)
        }

        fun firstRootPath(canonicalPath: String): String? = firstRootByPath[canonicalPath]

        fun markFileSeen(canonicalPath: String): Boolean = filePaths.add(canonicalPath)

        fun collect(games: List<CandidateGame>) {
            candidates += games
        }

        fun toGames(specs: List<SystemSpec>): List<GameEntry> {
            val order = specs.withIndex().associate { (index, spec) -> spec.id to index }
            return candidates
                .sortedWith(compareBy({ it.systemId.ordinal }, { it.rootIndex }, { it.relativePath }))
                .let(::assignIds)
                .sortedWith(
                    compareBy(
                        { order[it.systemId] ?: Int.MAX_VALUE },
                        { it.title.lowercase() },
                        { it.id },
                    ),
                )
        }
    }

    companion object {
        val DEFAULT_ROOTS: List<File> = listOf(File("/sdcard/ROMs"))

        private val TRACK_EXTENSIONS = setOf("bin", "wav", "aiff", "mp3")

        private val TAG_REGEX = Regex("""\s*[\(\[][^\)\]]*[\)\]]""")

        fun cleanDisplayTitle(rawName: String): String {
            val stripped = rawName.replace(TAG_REGEX, "").trim()
            return stripped.ifEmpty { rawName.trim() }
        }

        /**
         * Assigns a unique id to each candidate, preferring the historical `system:stem` form and
         * only qualifying entries that would otherwise collide.
         */
        private fun assignIds(candidates: List<CandidateGame>): List<GameEntry> {
            val ids = mutableMapOf<CandidateGame, String>()
            val used = mutableSetOf<String>()
            val tiers: List<(CandidateGame) -> String> = listOf(
                { "${it.systemId.folderName}:${it.stem}" },
                { "${it.systemId.folderName}:${it.relativeStem}" },
                { "${it.systemId.folderName}:${it.relativeStem}.${it.extension}" },
                { "${it.systemId.folderName}:@${it.file.canonicalPath}" },
            )

            for (tier in tiers) {
                val pending = candidates.filterNot { it in ids }
                if (pending.isEmpty()) break
                val counts = pending.groupingBy(tier).eachCount()
                for (candidate in pending) {
                    val id = tier(candidate)
                    if (counts[id] == 1 && used.add(id)) ids[candidate] = id
                }
            }

            var suffix = 2
            for (candidate in candidates) {
                if (candidate !in ids) {
                    var key: String
                    do {
                        key = "${candidate.systemId.folderName}:${candidate.relativeStem}#${suffix++}"
                    } while (!used.add(key))
                    ids[candidate] = key
                }
            }

            return candidates.map { candidate ->
                GameEntry(
                    id = ids.getValue(candidate),
                    systemId = candidate.systemId,
                    title = cleanDisplayTitle(candidate.stem),
                    rawFileName = candidate.stem,
                    romFile = candidate.file,
                    relativePath = candidate.relativePath,
                )
            }
        }

        private fun stripExtension(relativePath: String): String {
            val dot = relativePath.lastIndexOf('.')
            val slash = relativePath.lastIndexOf('/')
            return if (dot > slash) relativePath.substring(0, dot) else relativePath
        }

        private fun canonicalOf(file: File): String? =
            runCatching { file.canonicalPath }.getOrNull()

        private fun isSymlink(file: File): Boolean =
            runCatching { Files.isSymbolicLink(file.toPath()) }.getOrDefault(false)
    }
}
