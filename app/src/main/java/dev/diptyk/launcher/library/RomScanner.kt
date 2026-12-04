package dev.diptyk.launcher.library

import java.io.File

data class GameEntry(
    val id: String,
    val systemId: SystemId,
    val title: String,
    val rawFileName: String,
    val romFile: File,
)

class RomScanner(private val romsRoot: File = File("/sdcard/ROMs")) {

    fun scanAll(): List<GameEntry> {
        if (!romsRoot.exists() || !romsRoot.isDirectory) return emptyList()
        return SystemRegistry.all.flatMap { spec -> scanSystem(spec.id) }
    }

    fun scanSystem(systemId: SystemId): List<GameEntry> {
        val spec = SystemRegistry.specFor(systemId)
        val dir = File(romsRoot, spec.id.folderName)
        if (!dir.exists() || !dir.isDirectory) return emptyList()

        val files = dir.listFiles().orEmpty()
        return files
            .asSequence()
            .filter { it.isFile }
            .filter { !it.name.startsWith(".") }
            .filter { it.extension.lowercase() in spec.extensions }
            .map { file ->
                val rawName = file.nameWithoutExtension
                GameEntry(
                    id = "${systemId.folderName}:$rawName",
                    systemId = systemId,
                    title = cleanDisplayTitle(rawName),
                    rawFileName = rawName,
                    romFile = file,
                )
            }
            .sortedBy { it.title.lowercase() }
            .toList()
    }

    companion object {
        private val TAG_REGEX = Regex("""\s*[\(\[][^\)\]]*[\)\]]""")

        fun cleanDisplayTitle(rawName: String): String {
            val stripped = rawName.replace(TAG_REGEX, "").trim()
            return stripped.ifEmpty { rawName.trim() }
        }
    }
}
