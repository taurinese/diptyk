package dev.diptyk.launcher.wifidrop

import android.graphics.BitmapFactory
import dev.diptyk.launcher.library.SystemId
import java.io.File
import java.io.IOException

/** Only sidecars of games already present at an internal system root are eligible. */
internal object CoverImport {
    const val MAX_BYTES = 4L * 1024 * 1024
    private val mimeTypes = mapOf("png" to "image/png", "webp" to "image/webp",
        "jpg" to "image/jpeg", "jpeg" to "image/jpeg")

    fun accepts(name: String) = name.substringAfterLast('.', "").lowercase() in mimeTypes

    fun conflictingFormat(target: File): String? = mimeTypes.keys.firstOrNull { ext ->
        ext != target.extension && target.resolveSibling("${target.nameWithoutExtension}.$ext").isFile
    }

    fun route(root: File, name: String, target: String?): RouteDecision {
        val base = name.substringBeforeLast('.')
        val candidates = SystemId.entries.filter { system ->
            val dir = File(root, "ROMs/${system.folderName}")
            dir.isDirectory && RomExtensionRouter.acceptedExtensions(system).any { ext ->
                File(dir, "$base.$ext").isFile || File(dir, "$base.${ext.uppercase()}").isFile
            }
        }
        val ext = name.substringAfterLast('.')
        if (candidates.isEmpty()) return RouteDecision.Unsupported(ext)
        val system = if (target.isNullOrBlank()) {
            candidates.singleOrNull() ?: return RouteDecision.Ambiguous(candidates)
        } else {
            candidates.find { it.folderName.equals(target, ignoreCase = true) }
                ?: return RouteDecision.InvalidTarget(ext, target, candidates)
        }
        return RouteDecision.Direct("ROMs/${system.folderName}", system)
    }

    /** Decode a thumbnail as well as bounds so a filename alone never authorizes replacement. */
    fun validate(temp: File, extension: String) {
        if (temp.length() !in 1..MAX_BYTES) throw IOException("Invalid artwork size")
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(temp.path, opts)
        if (opts.outWidth !in 1..8192 || opts.outHeight !in 1..8192 || opts.outMimeType != mimeTypes[extension]) {
            throw IOException("Invalid artwork format")
        }
        opts.inJustDecodeBounds = false
        opts.inSampleSize = 1
        while (maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize > 256) {
            opts.inSampleSize *= 2
        }
        val preview = BitmapFactory.decodeFile(temp.path, opts) ?: throw IOException("Invalid artwork")
        preview.recycle()
    }
}
