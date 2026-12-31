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
    /** Lit pixels of the dancing-Miku OLED — bright amber on GRUVBOX, bright cyan on MIKU. */
    val displayDance: Color,
    val greyBtn: Color,
    val greyBtnPressed: Color,
    val yellowBtn: Color,
    val yellowBtnPressed: Color,
    val redBtn: Color,
    val redBtnPressed: Color,
    val coralContrast: Color,
    /** Text on the Sound button ([yellowBtn]) — ink on a light fill, light on a dark one. */
    val yellowContrast: Color,
    /** Chip faces at rest and while active; the text on a chip is always the other one. */
    val chipFace: Color,
    val chipFaceActive: Color,
    /** Line accent: pad / FnKey corner sketches and the volume slider's active track. */
    val accent: Color,
)

/**
 * Joystick art for one theme: the generated ring/cap PNGs
 * (`tools/vintage_assets/build_hichord_joystick.py`, one set per palette —
 * the art bakes the theme's ink and cream, so it can't be tinted at runtime).
 */
data class JoystickArt(val ring: Int, val capRest: Int, val capPressed: Int)

/**
 * Built-in themes: [label] in settings, [palette] behind every token read,
 * [art] for the joystick.
 */
enum class ThemeId(val label: String, val palette: VintagePalette, val art: JoystickArt) {
    /**
     * Gruvbox light (morhetz/gruvbox): the app's default look. Light
     * backgrounds for shell and key faces, dark0 as ink, dark1 glass with
     * amber glyphs, neutral accents that darken to their faded siblings when
     * pressed. Chips rest cream and invert to ink.
     */
    GRUVBOX(
        label = "GRUVBOX",
        palette = VintagePalette(
            shell = Color(0xFFEBDBB2),          // light1 (bg1)
            cream = Color(0xFFFBF1C7),          // light0 (bg0)
            creamPressed = Color(0xFFD5C4A1),   // light2 (bg2)
            ink = Color(0xFF282828),            // dark0 — light-mode fg0
            displayBg = Color(0xFF3C3836),       // dark1
            displayFg = Color(0xFFD79921),      // neutral yellow — amber LCD
            displayRing = Color(0xFF665C54),    // dark3
            displayDance = Color(0xFFFABD2F),    // bright yellow — amber dance pixels
            greyBtn = Color(0xFF83A598),         // bright blue (slate aqua)
            greyBtnPressed = Color(0xFF458588), // neutral blue
            yellowBtn = Color(0xFFD79921),      // neutral yellow
            yellowBtnPressed = Color(0xFFB57614), // faded yellow
            redBtn = Color(0xFFCC241D),          // neutral red
            redBtnPressed = Color(0xFF9D0006),  // faded red
            coralContrast = Color(0xFFFBF1C7),  // light0
            yellowContrast = Color(0xFF282828), // dark0
            chipFace = Color(0xFFFBF1C7),       // light0
            chipFaceActive = Color(0xFF282828), // dark0
            accent = Color(0xFF282828),          // dark0
        ),
        art = JoystickArt(
            ring = R.drawable.joystick_ring_gruvbox,
            capRest = R.drawable.joystick_cap_rest_gruvbox,
            capPressed = R.drawable.joystick_cap_pressed_gruvbox,
        ),
    ),

    /**
     * Hatsune Miku, recolored after the reference mock: a teal shell, light
     * mint key faces and black-teal ink, built on her official image color
     * (`#39C5BB`, piapro.net). Pale Key, black Sound with mint text, pink
     * Mode / STOP / corner sketches / volume track, dark chips whose active
     * one turns mint, a black LCD with mint glyphs.
     */
    MIKU(
        label = "MIKU",
        palette = VintagePalette(
            shell = Color(0xFF2DC4B5),
            cream = Color(0xFF8CDED8),
            creamPressed = Color(0xFF4CC5BB),
            ink = Color(0xFF0B2121),
            displayBg = Color(0xFF0B1D1D),
            displayFg = Color(0xFF95ECDB),
            displayRing = Color(0xFF063A36),
            displayDance = Color(0xFF7DF9F4),   // bright cyan
            greyBtn = Color(0xFFC8D1D8),
            greyBtnPressed = Color(0xFFA9B8C2),
            yellowBtn = Color(0xFF122E2B),
            yellowBtnPressed = Color(0xFF1B3D39),
            redBtn = Color(0xFFEA307A),
            redBtnPressed = Color(0xFFC42566),
            coralContrast = Color(0xFFF4FCFB),
            yellowContrast = Color(0xFF8CDED8),
            chipFace = Color(0xFF0B2121),
            chipFaceActive = Color(0xFF8CDED8),
            accent = Color(0xFFEA307A),
        ),
        art = JoystickArt(
            ring = R.drawable.joystick_ring_miku,
            capRest = R.drawable.joystick_cap_rest_miku,
            capPressed = R.drawable.joystick_cap_pressed_miku,
        ),
    ),
}

/**
 * Active theme in snapshot state: every token getter reads [current] during
 * composition (and the draw phase), so a switch repaints the app from the
 * settings THEME row. Loaded from prefs before the first frame (AppViewModel)
 * and pushed again on every change (ui/EngineEffects).
 */
internal object AppTheme {
    var current: ThemeId by mutableStateOf(ThemeId.GRUVBOX)
}
