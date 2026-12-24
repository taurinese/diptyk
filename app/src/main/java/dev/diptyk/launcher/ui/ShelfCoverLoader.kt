package dev.diptyk.launcher.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import dev.diptyk.launcher.library.CoverCache
import dev.diptyk.launcher.library.GameEntry
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Decode a bounded number of images at once, including while waiting for the render thread. */
internal class ShelfCoverLoader(
    private val cache: CoverCache,
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    render: CoroutineDispatcher = Dispatchers.Main.immediate,
) {
    private val scope = CoroutineScope(SupervisorJob() + render)
    private val permits = Semaphore(2)

    fun load(game: GameEntry, upload: (Bitmap) -> Unit): Job = scope.launch {
        permits.withPermit {
            var pending: Bitmap? = null
            try {
                withContext(worker) {
                    pending = decode(game) ?: FallbackCoverGenerator.generate(game)
                }
                // Cancellation on rebind or teardown prevents a late result reaching Filament.
                upload(checkNotNull(pending))
                pending = null
            } finally {
                pending?.recycle()
            }
        }
    }

    private fun decode(game: GameEntry): Bitmap? {
        return try {
            val path = cache.resolveLocalOnly(game)?.absolutePath ?: return null
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, options)
            if (options.outWidth <= 0 || options.outHeight <= 0) return null
            options.inSampleSize = ShelfWindow.sampleSize(options.outWidth, options.outHeight)
            options.inJustDecodeBounds = false
            options.inPreferredConfig = Bitmap.Config.ARGB_8888
            BitmapFactory.decodeFile(path, options)
        } catch (_: SecurityException) {
            // Access to removable storage may have been revoked during the scan.
            null
        }
    }

    fun close() = scope.cancel()
}
