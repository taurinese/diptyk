package dev.diptyk.launcher.library

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/** Resolve against this walk's exact paths only. Never open a path supplied by a descriptor. */
internal object DiscReferences {
    private const val MAX_BYTES = 64 * 1024
    private val cueFile = Regex(
        """FILE\s+(?:"([^"]+)"|([^"\s]+))\s+(BINARY|MOTOROLA|WAVE|AIFF|MP3)""",
        RegexOption.IGNORE_CASE,
    )

    /** Null means the whole descriptor failed, so none of its children may be hidden. */
    fun read(file: File, path: String, targets: Map<String, File>): Set<String>? {
        try {
            val text = readSmallText(file) ?: return null
            val prefix = path.removeSuffix(file.name)
            val cue = file.extension.equals("cue", ignoreCase = true)
            val references = mutableSetOf<String>()
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith('#')) continue
                val name = if (cue) {
                    if (!line.startsWith("FILE", ignoreCase = true)) continue
                    val match = cueFile.matchEntire(line) ?: return null
                    match.groupValues[1].ifEmpty { match.groupValues[2] }
                } else {
                    line
                }
                val relative = safeRelativePath(name) ?: return null
                val key = prefix + relative
                val target = targets[key] ?: return null
                if (!target.canRead() || !Files.isRegularFile(target.toPath(), LinkOption.NOFOLLOW_LINKS)) return null
                references += key
            }
            return references.takeIf { it.isNotEmpty() }
        } catch (_: IOException) {
            return null
        } catch (_: SecurityException) {
            return null
        }
    }

    private fun safeRelativePath(name: String): String? {
        if (':' in name || name.any { it.isISOControl() }) return null
        val parts = name.replace('\\', '/').split('/')
        if (parts.any { it.isEmpty() || it == ".." } || parts.last() == ".") return null
        return parts.filterNot { it == "." }.joinToString("/")
    }

    private fun readSmallText(file: File): String? {
        val size = file.length()
        if (size !in 1..MAX_BYTES.toLong()) return null
        val bytes = ByteArray(size.toInt())
        DataInputStream(Files.newInputStream(file.toPath(), LinkOption.NOFOLLOW_LINKS)).use {
            it.readFully(bytes)
            if (it.read() != -1) return null // Grew while scanning.
        }
        if (0.toByte() in bytes) return null
        return bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
    }
}
