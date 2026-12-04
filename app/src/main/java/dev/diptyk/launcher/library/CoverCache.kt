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
    private val downloader: CoverDownloader = HttpCoverDownloader,
) {

    fun resolveCover(game: GameEntry): File? {
        findLocalSidecar(game)?.let { return it }

        val targetDir = File(cacheRoot, game.systemId.folderName)
        val safeKey = sanitizeKey(game.rawFileName)
        val cached = File(targetDir, "$safeKey.png")
        if (cached.exists() && cached.length() > 0L) {
            return cached
        }

        val repo = SystemRegistry.specFor(game.systemId).libretroThumbRepo ?: return null
        val url = buildLibretroUrl(repo, game.rawFileName)
        val bytes = runCatching { downloader.download(url) }.getOrNull() ?: return null
        if (bytes.isEmpty()) return null

        targetDir.mkdirs()
        val tmpFile = File(targetDir, "$safeKey.tmp")
        tmpFile.writeBytes(bytes)
        if (!tmpFile.renameTo(cached)) {
            cached.writeBytes(bytes)
            tmpFile.delete()
        }
        return cached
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
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", "diptyk/0.1")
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
