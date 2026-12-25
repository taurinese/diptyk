package dev.diptyk.launcher.wifidrop

import java.io.File
import java.io.IOException
import java.io.InterruptedIOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

/** Stage on the destination volume. Only complete files become visible to the scanner. */
internal object ImportFile {
    fun receive(
        destination: File,
        input: InputStream,
        size: Long,
        collision: String? = null,
        crc: Long? = null,
        validate: (File) -> Unit = {},
        progress: ((Int) -> Unit)? = null,
        finish: (java.io.OutputStream) -> Unit = {},
    ): File? {
        val dir = destination.parentFile!!
        dir.mkdirs()
        if (size < 0 || size > dir.usableSpace) throw IOException("Invalid size or insufficient space")
        val temp = File.createTempFile(".diptyk-", ".part", dir)
        try {
            val checksum = crc?.let { CRC32() }
            temp.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var left = size
                var lastPercent = 0
                progress?.invoke(0)
                while (left > 0) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    val count = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (count < 0) throw IOException("Incomplete transfer")
                    out.write(buffer, 0, count)
                    checksum?.update(buffer, 0, count)
                    left -= count
                    if (progress != null) {
                        val percent = (100.0 * (size - left) / size).toInt().coerceAtMost(99)
                        if (percent > lastPercent) {
                            lastPercent = percent
                            progress(percent)
                        }
                    }
                }
                if (checksum?.value != crc) throw IOException("Archive checksum mismatch")
                finish(out)
                if (out.channel.size() == 0L) throw IOException("Empty file")
                out.fd.sync()
            }
            validate(temp)
            return publish(temp, destination, collision)
        } finally {
            temp.delete()
        }
    }

    @Synchronized
    private fun publish(temp: File, destination: File, collision: String?): File? {
        var target = destination
        var n = 2
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
        while (target.exists()) {
            when (collision) {
                "keep" -> target = File(destination.parentFile,
                    "${destination.nameWithoutExtension} (${n++}).${destination.extension}")
                "replace" -> {
                    Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING)
                    return destination
                }
                else -> return null
            }
        }
        Files.move(temp.toPath(), target.toPath())
        return target
    }
}
