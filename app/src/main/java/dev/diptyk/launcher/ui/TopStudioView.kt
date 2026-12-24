package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import dev.diptyk.launcher.library.GameMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.ImageView
import dev.diptyk.launcher.library.StudioRender
import dev.diptyk.launcher.library.SystemRegistry
import dev.diptyk.launcher.library.TvStyle
import dev.diptyk.launcher.state.StudioZone

object StudioAssetResolver {

    private const val FALLBACK_CRT_CONSOLE = "gc"
    private const val FALLBACK_OLED_CONSOLE = "switch"

    val CORE_CONSOLES: Set<String> = setOf("gc", "ps2", "snes", "psx", "switch", "n3ds")

    fun assetPath(consoleId: String, zone: StudioZone): String {
        val normalized = consoleId.trim().lowercase()
        val stateSuffix = when (zone) {
            StudioZone.TV -> "tv"
            StudioZone.SHELF -> "shelf"
            StudioZone.PC -> "pc"
        }
        return "studio/${normalized}_$stateSuffix.webp"
    }

    /**
     * Resolves the studio plate for [consoleId]. Only a system that declares
     * [StudioRender.Dedicated] may resolve its own `studio/<id>_<state>.webp`;
     * systems declaring [StudioRender.GenericFallback] always resolve the neutral
     * CRT/OLED plate, so a stray look-alike file can never masquerade as a render.
     */
    fun resolveExisting(assets: AssetManager, consoleId: String, zone: StudioZone): String {
        val spec = SystemRegistry.byFolderName(consoleId)
        if (spec == null || spec.studioRender is StudioRender.Dedicated) {
            val primary = assetPath(consoleId, zone)
            if (assetExists(assets, primary)) return primary
        }

        if (spec?.tvStyle == TvStyle.OLED) {
            val oledFallback = assetPath(FALLBACK_OLED_CONSOLE, zone)
            if (assetExists(assets, oledFallback)) return oledFallback
        }
        return assetPath(FALLBACK_CRT_CONSOLE, zone)
    }

    private fun assetExists(assets: AssetManager, path: String): Boolean {
        return runCatching {
            assets.open(path).use { true }
        }.getOrDefault(false)
    }
}

/** Glass corners in the original 1280 × 720 Cycles plates, in clockwise order. */
internal object TvProjection {
    fun corners(width: Int, height: Int, oled: Boolean): FloatArray {
        val model = if (oled) floatArrayOf(165f, 260f, 497f, 263f, 500f, 466f, 173f, 453f)
            else floatArrayOf(173f, 322f, 407f, 328f, 411f, 511f, 179f, 502f)
        val scale = maxOf(width / 1280f, height / 720f)
        val left = (width - 1280 * scale) / 2f
        val top = (height - 720 * scale) / 2f
        for (i in model.indices) model[i] = model[i] * scale + if (i % 2 == 0) left else top
        return model
    }
}

@SuppressLint("ViewConstructor")
class TopStudioView(
    context: Context,
    private val onSelectZone: (StudioZone) -> Unit,
) : FrameLayout(context) {

    internal var screenshotWorker: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO
    private var screenshotJob: Job? = null
    private var screenshot: Bitmap? = null
    private var requestedImage: String? = null
    private var oled = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { alpha = 234 }
    private val transform = Matrix()

    fun showGameScreenshot(metadata: GameMetadata?) {
        val path = metadata?.localScreenshotPath
        if (path == requestedImage && (screenshot != null || screenshotJob?.isActive == true)) return
        screenshotJob?.cancel()
        requestedImage = path
        screenshot = null
        invalidate()
        if (path == null) return
        screenshotJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            screenshot = withContext(screenshotWorker) { decodeScreenshot(File(path)) }
            invalidate()
        }
    }

    internal fun hasScreenshotVisible() = screenshot != null

    private fun decodeScreenshot(file: File): Bitmap? {
        return try {
            if (!file.isAbsolute || !file.isFile || file.length() == 0L) return null
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            opts.inSampleSize = ShelfWindow.sampleSize(opts.outWidth, opts.outHeight)
            opts.inJustDecodeBounds = false
            BitmapFactory.decodeFile(file.path, opts)
        } catch (_: SecurityException) {
            null
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val bitmap = screenshot ?: return
        val source = floatArrayOf(0f, 0f, 16f, 0f, 16f, 9f, 0f, 9f)
        val destination = TvProjection.corners(width, height, oled)
        if (!transform.setPolyToPoly(source, 0, destination, 0, 4)) return
        val saved = canvas.save()
        canvas.concat(transform)
        canvas.clipRect(0f, 0f, 16f, 9f)
        canvas.drawColor(Color.BLACK)
        val ratio = if (oled) 16f / 9f else 4f / 3f
        val aspect = bitmap.width.toFloat() / bitmap.height
        val w = 16f * minOf(1f, aspect / ratio)
        val h = 9f * minOf(1f, ratio / aspect)
        canvas.drawBitmap(bitmap, null, android.graphics.RectF(8f-w/2, 4.5f-h/2, 8f+w/2, 4.5f+h/2), paint)
        canvas.restoreToCount(saved)
    }

    private val backImage = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val frontImage = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
    }

    private val bitmapCache = LinkedHashMap<String, Bitmap>(6, 0.75f, true)

    private var backAssetPath: String? = null

    var currentAssetPath: String? = null
        private set

    init {
        setBackgroundColor(Color.parseColor("#06070A"))
        addView(backImage)
        addView(frontImage)

        setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP && width > 0 && height > 0) {
                val hit = StudioHitZones.hitTest(event.x / width.toFloat(), event.y / height.toFloat())
                if (hit != null) {
                    onSelectZone(hit)
                    performClick()
                    return@setOnTouchListener true
                }
            }
            event.action == MotionEvent.ACTION_DOWN
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    fun render(consoleId: String, zone: StudioZone) {
        val targetPath = StudioAssetResolver.resolveExisting(context.assets, consoleId, zone)
        if (targetPath == currentAssetPath) return

        showGameScreenshot(null)
        oled = SystemRegistry.byFolderName(consoleId)?.tvStyle == TvStyle.OLED
        val previousPath = currentAssetPath
        val nextBitmap = loadBitmap(targetPath)
        currentAssetPath = targetPath

        if (previousPath != null) {
            backAssetPath = previousPath
            bitmapCache[previousPath]?.let { backImage.setImageBitmap(it) }
        }
        frontImage.animate().cancel()
        if (nextBitmap != null) {
            frontImage.setImageBitmap(nextBitmap)
        }
        frontImage.alpha = 0f
        frontImage.animate()
            .alpha(1f)
            .setDuration(CROSSFADE_MS)
            .start()
    }

    private fun loadBitmap(assetPath: String): Bitmap? {
        bitmapCache[assetPath]?.let { return it }
        val decoded = runCatching {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
        if (decoded != null) {
            bitmapCache[assetPath] = decoded
            while (bitmapCache.size > MAX_CACHED_BITMAPS) {
                val oldestKey = bitmapCache.entries.firstOrNull {
                    it.key != currentAssetPath && it.key != backAssetPath
                }?.key ?: break
                bitmapCache.remove(oldestKey)?.recycle()
            }
        }
        return decoded
    }

    override fun onDetachedFromWindow() {
        frontImage.animate().cancel()
        showGameScreenshot(null)
        frontImage.setImageDrawable(null)
        backImage.setImageDrawable(null)
        bitmapCache.values.forEach { if (!it.isRecycled) it.recycle() }
        bitmapCache.clear()
        currentAssetPath = null
        super.onDetachedFromWindow()
    }

    private companion object {
        const val CROSSFADE_MS = 240L
        const val MAX_CACHED_BITMAPS = 9
    }
}
