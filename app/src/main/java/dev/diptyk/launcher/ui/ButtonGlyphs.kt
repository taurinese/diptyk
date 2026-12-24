package dev.diptyk.launcher.ui

import dev.diptyk.launcher.library.Brand
import dev.diptyk.launcher.library.SystemId
import dev.diptyk.launcher.library.SystemRegistry

data class ButtonGlyph(
    val symbol: String,
    val accentHex: Int,
)

data class ConsoleButtonSet(
    val favorite: ButtonGlyph,
    val inspect: ButtonGlyph,
    val play: ButtonGlyph,
    val back: ButtonGlyph,
)

/**
 * Resolves face-button prompts for the active game's platform.
 * Sony systems display PlayStation geometric badges (□ / △ / ✕ / ○);
 * every other platform group displays monochrome circular X / Y / A / B badges.
 */
object ButtonGlyphs {

    private val PLAYSTATION = ConsoleButtonSet(
        favorite = ButtonGlyph("□", 0xFFE091C9.toInt()),
        inspect = ButtonGlyph("△", 0xFF6FE3B5.toInt()),
        play = ButtonGlyph("✕", 0xFF7FB8FF.toInt()),
        back = ButtonGlyph("○", 0xFFFF8B8B.toInt()),
    )

    /**
     * Neutral monochrome prompts. SNK, NEC and the multi-vendor Arcade group keep
     * this set rather than imitating a console-specific button layout we do not model.
     */
    private val MONOCHROME = ConsoleButtonSet(
        favorite = ButtonGlyph("X", 0xFFFAFAFA.toInt()),
        inspect = ButtonGlyph("Y", 0xFFFAFAFA.toInt()),
        play = ButtonGlyph("A", 0xFFFAFAFA.toInt()),
        back = ButtonGlyph("B", 0xFFFAFAFA.toInt()),
    )

    fun forBrand(brand: Brand): ConsoleButtonSet = when (brand) {
        Brand.SONY -> PLAYSTATION
        Brand.NINTENDO, Brand.SEGA, Brand.SNK, Brand.NEC, Brand.ARCADE -> MONOCHROME
    }

    fun forSystem(systemId: SystemId?): ConsoleButtonSet {
        if (systemId == null) return MONOCHROME
        return forBrand(SystemRegistry.specFor(systemId).brand)
    }
}
