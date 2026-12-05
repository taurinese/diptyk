package dev.diptyk.launcher.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String,
)

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String) : UpdateCheckResult()
    data object NoReleasePublished : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

fun interface ReleaseFetcher {
    /** Returns pair of (httpStatusCode, responseBodyOrNull). */
    fun fetch(url: String): Pair<Int, String?>
}

/**
 * Checks GitHub Releases for a newer dip/tyk APK, validates download origin,
 * and builds an Android FileProvider install intent.
 */
class AppUpdateChecker(
    private val latestReleaseUrl: String = DEFAULT_LATEST_RELEASE_URL,
    private val fetcher: ReleaseFetcher = HttpReleaseFetcher,
) {

    fun checkForUpdate(currentVersion: String): UpdateCheckResult {
        val (code, body) = runCatching { fetcher.fetch(latestReleaseUrl) }
            .getOrElse { return UpdateCheckResult.Error(it.message ?: "Erreur réseau") }

        if (code == HttpURLConnection.HTTP_NOT_FOUND) {
            return UpdateCheckResult.NoReleasePublished
        }
        if (code != HttpURLConnection.HTTP_OK || body.isNullOrBlank()) {
            return UpdateCheckResult.Error("GitHub HTTP $code")
        }

        val info = parseReleaseJson(body) ?: return UpdateCheckResult.NoReleasePublished
        val apkUrl = info.apkDownloadUrl
        if (apkUrl == null || !isTrustedApkUrl(apkUrl)) {
            return UpdateCheckResult.NoReleasePublished
        }
        return if (isNewer(info.tagName, currentVersion)) {
            UpdateCheckResult.UpdateAvailable(info)
        } else {
            UpdateCheckResult.UpToDate(currentVersion)
        }
    }

    fun downloadApk(url: String, destFile: File): Result<File> {
        if (!isTrustedApkUrl(url)) {
            return Result.failure(IllegalArgumentException("Untrusted APK URL: $url"))
        }
        return runCatching {
            destFile.parentFile?.mkdirs()
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "diptyk-updater")
            }
            try {
                if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("Download HTTP ${conn.responseCode}")
                }
                val tmp = File(destFile.parentFile, "${destFile.name}.part")
                conn.inputStream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!tmp.renameTo(destFile)) {
                    tmp.copyTo(destFile, overwrite = true)
                    tmp.delete()
                }
                destFile
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        const val DEFAULT_LATEST_RELEASE_URL =
            "https://api.github.com/repos/taurinese/diptyk/releases/latest"

        private val TRUSTED_PREFIXES = listOf(
            "https://github.com/",
            "https://objects.githubusercontent.com/",
            "https://release-assets.githubusercontent.com/",
        )

        fun isTrustedApkUrl(url: String): Boolean =
            TRUSTED_PREFIXES.any { url.startsWith(it, ignoreCase = true) }

        fun parseReleaseJson(json: String): ReleaseInfo? {
            return runCatching {
                val root = JSONObject(json)
                val tag = root.optString("tag_name", "").trim()
                if (tag.isEmpty()) return null
                val htmlUrl = root.optString("html_url", "")
                val assets = root.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val item = assets.optJSONObject(i) ?: continue
                        val name = item.optString("name", "")
                        val download = item.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && download.isNotEmpty()) {
                            apkUrl = download
                            break
                        }
                    }
                }
                ReleaseInfo(tagName = tag, apkDownloadUrl = apkUrl, htmlUrl = htmlUrl)
            }.getOrNull()
        }

        fun isNewer(remoteTag: String, currentVersion: String): Boolean {
            val remote = parseSemVer(remoteTag) ?: return false
            val current = parseSemVer(currentVersion) ?: return false
            for (i in 0..2) {
                if (remote[i] != current[i]) return remote[i] > current[i]
            }
            return false
        }

        private fun parseSemVer(raw: String): IntArray? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
            val parts = cleaned.split('.')
            if (parts.isEmpty()) return null
            val major = parts.getOrNull(0)?.toIntOrNull() ?: return null
            val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
            val patch = parts.getOrNull(2)?.toIntOrNull() ?: 0
            return intArrayOf(major, minor, patch)
        }

        fun buildInstallIntent(context: Context, apkFile: File): Intent {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }
}

object HttpReleaseFetcher : ReleaseFetcher {
    override fun fetch(url: String): Pair<Int, String?> {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "diptyk-updater")
        }
        return try {
            val code = conn.responseCode
            val body = if (code == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
            code to body
        } finally {
            conn.disconnect()
        }
    }
}
