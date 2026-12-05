package dev.diptyk.launcher.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import dev.diptyk.launcher.library.GameEntry
import dev.diptyk.launcher.library.SystemRegistry

/**
 * Generates a sleek minimalist dark fallback cover Bitmap when no official boxart is cached.
 */
object FallbackCoverGenerator {

    const val WIDTH = 256
    const val HEIGHT = 360

    fun generate(game: GameEntry): Bitmap {
        val spec = SystemRegistry.specFor(game.systemId)
        val accentColor = (0xFF shl 24) or (spec.caseFormat.shellColorHex and 0x00FFFFFF)
        val bmp = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                0f,
                0f,
                HEIGHT.toFloat(),
                Color.parseColor("#181B24"),
                Color.parseColor("#090B10"),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

        // Subtle console accent bar along the top edge
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), 14f, barPaint)

        // System label
        val systemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#99FFFFFF")
            textSize = 15f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        canvas.drawText(spec.displayName.uppercase(), 24f, 52f, systemPaint)

        // Word-wrapped game title
        val title = game.title.trim().ifEmpty { game.rawFileName.ifEmpty { "Untitled" } }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FAFAFA")
            textSize = 24f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val lines = wrapText(title, titlePaint, WIDTH - 48f, maxLines = 5)
        var y = 148f
        for (line in lines) {
            canvas.drawText(line, 24f, y, titlePaint)
            y += 32f
        }

        // Minimalist dip/tyk mark at bottom
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#44FFFFFF")
            textSize = 12f
        }
        canvas.drawText("dip/tyk", 24f, HEIGHT - 24f, footerPaint)

        return bmp
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        var current = StringBuilder()

        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = StringBuilder(candidate)
            } else {
                lines.add(current.toString())
                if (lines.size >= maxLines) return lines
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) {
            lines.add(current.toString())
        }
        return lines
    }
}
