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
     * pressed.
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
            greyBtn = Color(0xFF83A598),         // bright blue (slate aqua)
            greyBtnPressed = Color(0xFF458588), // neutral blue
            yellowBtn = Color(0xFFD79921),      // neutral yellow
            yellowBtnPressed = Color(0xFFB57614), // faded yellow
            redBtn = Color(0xFFCC241D),          // neutral red
            redBtnPressed = Color(0xFF9D0006),  // faded red
            coralContrast = Color(0xFFFBF1C7),  // light0
        ),
        art = JoystickArt(
            ring = R.drawable.joystick_ring_gruvbox,
            capRest = R.drawable.joystick_cap_rest_gruvbox,
            capPressed = R.drawable.joystick_cap_pressed_gruvbox,
        ),
    ),

    /**
     * Hatsune Miku: a dark theme built on her official image color
     * (`#39C5BB`, piapro.net). Graphite shell and key faces, cool-white ink
     * (outlines and hard shadows read as backlight), teal LCD glyphs and Key
     * fill, pink and red accents. System-bar icons go light on this shell.
     */
    MIKU(
        label = "MIKU",
        palette = VintagePalette(
            shell = Color(0xFF1B1D21),
            cream = Color(0xFF26292E),
            creamPressed = Color(0xFF32363C),
            ink = Color(0xFFE3F2F0),
            displayBg = Color(0xFF0C1516),
            displayFg = Color(0xFF39C5BB),      // official image color
            displayRing = Color(0xFF1F3D3C),
            greyBtn = Color(0xFF1F8C86),       // deep teal — light ink text stays readable
            greyBtnPressed = Color(0xFF166E69),
            yellowBtn = Color(0xFFC7529B),     // pink accent
            yellowBtnPressed = Color(0xFFA5417F),
            redBtn = Color(0xFFD64550),        // the red "01"
            redBtnPressed = Color(0xFFA83640),
            coralContrast = Color(0xFFFFF1F3),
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
 * settings THEME row. Set from prefs before the first frame (AppViewModel);
 * the nav-bar tint follows in ui/EngineEffects.
 */
internal object AppTheme {
    var current: ThemeId by mutableStateOf(ThemeId.GRUVBOX)
}
