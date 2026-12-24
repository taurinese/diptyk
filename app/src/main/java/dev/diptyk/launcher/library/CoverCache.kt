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

    fun resolveWithCandidates(game: GameEntry, candidates: List<String>, checkActive: () -> Unit = {}): File? {
        resolveLocalOnly(game)?.let { return it }

        val repo = SystemRegistry.specFor(game.systemId).libretroThumbRepo ?: return null
        val targetDir = File(cacheRoot, game.systemId.folderName)
        val cached = cachedFileFor(game)

        for (candidate in candidates) {
            checkActive()
            val url = buildLibretroUrl(repo, candidate)
            val bytes = try {
                downloader.download(url)
            } catch (_: java.io.IOException) {
                null
            }
            checkActive()
            if (bytes != null && bytes.isNotEmpty()) {
                targetDir.mkdirs()
                val tmpFile = File.createTempFile("cover-", ".part", targetDir)
                try {
                    tmpFile.writeBytes(bytes)
                    checkActive()
                    if (!tmpFile.renameTo(cached)) return null
                } finally {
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
    private const val MAX_BYTES = 4 * 1024 * 1024

    internal fun readBounded(input: java.io.InputStream, limit: Int): ByteArray? {
        val bytes = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size, limit - bytes.size() + 1))
            if (count < 0) return bytes.toByteArray()
            if (count == 0 || bytes.size() + count > limit) return null
            bytes.write(buffer, 0, count)
        }
    }

    override fun download(url: String): ByteArray? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4_000
            readTimeout = 6_000
            setRequestProperty("User-Agent", "diptyk/0.3")
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK && conn.contentLengthLong <= MAX_BYTES) {
                conn.inputStream.use { readBounded(it, MAX_BYTES) }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}
