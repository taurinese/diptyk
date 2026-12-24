package dev.diptyk.launcher.wifidrop

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException

/** One instance per paired session. All network and long disk writes occur outside the lock. */
internal class ResumableImports {
    data class Request(val destination: File, val size: Long, val collision: String?)
    data class Reply(val body: String, val saved: File? = null, val status: Int = 200)
    private class Partial(val request: Request, val file: File, var busy: Boolean = false)
    private val pending = mutableMapOf<String, Partial>()
    private val completed = linkedMapOf<String, Request>()
    private var closed = false

    @Synchronized fun close() {
        closed = true
        pending.values.forEach { it.file.delete() }
        pending.clear()
        completed.clear()
    }

    @Synchronized fun cancel(id: String) {
        pending.remove(id)?.file?.delete()
    }

    @Synchronized fun probe(id: String, request: Request): Reply {
        if (closed) throw IOException("Session closed")
        completed[id]?.let { return if (it == request) complete() else conflict("changed") }
        pending[id]?.let {
            if (it.request != request || it.busy) return conflict("changed")
            return offset(it.file.length())
        }
        if (request.destination.exists() && request.collision == null) return conflict("duplicate")
        if (pending.size >= 4) return conflict("limit")
        val dir = request.destination.parentFile!!
        dir.mkdirs()
        if (request.size !in 1..dir.usableSpace) throw IOException("Insufficient space")
        pending[id] = Partial(request, File.createTempFile(".diptyk-", ".part", dir))
        return offset(0)
    }

    fun receive(
        id: String, request: Request, offset: Long, length: Long, input: InputStream,
        progress: (Int) -> Unit,
    ): Reply {
        val (partial, stream) = synchronized(this) {
            val part = pending[id] ?: return conflict("expired")
            if (part.busy || part.request != request || offset != part.file.length() ||
                length <= 0 || length != request.size - offset) return conflict("changed")
            val output = java.io.FileOutputStream(part.file, true)
            part.busy = true
            part to output
        }
        try {
            stream.use { out ->
                val buffer = ByteArray(65536)
                var written = offset
                var last = -1
                while (written < request.size) {
                    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), request.size - written).toInt())
                    if (count < 0) throw IOException("Interrupted body")
                    if (synchronized(this) { pending[id] !== partial }) throw InterruptedIOException()
                    out.write(buffer, 0, count)
                    written += count
                    val percent = (100.0 * written / request.size).toInt().coerceAtMost(99)
                    if (percent > last) {
                        progress(percent)
                        last = percent
                    }
                }
                out.fd.sync()
            }
            synchronized(this) {
                if (pending[id] !== partial || partial.file.length() != request.size) throw InterruptedIOException()
                val saved = ImportFile.publish(partial.file, request.destination, request.collision)
                    ?: return conflict("duplicate")
                completed[id] = request
                if (completed.size > 32) completed.remove(completed.keys.first())
                pending.remove(id)
                return complete(saved)
            }
        } finally {
            synchronized(this) {
                partial.busy = false
                // A failed sync or publication must never be treated as a successful retry.
                if (pending[id] === partial && partial.file.length() >= request.size) cancel(id)
            }
        }
    }

    private fun offset(bytes: Long) = Reply("""{"offset":$bytes}""")
    private fun complete(file: File? = null) = Reply("""{"complete":true}""", file)
    private fun conflict(error: String) = Reply("""{"error":"$error"}""", status = 409)
}
