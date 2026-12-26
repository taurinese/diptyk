package dev.diptyk.launcher.wifidrop

import android.content.Context
import android.net.ConnectivityManager
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ExecutorService
import java.security.SecureRandom
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal data class TransferProgress(val filename: String, val percent: Int)

sealed class TransferEvent {
    data class ServerStarted(val port: Int) : TransferEvent()
    data class FileReceived(val file: File, val systemId: SystemId?, val bytes: Long) : TransferEvent()
    data class UploadRejected(val filename: String, val reason: String) : TransferEvent()

    /** One refresh signal per upload, whatever the number of files it produced. */
    data class BatchReceived(val files: List<File>) : TransferEvent()
    data object ServerStopped : TransferEvent()
}

object LanAddressResolver {
    fun findLocalIpv4(context: Context): String? {
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val linkProps = cm?.getLinkProperties(cm.activeNetwork)
            val addr = linkProps?.linkAddresses
                ?.map { it.address }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            if (addr != null) return addr.hostAddress
        }
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }
}

/**
 * On-demand embedded streaming HTTP/1.1 server for local Wi-Fi ROM uploads.
 * Streams multipart payloads directly to disk in 64 KB chunks without buffering files in RAM.
 */
class WifiDropServer(
    private val port: Int = DEFAULT_PORT,
    private val storageRoot: File = File("/sdcard"),
    private val onBatchReceived: (List<File>) -> Unit = {},
    private val clock: () -> Long = System::nanoTime,
    private val onFileReceived: (File, SystemId?) -> Unit = { _, _ -> },
) {
    @Volatile var sessionCode = ""
        private set
    private val activeUploads = mutableMapOf<InputStream, TransferProgress>()
    private val currentProgress = MutableStateFlow<TransferProgress?>(null)
    internal val progress = currentProgress.asStateFlow()

    @Synchronized
    private fun updateProgress(input: InputStream, value: TransferProgress?) {
        if (value == null) activeUploads.remove(input)
        else if (running.get() && !Thread.currentThread().isInterrupted) activeUploads[input] = value
        currentProgress.value = value?.takeIf { activeUploads[input] == it } ?: activeUploads.values.lastOrNull()
    }

    private var resumes = ResumableImports(clock)
    private val pendingFiles = mutableListOf<File>()
    private val clients = mutableSetOf<Socket>()
    private var failures = 0
    private var retryAt = 0L
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workerPool: ExecutorService? = null

    private val _events = MutableSharedFlow<TransferEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<TransferEvent> = _events.asSharedFlow()

    val isRunning: Boolean
        get() = running.get()

    val boundPort: Int
        get() = serverSocket?.localPort ?: -1

    @Synchronized
    fun start() {
        if (running.get()) return
        val socket = ServerSocket(port)
        serverSocket = socket
        sessionCode = SecureRandom().nextInt(100_000_000).toString().padStart(8, '0')
        failures = 0
        retryAt = 0
        val pool = ThreadPoolExecutor(0, 4, 30, TimeUnit.SECONDS, SynchronousQueue()) { runnable ->
            Thread(runnable, "diptyk-wifidrop-worker").apply { isDaemon = true }
        }
        workerPool = pool
        resumes = ResumableImports(clock)
        running.set(true)
        _events.tryEmit(TransferEvent.ServerStarted(socket.localPort))

        acceptThread = Thread({
            while (running.get() && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                synchronized(this) {
                    if (socket != serverSocket) client.close()
                    else {
                        clients.add(client)
                        try {
                            pool.execute {
                                try {
                                    runCatching { handleClient(client) }
                                } finally {
                                    synchronized(this) { clients.remove(client) }
                                }
                            }
                        } catch (_: java.util.concurrent.RejectedExecutionException) {
                            clients.remove(client)
                            client.close()
                        }
                    }
                }
            }
        }, "diptyk-wifidrop-accept").apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        sessionCode = ""
        workerPool?.shutdownNow()
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        resumes.close()
        activeUploads.clear()
        currentProgress.value = null
        workerPool = null
        acceptThread?.interrupt()
        acceptThread = null
        flushBatch()
        _events.tryEmit(TransferEvent.ServerStopped)
    }

    @Synchronized
    private fun paired(code: String?): Boolean {
        val now = System.nanoTime()
        if (!running.get() || sessionCode.isEmpty() || (retryAt != 0L && now < retryAt)) return false
        if (code == sessionCode) {
            failures = 0
            return true
        }
        if (++failures >= 5) {
            failures = 0
            retryAt = now + TimeUnit.SECONDS.toNanos(30)
        }
        return false
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            client.soTimeout = 30_000
            val input = BufferedInputStream(client.getInputStream(), BUFFER_SIZE)
            val output = client.getOutputStream()

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) {
                writeResponse(output, 400, "Bad Request", "text/plain", "Bad Request")
                return
            }
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val path = fullTarget.substringBefore('?')
            val query = parseQuery(fullTarget.substringAfter('?', ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                if (headers.size >= 64) return
                val colon = line.indexOf(':')
                if (colon > 0) {
                    val key = line.substring(0, colon).trim().lowercase()
                    val value = line.substring(colon + 1).trim()
                    headers[key] = value
                }
            }

            when {
                method == "GET" && path == "/" -> {
                    writeResponse(output, 200, "OK", "text/html; charset=utf-8", UPLOAD_HTML)
                }
                method == "POST" && (path == "/upload" || path == "/finish" || path == "/resume") -> {
                    val session = synchronized(this) { resumes.takeIf { paired(headers["x-diptyk-code"]) } }
                    if (session == null) {
                        writeResponse(output, 403, "Forbidden", "application/json", """{"error":"pairing_required"}""")
                        return
                    }
                    try {
                        if (path == "/finish") {
                            flushBatch()
                            writeResponse(output, 200, "OK", "application/json", """{"status":"ok"}""")
                        } else {
                            try {
                                if (path == "/resume") {
                                    val length = headers["content-length"]?.toLongOrNull() ?: throw IOException()
                                    handleResume(session, query, length, input, output)
                                } else handleMultipartUpload(input, output, headers, query["target"], query["collision"], query["batch"] == "1")
                            } finally {
                                updateProgress(input, null)
                            }
                        }
                    } catch (_: IOException) {
                        writeResponse(output, 400, "Bad Request", "application/json", """{"error":"incomplete_or_storage_error"}""")
                    }
                }
                else -> {
                    writeResponse(output, 404, "Not Found", "text/plain", "Not Found")
                }
            }
        }
    }

    private fun handleResume(
        session: ResumableImports, query: Map<String, String>, length: Long,
        input: InputStream, output: OutputStream,
    ) {
        fun respond(status: Int, json: String) {
            val reason = when (status) {
                200 -> "OK"
                409 -> "Conflict"
                415 -> "Unsupported Media Type"
                else -> "Bad Request"
            }
            writeResponse(output, status, reason, "application/json", json)
        }
        val id = query["id"]?.takeIf { it.matches(Regex("[0-9a-f]{32}")) } ?: throw IOException()
        if (query["cancel"] == "1" && length == 0L) {
            val reply = session.cancel(id)
            return respond(reply.status, reply.body)
        }
        val name = query["name"]?.takeIf { it.isNotBlank() && it == RomExtensionRouter.sanitizeFilename(it) }
            ?: throw IOException()
        val total = query["total"]?.toLongOrNull()?.takeIf { it > 0 } ?: throw IOException()
        val target = query["target"] ?: RomExtensionRouter.existingTrackTarget(storageRoot, name)
        if (CoverImport.accepts(name) || extensionOf(name) == "zip" || target == "bios") {
            return respond(415, """{"error":"unsupported"}""")
        }
        if (target != null && SystemRegistry.byFolderName(target) == null) throw IOException()
        val route = RomExtensionRouter.route(name, target)
        when (route) {
            is RouteDecision.Ambiguous ->
                return respond(409, """{"error":"ambiguous","candidates":${candidateFolders(route.candidates)}}""")
            is RouteDecision.InvalidTarget -> return respond(409, invalidTargetJson(route))
            is RouteDecision.Unsupported -> return respond(415, """{"error":"unsupported"}""")
            is RouteDecision.Direct -> {
                if (route.systemId == null) throw IOException()
                val destination = RomExtensionRouter.destinationFile(storageRoot, route.relativeDir, name) ?: throw IOException()
                val collision = query["collision"]
                if (collision != null && collision != "replace" && collision != "keep") throw IOException()
                val request = ResumableImports.Request(destination, total, collision)
                val response = if ("offset" !in query && length == 0L) session.probe(id, request)
                else {
                    val offset = query["offset"]?.toLongOrNull() ?: throw IOException()
                    session.receive(id, request, offset, length, input) { percent ->
                        updateProgress(input, TransferProgress(name, percent))
                    }
                }
                response.saved?.let {
                    reportBatch(listOf(Received(it, route.systemId, total)), query["batch"] == "1")
                }
                respond(response.status, response.body)
            }
        }
    }

    private fun handleMultipartUpload(
        input: BufferedInputStream,
        output: OutputStream,
        headers: Map<String, String>,
        queryTarget: String?,
        collision: String?,
        deferred: Boolean,
    ) {
        var remaining = headers["content-length"]?.toLongOrNull() ?: throw IOException("Missing length")
        fun bodyLine(): String {
            val line = readAsciiLine(input) ?: throw IOException("Truncated header")
            remaining -= line.length + 2
            if (remaining < 0) throw IOException("Invalid length")
            return line
        }
        val contentType = headers["content-type"].orEmpty()
        val boundary = extractBoundary(contentType)
        if (boundary == null) {
            writeResponse(output, 400, "Bad Request", "application/json", """{"error":"Missing multipart boundary"}""")
            return
        }

        val startDelimiter = "--$boundary"
        val firstLine = bodyLine()
        if (firstLine != startDelimiter) {
            writeResponse(output, 400, "Bad Request", "application/json", """{"error":"Invalid multipart body"}""")
            return
        }

        // Read part headers
        var rawFilename: String? = null
        while (true) {
            val line = bodyLine()
            if (line.isEmpty()) break
            if (line.lowercase().startsWith("content-disposition:")) {
                rawFilename = extractFilename(line)?.toByteArray(Charsets.ISO_8859_1)?.toString(Charsets.UTF_8)
            }
        }

        val safeName = RomExtensionRouter.sanitizeFilename(rawFilename.orEmpty())
        if (safeName.isEmpty()) {
            _events.tryEmit(TransferEvent.UploadRejected(rawFilename.orEmpty(), "Invalid filename"))
            writeResponse(output, 400, "Bad Request", "application/json", """{"error":"Invalid filename"}""")
            return
        }

        // A single FormData part. Browsers may omit the final CRLF.
        val end = "\r\n--$boundary--".toByteArray(Charsets.US_ASCII)
        val payloadSize = (remaining - end.size - 2).coerceAtLeast(0)
        if (remaining <= end.size) throw IOException("Empty upload")
        val isCover = CoverImport.accepts(safeName)
        if (isCover && payloadSize > CoverImport.MAX_BYTES) {
            writeResponse(output, 413, "Payload Too Large", "application/json", """{"error":"cover_size"}""")
            return
        }
        fun receive(destination: File): File? =
            ImportFile.receive(destination, input, payloadSize, collision, validate = { temp ->
                if (isCover) CoverImport.validate(temp, extensionOf(safeName))
            }, progress = { percent ->
                updateProgress(input, TransferProgress(safeName, percent))
            }) { out ->
                val trailer = ByteArray((remaining - payloadSize).toInt())
                java.io.DataInputStream(input).readFully(trailer)
                val prefix = trailer.size - end.size
                when {
                    trailer.copyOfRange(0, end.size).contentEquals(end) &&
                        trailer.takeLast(2) == listOf(13.toByte(), 10.toByte()) -> Unit
                    trailer.copyOfRange(prefix, trailer.size).contentEquals(end) -> out.write(trailer, 0, prefix)
                    else -> throw IOException("Invalid multipart trailer")
                }
            }

        if (ZipRomExtractor.shouldAutoUnzip(safeName, queryTarget)) {
            val tmpDir = File(storageRoot, ".diptyk_tmp").apply { mkdirs() }
            val tmp = receive(File(tmpDir, java.util.UUID.randomUUID().toString())) ?: throw IOException()
            try {
                handleZipUpload(output, tmp, safeName, queryTarget, deferred)
            } finally {
                tmp.delete()
            }
            return
        }

        // A loose disc track follows the cue already sitting in a console folder.
        val target = queryTarget ?: RomExtensionRouter.existingTrackTarget(storageRoot, safeName)
        val decision = if (isCover) CoverImport.route(storageRoot, safeName, queryTarget)
            else RomExtensionRouter.route(safeName, target)
        when (decision) {
            is RouteDecision.Ambiguous -> {
                _events.tryEmit(TransferEvent.UploadRejected(safeName, "Ambiguous extension"))
                writeResponse(
                    output,
                    409,
                    "Conflict",
                    "application/json",
                    """{"error":"ambiguous","filename":"${escapeJson(safeName)}","extension":"${escapeJson(extensionOf(safeName))}","candidates":${candidateFolders(decision.candidates)}}""",
                )
                return
            }
            is RouteDecision.InvalidTarget -> {
                _events.tryEmit(
                    TransferEvent.UploadRejected(
                        safeName,
                        "Extension .${decision.extension} is not valid for ${decision.target}",
                    ),
                )
                writeResponse(output, 409, "Conflict", "application/json", invalidTargetJson(decision))
                return
            }
            is RouteDecision.Unsupported -> {
                _events.tryEmit(TransferEvent.UploadRejected(safeName, "Unsupported extension .${decision.extension}"))
                writeResponse(
                    output,
                    415,
                    "Unsupported Media Type",
                    "application/json",
                    """{"error":"unsupported","extension":"${escapeJson(decision.extension)}"}""",
                )
                return
            }
            is RouteDecision.Direct -> {
                val name = if (isCover) safeName.substringBeforeLast('.') + "." + extensionOf(safeName) else safeName
                val destFile = RomExtensionRouter.destinationFile(storageRoot, decision.relativeDir, name)
                if (destFile == null) {
                    writeResponse(output, 400, "Bad Request", "application/json", """{"error":"Invalid destination"}""")
                    return
                }
                if (isCover) {
                    val previous = CoverImport.conflictingFormat(destFile)
                    if (previous != null) {
                        writeResponse(output, 409, "Conflict", "application/json",
                            """{"error":"existing_cover","extension":"$previous"}""")
                        return
                    }
                }
                destFile.parentFile?.mkdirs()
                val saved = receive(destFile)
                if (saved == null) {
                    writeResponse(output, 409, "Conflict", "application/json", """{"error":"duplicate"}""")
                    return
                }
                val writtenBytes = saved.length()
                reportBatch(listOf(Received(saved, decision.systemId, writtenBytes)), deferred)
                writeResponse(
                    output,
                    200,
                    "OK",
                    "application/json",
                    """{"status":"ok","file":"${escapeJson(saved.name)}","files":${jsonArray(listOf(saved.name))},"target":"${escapeJson(decision.relativeDir)}","bytes":$writtenBytes,"skipped":0,"skippedEntries":[]}""",
                )
            }
        }
    }

    private fun handleZipUpload(output: OutputStream, tmpZip: File, safeZipName: String, queryTarget: String?, deferred: Boolean) {
        val extraction = try {
            ZipRomExtractor.extractDetailed(tmpZip, storageRoot, queryTarget)
        } catch (_: Exception) {
            _events.tryEmit(TransferEvent.UploadRejected(safeZipName, "Unreadable archive"))
            writeResponse(output, 500, "Internal Server Error", "application/json", """{"error":"unzip_failed"}""")
            return
        }
        val skippedJson = skippedEntriesJson(extraction.skipped)
        val duplicates = extraction.skipped.filter { it.reason == ZipSkipReason.DUPLICATE }
        val blocked = extraction.skipped.filter {
            it.reason == ZipSkipReason.AMBIGUOUS_TARGET || it.reason == ZipSkipReason.INVALID_TARGET
        }

        if (extraction.roms.isEmpty()) {
            when {
                blocked.any { it.reason == ZipSkipReason.AMBIGUOUS_TARGET } -> {
                    val ambiguous = blocked.filter { it.reason == ZipSkipReason.AMBIGUOUS_TARGET }
                    val candidates = ambiguous.flatMap { it.candidates }.distinct()
                    _events.tryEmit(TransferEvent.UploadRejected(safeZipName, "Ambiguous archive entries"))
                    writeResponse(
                        output,
                        409,
                        "Conflict",
                        "application/json",
                        """{"error":"ambiguous","filename":"${escapeJson(safeZipName)}","candidates":${candidateFolders(candidates)},"entries":${jsonArray(ambiguous.map { it.name })},"skipped":${extraction.skipped.size},"skippedEntries":$skippedJson}""",
                    )
                    return
                }
                blocked.isNotEmpty() -> {
                    val invalid = blocked.first()
                    _events.tryEmit(TransferEvent.UploadRejected(safeZipName, "Archive entries rejected for the target"))
                    writeResponse(
                        output,
                        409,
                        "Conflict",
                        "application/json",
                        """{"error":"invalid_target","filename":"${escapeJson(safeZipName)}","extension":"${escapeJson(extensionOf(invalid.name))}","target":"${escapeJson(RomExtensionRouter.sanitizeFilename(queryTarget.orEmpty()))}","candidates":${candidateFolders(invalid.candidates)},"entries":${jsonArray(blocked.map { it.name })},"skipped":${extraction.skipped.size},"skippedEntries":$skippedJson}""",
                    )
                    return
                }
                duplicates.isNotEmpty() -> {
                    _events.tryEmit(TransferEvent.UploadRejected(safeZipName, "Archive already imported"))
                    writeResponse(
                        output,
                        409,
                        "Conflict",
                        "application/json",
                        """{"error":"zip_duplicates","skipped":${extraction.skipped.size},"skippedEntries":$skippedJson}""",
                    )
                    return
                }
                else -> {
                    _events.tryEmit(TransferEvent.UploadRejected(safeZipName, "No supported ROM found in archive"))
                    writeResponse(
                        output,
                        415,
                        "Unsupported Media Type",
                        "application/json",
                        """{"error":"empty_or_unsupported_zip","file":"${escapeJson(safeZipName)}","skipped":${extraction.skipped.size},"skippedEntries":$skippedJson}""",
                    )
                    return
                }
            }
        }

        reportBatch(extraction.roms.map { Received(it.file, it.systemId, it.bytes) }, deferred)
        val names = extraction.roms.map { it.file.name }
        val totalBytes = extraction.roms.sumOf { it.bytes }
        writeResponse(
            output,
            200,
            "OK",
            "application/json",
            """{"status":"ok","files":${jsonArray(names)},"extracted":${jsonArray(names)},"target":"${escapeJson(extraction.roms.first().relativeDir)}","bytes":$totalBytes,"skipped":${extraction.skipped.size},"skippedEntries":$skippedJson}""",
        )
    }

    /** A paired browser finishes its queue with /finish. Also flush on disconnect from the laptop. */
    @Synchronized
    private fun flushBatch() {
        if (pendingFiles.isEmpty()) return
        val files = pendingFiles.toList()
        pendingFiles.clear()
        notifyBatch(files)
    }

    private fun reportBatch(received: List<Received>, deferred: Boolean) {
        if (received.isEmpty()) return
        received.forEach {
            _events.tryEmit(TransferEvent.FileReceived(it.file, it.systemId, it.bytes))
            onFileReceived(it.file, it.systemId)
        }
        val files = received.map { it.file }
        if (deferred) {
            synchronized(this) {
                pendingFiles.addAll(files)
                if (pendingFiles.size >= 10_000 || !running.get()) flushBatch()
            }
        } else notifyBatch(files)
    }

    private fun notifyBatch(files: List<File>) {
        _events.tryEmit(TransferEvent.BatchReceived(files))
        onBatchReceived(files)
    }

    private data class Received(val file: File, val systemId: SystemId?, val bytes: Long)

    private fun extensionOf(name: String): String = name.substringAfterLast('.', "").lowercase()

    private fun candidateFolders(candidates: List<SystemId>): String =
        jsonArray(candidates.map { it.folderName })

    private fun invalidTargetJson(decision: RouteDecision.InvalidTarget): String =
        """{"error":"invalid_target","extension":"${escapeJson(decision.extension)}","target":"${escapeJson(decision.target)}","candidates":${candidateFolders(decision.candidates)}}"""

    private fun skippedEntriesJson(skipped: List<SkippedZipEntry>): String =
        skipped.joinToString(",", "[", "]") { entry ->
            val candidates = if (entry.candidates.isEmpty()) "" else
                ""","candidates":${candidateFolders(entry.candidates)}"""
            """{"name":"${escapeJson(entry.name)}","reason":"${skipReasonLabel(entry.reason)}"$candidates}"""
        }

    private fun skipReasonLabel(reason: ZipSkipReason): String = when (reason) {
        ZipSkipReason.DUPLICATE -> "duplicate"
        ZipSkipReason.UNSUPPORTED_EXTENSION -> "unsupported_extension"
        ZipSkipReason.AMBIGUOUS_TARGET -> "ambiguous_target"
        ZipSkipReason.INVALID_TARGET -> "invalid_target"
        ZipSkipReason.UNSAFE_NAME -> "unsafe_name"
        ZipSkipReason.NESTED_ARCHIVE -> "nested_archive"
    }

    private fun jsonArray(values: List<String>): String =
        values.joinToString(",", "[", "]") { "\"${escapeJson(it)}\"" }

    private fun escapeJson(value: String): String = buildString {
        for (c in value) {
            when {
                c == '"' -> append("\\\"")
                c == '\\' -> append("\\\\")
                c == '\n' -> append("\\n")
                c == '\r' -> append("\\r")
                c == '\t' -> append("\\t")
                c.code < 0x20 -> append(String.format("\\u%04x", c.code))
                else -> append(c)
            }
        }
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val b = input.read()
            if (b == -1) {
                return if (baos.size() == 0) null else baos.toString("ISO-8859-1")
            }
            if (b == '\n'.code) break
            if (baos.size() >= 8192) throw IOException("Line too long")
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString("ISO-8859-1")
    }

    private fun extractBoundary(contentType: String): String? {
        val part = contentType.split(';')
            .map { it.trim() }
            .firstOrNull { it.lowercase().startsWith("boundary=") }
            ?: return null
        return part.substringAfter('=').trim().trim('"').takeIf { it.isNotEmpty() }
    }

    private fun extractFilename(disposition: String): String? {
        val match = Regex("""filename="([^"]+)"""").find(disposition)
        return match?.groupValues?.getOrNull(1)
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val eq = pair.indexOf('=')
            if (eq <= 0) null
            else URLDecoder.decode(pair.substring(0, eq), "UTF-8") to
                URLDecoder.decode(pair.substring(eq + 1), "UTF-8")
        }.toMap()
    }

    private fun writeResponse(
        output: OutputStream,
        code: Int,
        reason: String,
        contentType: String,
        body: String,
    ) {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(code).append(' ').append(reason).append("\r\n")
            append("Content-Type: ").append(contentType).append("\r\n")
            append("Content-Length: ").append(bodyBytes.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        output.write(bodyBytes)
        output.flush()
    }

    companion object {
        const val DEFAULT_PORT = 8080
        private const val BUFFER_SIZE = 64 * 1024

        private val SYSTEM_FOLDERS_JSON: String = SystemRegistry.all.joinToString(",", "[", "]") { "\"${it.id.folderName}\"" }

        private val UPLOAD_HTML: String by lazy { UPLOAD_TEMPLATE.replace("__SYSTEMS__", SYSTEM_FOLDERS_JSON) }

        private val UPLOAD_TEMPLATE = """
            <!doctype html>
            <html lang="fr">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width,initial-scale=1">
              <title>dip/tyk · Wi-Fi Drop</title>
              <style>
                body{margin:0;background:#06070a;color:#fafafa;font-family:system-ui,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;padding:20px;box-sizing:border-box}
                .card{width:min(580px,94vw);padding:32px;border:1px solid #22252e;border-radius:18px;background:#0c0e14}
                h1{font-size:18px;letter-spacing:.14em;margin:0 0 6px;font-weight:500}
                p{color:#8a90a0;font-size:13px;margin:0 0 18px}
                .dropzone{display:block;width:100%;box-sizing:border-box;border:1.5px dashed #33394a;border-radius:14px;padding:28px 18px;text-align:center;cursor:pointer;transition:.15s;background:#090b10;margin-bottom:14px}
                .dropzone.over{border-color:#7ce8a4;background:#0f1714}
                .dropzone strong{display:block;font-size:14px;margin-bottom:4px}
                .dropzone span{font-size:12px;color:#7e8596}
                input[type=file]{display:none}
                button{width:100%;padding:12px;border:0;border-radius:10px;background:#fafafa;color:#06070a;font-weight:600;cursor:pointer}
                button:disabled{opacity:.45;cursor:not-allowed}
                .actions{display:flex;gap:8px}
                .actions button{flex:1}
                #cancel{background:#2a1418;color:#ff9d9d;border:1px solid #4a2228}
                .queue{margin-top:16px;display:flex;flex-direction:column;gap:8px;max-height:260px;overflow:auto}
                .item{display:flex;flex-direction:column;gap:6px;padding:9px 12px;border-radius:10px;background:#12151f;font-size:12px}
                .item .row{display:flex;justify-content:space-between;align-items:center;gap:12px}
                .item .name{overflow:hidden;text-overflow:ellipsis;white-space:nowrap;flex:1}
                .item .st{color:#9cc7ff;white-space:nowrap}
                .item .st.ok{color:#7ce8a4}
                .item .st.err{color:#ff8a8a}
                .picks{display:flex;flex-wrap:wrap;gap:6px}
                .skip{font-size:11px;color:#7e8596}
                .pick{width:auto;padding:4px 10px;border-radius:999px;background:#1c2233;color:#fafafa;border:1px solid #38415a;font-size:11px;font-weight:500}
                #summary{margin-top:14px;font-size:12px;color:#8a90a0}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>dip/tyk · WI-FI DROP</h1>
                <p>Réseau de confiance uniquement · transfert HTTP local non chiffré.</p>
                <label>Code affiché sur la Thor <input id="code" type="password" maxlength="8" inputmode="numeric" autocomplete="off"></label>
                <p>Glisse tes jeux, BIOS, ZIP et jaquettes. Pour une jaquette, utilise le nom exact du jeu avec .png, .jpg ou .webp (4 Mio max).</p>
                <label class="dropzone" id="dropzone" for="file">
                  <strong>Glisse tes fichiers ici ou clique pour choisir un lot</strong>
                  <span>Reprise des jeux hors ZIP dès 8 Mio · garde cet onglet et la session ouverts, une reprise en pause expire après 30 min</span>
                </label>
                <input id="file" type="file" multiple>
                <input id="folder" type="file" webkitdirectory multiple>
                <button id="folderPick" type="button">Choisir un dossier</button>
                <div class="actions">
                  <button id="send" disabled>Envoyer vers AYN Thor</button>
                  <button id="cancel" type="button" disabled>Annuler</button>
                </div>
                <div id="summary"></div>
                <div class="queue" id="queue"></div>
              </div>
              <script>
                const systems = __SYSTEMS__;
                const NETWORK_TIMEOUT_MS = 10000;
                const dropzone = document.getElementById('dropzone');
                const input = document.getElementById('file');
                const folderInput = document.getElementById('folder');
                const folderPick = document.getElementById('folderPick');
                const sendBtn = document.getElementById('send');
                const cancelBtn = document.getElementById('cancel');
                const queueEl = document.getElementById('queue');
                const summaryEl = document.getElementById('summary');
                const code = document.getElementById('code');
                code.value = location.hash.slice(1);
                if (location.hash) history.replaceState(null, '', location.pathname);
                let files = [];
                let activeXhr = null;
                let activeSt = null;
                let cancelled = false;
                let sending = false;

                function parseJson(text) {
                  try { return JSON.parse(text); } catch (_) { return {}; }
                }

                function inferTarget(file) {
                  const path = file.webkitRelativePath || '';
                  const parts = path.split('/').map(function (part) { return part.toLowerCase(); });
                  for (const part of parts) if (systems.indexOf(part) >= 0) return part;
                  for (const part of parts) if (part === 'bios') return 'bios';
                  return null;
                }

                function reasonLabel(reason) {
                  switch (reason) {
                    case 'duplicate': return 'déjà présent';
                    case 'unsupported_extension': return 'extension non gérée';
                    case 'ambiguous_target': return 'console à choisir';
                    case 'invalid_target': return 'cible incompatible';
                    case 'unsafe_name': return 'nom refusé';
                    case 'nested_archive': return 'archive imbriquée';
                    default: return reason;
                  }
                }

                function showSkipped(idx, entries) {
                  const picks = document.getElementById('picks-' + idx);
                  (entries || []).forEach(function (entry) {
                    const line = document.createElement('span');
                    line.className = 'skip';
                    line.textContent = entry.name + ' · ' + reasonLabel(entry.reason);
                    picks.appendChild(line);
                  });
                }

                function addChoice(picks, label, action) {
                  const button = document.createElement('button');
                  button.type = 'button';
                  button.className = 'pick';
                  button.textContent = label;
                  button.onclick = function () {
                    if (sending || activeXhr) return;
                    action();
                  };
                  picks.appendChild(button);
                }

                function renderQueue() {
                  queueEl.innerHTML = '';
                  files.forEach(function (file, index) {
                    const item = document.createElement('div');
                    item.className = 'item';
                    item.innerHTML = '<div class="row"><span class="name"></span><span class="st" id="st-' + index + '">En attente</span></div><div class="picks" id="picks-' + index + '"></div>';
                    item.querySelector('.name').textContent = file.webkitRelativePath || file.name;
                    queueEl.appendChild(item);
                  });
                  sendBtn.disabled = sending || files.length === 0;
                  summaryEl.textContent = files.length ? files.length + ' fichier(s) prêt(s)' : '';
                }

                function addFiles(list) {
                  if (sending || activeXhr) return;
                  files.forEach(function (file) { cancelUpload(file); });
                  // A cover is matched only after its companion game is published.
                  const artwork = file => /[.](png|jpe?g|webp)$/i.test(file.name);
                  files = Array.from(list).sort((a, b) => Number(artwork(a)) - Number(artwork(b)));
                  cancelled = false;
                  renderQueue();
                }

                input.onchange = function (event) { addFiles(event.target.files); };
                folderInput.onchange = function (event) { addFiles(event.target.files); };
                folderPick.onclick = function () { folderInput.click(); };
                dropzone.ondragover = function (event) { event.preventDefault(); dropzone.classList.add('over'); };
                dropzone.ondragleave = function () { dropzone.classList.remove('over'); };
                dropzone.ondrop = function (event) { event.preventDefault(); dropzone.classList.remove('over'); addFiles(event.dataTransfer.files); };

                function handleConflict(job, idx, st, picks, payload) {
                  const candidates = payload.candidates || [];
                  if (/\.bin$/i.test(job.file.name)) candidates.push('bios');
                  if (payload.error === 'duplicate') {
                    st.className = 'st err';
                    st.textContent = 'Doublon';
                    addChoice(picks, 'Garder les deux', function () {
                      job.collision = 'keep';
                      retry(job);
                    });
                    addChoice(picks, 'Remplacer', function () {
                      if (confirm('Remplacer ' + job.file.name + ' ?')) {
                        job.collision = 'replace';
                        retry(job);
                      }
                    });
                    return 'conflict';
                  }
                  st.className = 'st err';
                  if (payload.error === 'existing_cover') {
                    st.textContent = 'Jaquette existante · envoie le même format (.' + payload.extension + ')';
                  } else if (payload.error === 'invalid_target') {
                    st.textContent = 'Cible incompatible · .' + (payload.extension || '') + ' pour ' + (payload.target || '');
                  } else if (payload.error === 'ambiguous') {
                    st.textContent = 'Choisis la console';
                  } else {
                    st.textContent = 'Archive partiellement ignorée';
                  }
                  showSkipped(idx, payload.skippedEntries || []);
                  candidates.forEach(function (candidate) {
                    addChoice(picks, candidate.toUpperCase(), function () {
                      job.target = candidate;
                      job.collision = null;
                      retry(job);
                    });
                  });
                  return 'conflict';
                }

                const partials = new Map();

                // The server answers complete, cancelled or expired; a lost network answers nothing.
                const cancelling = new Map();

                async function cancelUpload(file) {
                  const id = partials.get(file);
                  if (!id) return { cancelled: true };
                  const inFlight = cancelling.get(file);
                  if (inFlight) return inFlight;
                  const attempt = (async function () {
                    try {
                      let payload = null;
                      try {
                        const response = await fetch('/resume?id=' + id + '&cancel=1', {
                          method: 'POST', headers: { 'X-Diptyk-Code': code.value },
                          signal: AbortSignal.timeout(NETWORK_TIMEOUT_MS)
                        });
                        payload = parseJson(await response.text());
                      } catch (_) { return null; }
                      if (payload.complete === true || payload.cancelled === true || payload.error === 'expired') {
                        partials.delete(file);
                      }
                      return payload;
                    } finally { cancelling.delete(file); }
                  })();
                  cancelling.set(file, attempt);
                  return attempt;
                }

                function concludeCancel(job, st, picks, resolve) {
                  cancelUpload(job.file).then(function (result) {
                    picks.innerHTML = '';
                    if (result && result.complete === true) {
                      activeSt = null;
                      st.dataset.done = '1';
                      st.className = 'st ok';
                      st.textContent = 'OK';
                      // Never leave a stale cancelled summary standing once the truth arrives.
                      if (!sending) summaryEl.textContent = 'Transfert terminé entre-temps · relance l’analyse sur la Thor.';
                      if (resolve) resolve('ok');
                    } else if (result && result.cancelled === true) {
                      activeSt = null;
                      st.className = 'st err';
                      st.textContent = 'Annulé';
                      if (resolve) resolve('cancelled');
                    } else if (result && result.error === 'expired') {
                      activeSt = null;
                      st.className = 'st err';
                      st.textContent = 'Aucun transfert à annuler';
                      if (resolve) resolve('expired');
                    } else {
                      activeSt = null;
                      st.className = 'st err';
                      st.textContent = 'État du transfert inconnu · réessaie';
                      addChoice(picks, 'Reprendre', function () { retry(job); });
                      addChoice(picks, 'Annuler', function () { concludeCancel(job, st, picks, resolve); });
                      // The send loop must always settle, even when the server never answered.
                      if (resolve) resolve('unknown');
                    }
                  });
                }

                async function finishBatch() {
                  try {
                    const response = await fetch('/finish', {
                      method: 'POST', headers: { 'X-Diptyk-Code': code.value },
                      signal: AbortSignal.timeout(NETWORK_TIMEOUT_MS)
                    });
                    return response.ok;
                  } catch (_) { return false; }
                }

                async function retry(job) {
                  if (sending || activeXhr) return;
                  sendBtn.disabled = true;
                  cancelBtn.disabled = false;
                  cancelled = false;
                  try {
                    // A previous response may have been lost after the server queued the completed file.
                    if (await uploadOne(job) === 'ok') {
                      summaryEl.textContent = (await finishBatch())
                        ? 'Transfert terminé.'
                        : 'Transfert terminé · relance l’analyse sur la Thor.';
                    }
                  }
                  finally { sendBtn.disabled = false; cancelBtn.disabled = true; }
                }

                function resumeUpload(job, target) {
                  const file = job.file;
                  let id = partials.get(file);
                  if (!id) {
                    const bytes = crypto.getRandomValues(new Uint8Array(16));
                    id = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
                    partials.set(file, id);
                  }
                  const params = new URLSearchParams({ id: id, name: file.name, total: file.size });
                  if (target) params.set('target', target);
                  if (sending) params.set('batch', '1');
                  if (job.collision) params.set('collision', job.collision);
                  const idx = job.index;
                  const st = document.getElementById('st-' + idx);
                  const picks = document.getElementById('picks-' + idx);
                  activeSt = st;
                  picks.innerHTML = '';
                  st.dataset.done = '';
                  st.dataset.started = '1';
                  st.className = 'st';
                  st.textContent = 'Vérification…';
                  return new Promise(function (resolve) {
                    function interrupted(message) {
                      activeSt = null;
                      activeXhr = null;
                      st.textContent = message;
                      st.className = 'st err';
                      addChoice(picks, 'Reprendre', function () { retry(job); });
                      addChoice(picks, 'Annuler', function () { concludeCancel(job, st, picks, null); });
                      resolve('rejected');
                    }
                    function request(offset) {
                      const probe = offset === undefined;
                      const xhr = new XMLHttpRequest();
                      activeXhr = xhr;
                      if (!probe) params.set('offset', offset);
                      const start = Date.now();
                      xhr.upload.onprogress = function (event) {
                        if (probe || !event.loaded) return;
                        const done = offset + event.loaded;
                        const remaining = Math.ceil((file.size - done) * (Date.now() - start) / event.loaded / 1000);
                        st.textContent = Math.min(99, Math.floor(done * 100 / file.size)) + '% · ' +
                          (remaining > 0 ? remaining + ' s restant' : 'finalisation');
                      };
                      xhr.onerror = function () { interrupted('Connexion interrompue'); };
                      xhr.onabort = function () {
                        activeXhr = null;
                        concludeCancel(job, st, picks, resolve);
                      };
                      xhr.onload = function () {
                        activeXhr = null;
                        const payload = parseJson(xhr.responseText);
                        if (xhr.status === 200 && payload.complete === true) {
                          activeSt = null;
                          partials.delete(file);
                          st.dataset.done = '1';
                          st.className = 'st ok';
                          st.textContent = 'OK';
                          resolve('ok');
                        } else if (xhr.status === 200 && probe && Number.isSafeInteger(payload.offset) &&
                                   payload.offset >= 0 && payload.offset < file.size) {
                          request(payload.offset);
                        } else if (xhr.status === 409 &&
                                   ['ambiguous', 'invalid_target', 'duplicate'].includes(payload.error)) {
                          activeSt = null;
                          partials.delete(file);
                          resolve(handleConflict(job, idx, st, picks, payload));
                        } else if (xhr.status === 409 && payload.error === 'busy') {
                          interrupted('Transfert déjà en cours · réessaie dans un instant');
                        } else if (xhr.status === 409 && payload.error === 'limit') {
                          interrupted((payload.limit || 4) + ' transferts déjà en attente · annule un transfert suspendu ou réessaie dans ' +
                            (payload.idleMinutes || 30) + ' min');
                        } else if (xhr.status === 409 && payload.error === 'expired') {
                          interrupted('Reprise expirée · le transfert reprendra du début');
                        } else if (xhr.status === 415) {
                          activeSt = null;
                          partials.delete(file);
                          st.textContent = 'Format incompatible';
                          resolve('rejected');
                        } else {
                          interrupted(xhr.status === 403 ? 'Vérifie le code' : 'Transfert suspendu');
                        }
                      };
                      xhr.open('POST', '/resume?' + params);
                      xhr.setRequestHeader('X-Diptyk-Code', code.value);
                      xhr.send(probe ? null : file.slice(offset));
                    }
                    request();
                  });
                }

                function uploadOne(job) {
                  const target = job.target || inferTarget(job.file);
                  if (target !== 'bios' && job.file.size >= 8 * 1024 * 1024 &&
                      !/[.](zip|png|jpe?g|webp)$/i.test(job.file.name)) {
                    return resumeUpload(job, target);
                  }
                  return new Promise(function (resolve) {
                    const idx = job.index;
                    const st = document.getElementById('st-' + idx);
                    const picks = document.getElementById('picks-' + idx);
                    activeSt = st;
                    picks.innerHTML = '';
                    st.className = 'st';
                    st.dataset.done = '';
                    st.dataset.started = '1';
                    const params = new URLSearchParams();
                    if (sending) params.set('batch', '1');
                    if (target) params.set('target', target);
                    if (job.collision) params.set('collision', job.collision);
                    const form = new FormData();
                    form.append('file', job.file);
                    const xhr = new XMLHttpRequest();
                    activeXhr = xhr;
                    const startedAt = Date.now();
                    xhr.upload.onprogress = function (event) {
                      if (!event.lengthComputable) return;
                      const seconds = Math.max(0.001, (Date.now() - startedAt) / 1000);
                      const rate = event.loaded / seconds;
                      const left = rate > 0 ? Math.ceil(Math.max(0, event.total - event.loaded) / rate) : 0;
                      st.textContent = Math.round(event.loaded * 100 / event.total) + '% · ' +
                        (left > 0 ? left + ' s restant' : 'finalisation');
                    };
                    xhr.onload = function () {
                      activeXhr = null;
                      activeSt = null;
                      st.dataset.done = '1';
                      const payload = parseJson(xhr.responseText);
                      if (xhr.status === 200) {
                        const skipped = payload.skipped || 0;
                        st.className = 'st ok';
                        st.textContent = skipped ? 'OK · ' + skipped + ' ignoré(s)' : 'OK';
                        showSkipped(idx, payload.skippedEntries || []);
                        if (payload.target) job.target = payload.target;
                        resolve('ok');
                      } else if (xhr.status === 403) {
                        st.className = 'st err';
                        st.textContent = 'Vérifie le code · réessaie dans 30 s';
                        resolve('rejected');
                      } else if (xhr.status === 409) {
                        resolve(handleConflict(job, idx, st, picks, payload));
                      } else {
                        st.className = 'st err';
                        st.textContent = 'Erreur ' + xhr.status;
                        if (/[.](png|jpe?g|webp)$/i.test(job.file.name)) {
                          if (xhr.status === 415) st.textContent = 'Jeu introuvable · vérifie le nom';
                          if (xhr.status === 413) st.textContent = 'Jaquette trop grande · 4 Mio max';
                          if (xhr.status === 400) st.textContent = 'Image invalide ou transfert interrompu';
                        }
                        if (xhr.status === 415 && /\.zip$/i.test(job.file.name)) {
                          for (const id of ['arcade','neogeo','psvita']) {
                            addChoice(picks, id.toUpperCase(), function () { job.target = id; retry(job); });
                          }
                        }
                        showSkipped(idx, payload.skippedEntries || []);
                        resolve('rejected');
                      }
                    };
                    xhr.onerror = function () {
                      activeXhr = null;
                      activeSt = null;
                      st.className = 'st err';
                      st.textContent = 'Erreur réseau';
                      resolve('rejected');
                    };
                    xhr.onabort = function () {
                      activeXhr = null;
                      activeSt = null;
                      st.className = 'st err';
                      st.textContent = 'Annulé';
                      resolve('cancelled');
                    };
                    xhr.open('POST', '/upload?' + params);
                    xhr.setRequestHeader('X-Diptyk-Code', code.value);
                    xhr.send(form);
                  });
                }

                cancelBtn.onclick = function () {
                  cancelled = true;
                  const xhr = activeXhr;
                  activeXhr = null;
                  if (xhr) { try { xhr.abort(); } catch (_) {} }
                  cancelBtn.disabled = true;
                  sendBtn.disabled = false;
                  // Neutral until the cancellation is confirmed: the outcome is not known yet.
                  summaryEl.textContent = 'Annulation en cours…';
                  // Only untouched queue rows; failed or interrupted rows keep their own state.
                  files.forEach(function (_, index) {
                    const st = document.getElementById('st-' + index);
                    if (st && st !== activeSt && st.dataset.done !== '1' && st.dataset.started !== '1') {
                      st.className = 'st err';
                      st.textContent = 'Annulé';
                    }
                  });
                };

                sendBtn.onclick = async function () {
                  if (!files.length || sending || activeXhr) return;
                  if (!/^[0-9]{8}$/.test(code.value)) { code.focus(); return; }
                  sending = true;
                  cancelled = false;
                  sendBtn.disabled = true;
                  cancelBtn.disabled = false;
                  let ok = 0;
                  let cancelledCount = 0;
                  let unknown = 0;
                  let processed = 0;
                  for (let index = 0; index < files.length; index++) {
                    if (cancelled) break;
                    const state = document.getElementById('st-' + index);
                    if (state.dataset.done === '1' && state.classList.contains('ok')) { ok++; processed++; continue; }
                    summaryEl.textContent = 'Envoi ' + (index + 1) + ' / ' + files.length + '…';
                    processed++;
                    const outcome = await uploadOne({ file: files[index], index: index });
                    if (outcome === 'ok') ok++;
                    else if (outcome === 'cancelled') cancelledCount++;
                    else if (outcome === 'unknown' || outcome === 'expired') unknown++;
                  }
                  const refreshed = await finishBatch();
                  sending = false;
                  cancelBtn.disabled = true;
                  sendBtn.disabled = false;
                  const stopped = files.length - processed;
                  if (unknown > 0) {
                    summaryEl.textContent = 'État inconnu pour ' + unknown + ' fichier(s) · ' +
                      ok + ' / ' + files.length + ' confirmé(s).';
                  } else if (cancelledCount > 0 || stopped > 0) {
                    summaryEl.textContent = 'Annulé · ' + ok + ' / ' + files.length + ' transféré(s).';
                  } else {
                    summaryEl.textContent = 'Terminé : ' + ok + ' / ' + files.length + ' transféré(s).';
                  }
                  if (!refreshed) summaryEl.textContent += ' Relance l’analyse sur la Thor.';
                };
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
