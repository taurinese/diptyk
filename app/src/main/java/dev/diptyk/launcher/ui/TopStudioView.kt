package dev.diptyk.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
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

@SuppressLint("ViewConstructor")
class TopStudioView(
    context: Context,
    private val onSelectZone: (StudioZone) -> Unit,
) : FrameLayout(context) {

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
