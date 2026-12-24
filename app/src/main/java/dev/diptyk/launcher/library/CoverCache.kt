package dev.diptyk.launcher.library

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

fun interface CoverDownloader {
    fun download(url: String): ByteArray?
}

class CoverCache(
    private val cacheRoot: File,
    private val details: (String) -> GameMetadata? = { null },
    private val downloader: CoverDownloader = HttpCoverDownloader,
) {

    constructor(root: File, downloader: CoverDownloader) : this(root, { null }, downloader)

    /**
     * Checks local sidecar images and the on-disk cover cache without any network I/O.
     */
    fun resolveLocalOnly(game: GameEntry, metadata: GameMetadata? = details(game.id)): File? {
        metadata?.coverOverridePath?.let { path ->
            val custom = File(path)
            if (custom.isAbsolute && custom.isFile && custom.canRead() && custom.length() > 0) return custom
        }
        findLocalSidecar(game)?.let { return it }
        val cached = cachedFileFor(game)
        return if (cached.exists() && cached.length() > 0L) cached else null
    }

    fun resolveCover(game: GameEntry, metadata: GameMetadata? = details(game.id)): File? =
        resolveLocalOnly(game, metadata) ?: resolveWithCandidates(game, listOf(game.rawFileName))

    fun resolveWithCandidates(game: GameEntry, candidates: List<String>): File? {
        resolveLocalOnly(game)?.let { return it }

        val repo = SystemRegistry.specFor(game.systemId).libretroThumbRepo ?: return null
        val targetDir = File(cacheRoot, game.systemId.folderName)
        val cached = cachedFileFor(game)

        for (candidate in candidates) {
            val url = buildLibretroUrl(repo, candidate)
            val bytes = runCatching { downloader.download(url) }.getOrNull()
            if (bytes != null && bytes.isNotEmpty()) {
                targetDir.mkdirs()
                val tmpFile = File(targetDir, "${sanitizeKey(game.rawFileName)}.tmp")
                tmpFile.writeBytes(bytes)
                if (!tmpFile.renameTo(cached)) {
                    cached.writeBytes(bytes)
                    tmpFile.delete()
                }
                return cached
            }
        }
        return null
    }

    private fun cachedFileFor(game: GameEntry): File {
        val targetDir = File(cacheRoot, game.systemId.folderName)
        return File(targetDir, "${sanitizeKey(game.rawFileName)}.png")
    }

    private fun findLocalSidecar(game: GameEntry): File? {
        val parent = game.romFile.parentFile ?: return null
        val base = game.romFile.nameWithoutExtension
        for (ext in listOf("png", "jpg", "jpeg", "webp")) {
            val candidate = File(parent, "$base.$ext")
            if (candidate.exists() && candidate.length() > 0L) return candidate
        }
        return null
    }

    companion object {
        fun buildLibretroUrl(repo: String, rawFileName: String): String {
            val encoded = URLEncoder.encode(rawFileName, "UTF-8").replace("+", "%20")
            return "https://raw.githubusercontent.com/libretro-thumbnails/$repo/master/Named_Boxarts/$encoded.png"
        }

        private fun sanitizeKey(name: String): String =
            name.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
    }
}

object HttpCoverDownloader : CoverDownloader {
    override fun download(url: String): ByteArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "diptyk/0.3")
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { it.readBytes() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
