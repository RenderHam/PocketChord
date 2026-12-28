package com.renderham.pocketchord

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Complete color set for one app theme. Every palette token the UI reads
 * (the `internal val` accessors in `Components.kt`) resolves through the
 * active [ThemeId], so a new theme is one new enum entry — zero call-site
 * changes. Values and design rules: docs/vintage-comic-ui.md.
 */
data class VintagePalette(
    val shell: Color,
    val cream: Color,
    val creamPressed: Color,
    val ink: Color,
    val displayBg: Color,
    val displayFg: Color,
    val displayRing: Color,
    val greyBtn: Color,
    val greyBtnPressed: Color,
    val yellowBtn: Color,
    val yellowBtnPressed: Color,
    val redBtn: Color,
    val redBtnPressed: Color,
    val coralContrast: Color,
)

/** Selectable app themes: [label] in settings, [palette] behind every token read. */
enum class ThemeId(val label: String, val palette: VintagePalette) {
    /** The shipped sun-faded comic look — the palette documented in the docs. */
    VINTAGE(
        label = "VINTAGE",
        palette = VintagePalette(
            shell = Color(0xFFE4D5B5),
            cream = Color(0xFFE8D9BC),
            creamPressed = Color(0xFFD1BE9B),
            ink = Color(0xFF231F1D),
            displayBg = Color(0xFF26312B),
            displayFg = Color(0xFF9BC2AC),
            displayRing = Color(0xFF4A5B51),
            greyBtn = Color(0xFF7F8F94),
            greyBtnPressed = Color(0xFF647378),
            yellowBtn = Color(0xFFD49E34),
            yellowBtnPressed = Color(0xFFB27F20),
            redBtn = Color(0xFFC2513B),
            redBtnPressed = Color(0xFF9B3B2A),
            coralContrast = Color(0xFFEFE3C8),
        ),
    ),
}

/**
 * Active theme in snapshot state: every token getter reads [current] during
 * composition (and the draw phase), so a switch repaints the app from the
 * settings THEME row. Set from prefs before the first frame (AppViewModel);
 * the nav-bar tint follows in MainActivity.
 */
internal object AppTheme {
    var current: ThemeId by mutableStateOf(ThemeId.VINTAGE)
}
