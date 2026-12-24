package dev.diptyk.launcher.wifidrop

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

/**
 * One instance per paired session. All network and long disk writes occur outside the lock.
 *
 * Partial bytes are staged by [File.createTempFile] in the destination folder itself, so
 * publication stays a same-directory atomic move. A partial that no client has probed or
 * fed for [IDLE_TIMEOUT_MINUTES] is reclaimed lazily and never revived with its stale
 * bytes: the next probe of its id drops it and starts a fresh transfer from zero. A busy
 * partial — one whose transfer is actively streaming — is never reclaimed or expired.
 *
 * Partials left behind by an abrupt process death are hidden ".diptyk-*.part" files in
 * the destination folder that no live instance tracks any more. Cleaning them up
 * automatically is deliberately deferred: on shared external storage a file name is not
 * proof of ownership, and any prefix- or directory-based sweep risks destroying foreign
 * data or following planted links. Only partials this instance tracks are removed, on
 * cancellation, idle timeout and session stop. Untracked orphans are left in place for a
 * future owner-verified cleanup or manual removal.
 */
internal class ResumableImports(
    private val clock: () -> Long = System::nanoTime,
) {
    data class Request(val destination: File, val size: Long, val collision: String?)
    data class Reply(val body: String, val saved: File? = null, val status: Int = 200)
    private class Partial(val request: Request, val file: File, var lastActivity: Long, var busy: Boolean = false)
    private val pending = mutableMapOf<String, Partial>()
    private val completed = linkedMapOf<String, Request>()
    private var closed = false
    private val idleTimeoutNanos = TimeUnit.MINUTES.toNanos(IDLE_TIMEOUT_MINUTES)

    @Synchronized fun close() {
        closed = true
        pending.values.forEach { it.file.delete() }
        pending.clear()
        completed.clear()
    }

    /** Explicit outcomes: [complete] for a published upload, [cancelled] for a dropped partial, expired for an unknown id. */
    @Synchronized fun cancel(id: String): Reply {
        if (closed) throw IOException("Session closed")
        if (completed.containsKey(id)) return complete()
        val partial = pending.remove(id) ?: return conflict("expired")
        partial.file.delete()
        return cancelled()
    }

    @Synchronized fun probe(id: String, request: Request): Reply {
        if (closed) throw IOException("Session closed")
        completed[id]?.let { return if (it == request) complete() else conflict("changed") }
        reclaimExpired()
        pending[id]?.let {
            if (it.request != request) return conflict("changed")
            if (it.busy) return conflict("busy")
            it.lastActivity = clock()
            return offset(it.file.length())
        }
        if (request.destination.exists() && request.collision == null) return conflict("duplicate")
        if (pending.size >= MAX_PENDING) return limitReached()
        val dir = request.destination.parentFile!!
        dir.mkdirs()
        if (request.size !in 1..dir.usableSpace) throw IOException("Insufficient space")
        pending[id] = Partial(request, File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, dir), clock())
        return offset(0)
    }

    fun receive(
        id: String, request: Request, offset: Long, length: Long, input: InputStream,
        progress: (Int) -> Unit,
    ): Reply {
        val (partial, stream) = synchronized(this) {
            // The same expiry gate as probe: a direct offset write never revives stale bytes.
            reclaimExpired()
            val part = pending[id] ?: return conflict("expired")
            if (part.busy) return conflict("busy")
            if (part.request != request || offset != part.file.length() ||
                length <= 0 || length != request.size - offset) return conflict("changed")
            val output = java.io.FileOutputStream(part.file, true)
            part.busy = true
            part.lastActivity = clock()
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
                    val alive = synchronized(this) {
                        if (pending[id] !== partial) false
                        else {
                            partial.lastActivity = clock()
                            true
                        }
                    }
                    if (!alive) throw InterruptedIOException()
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

    /** Lazy expiry: drops only inactive partials, never an upload that is currently streaming. */
    private fun reclaimExpired() {
        val now = clock()
        val iterator = pending.entries.iterator()
        while (iterator.hasNext()) {
            val partial = iterator.next().value
            if (!partial.busy && now - partial.lastActivity >= idleTimeoutNanos) {
                partial.file.delete()
                iterator.remove()
            }
        }
    }

    private fun offset(bytes: Long) = Reply("""{"offset":$bytes}""")
    private fun complete(file: File? = null) = Reply("""{"complete":true}""", file)
    private fun cancelled() = Reply("""{"cancelled":true}""")
    private fun limitReached() =
        Reply("""{"error":"limit","limit":$MAX_PENDING,"idleMinutes":$IDLE_TIMEOUT_MINUTES}""", status = 409)
    private fun conflict(error: String) = Reply("""{"error":"$error"}""", status = 409)

    companion object {
        /** Documented idle timeout after which an untouched partial may be reclaimed. */
        const val IDLE_TIMEOUT_MINUTES = 30L
        private const val MAX_PENDING = 4
        private const val TEMP_PREFIX = ".diptyk-"
        private const val TEMP_SUFFIX = ".part"
    }
}
