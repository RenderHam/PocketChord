# Vintage sun-faded comic UI

**Status: merged to `main`; Gruvbox is the default palette** · 2026-12-30

The Compose UI is restyled to a vintage sun-faded comic look: parchment shell,
ink outlines, hard offset shadows, muted mode fills. Purely presentational —
audio/MIDI/touch logic, state handling and gesture targets are untouched.

## Design rules

1. **Ink outline everywhere** — every face gets a 2–2.5 dp `Ink` border.
2. **Hard shadow, no blur** — an ink copy of the shape offset down-right
   (`HardShadow` in `Components.kt`). Controls that press (pads, FnKeys) drop
   their shadow while held and slide 2 dp into the freed space: matches the
   reference `pad_*_pressed` art, which has no baked shadow.
3. **Active = inversion** — chips/pills flip to the theme's active face and
   take the rest face as text (`ChipFaceActive` / `ChipFace`: ink face +
   cream text on GRUVBOX, mint face + ink text on MIKU) and keep their
   shadow.
4. **Pressed faces darken**, never elevation: `Cream` → `CreamPressed`;
   each mode fill ships a darker pressed pair.

## Palette (tokens in `Components.kt`)

The default `GRUVBOX` theme. Swatch names are from
[gruvbox](https://github.com/morhetz/gruvbox) (light mode unless noted):

| Token | Gruvbox swatch | Hex | Use |
|-------|----------------|-----|-----|
| `Shell` | light1 (bg1) | `#EBDBB2` | outer shell |
| `Cream` / `CreamPressed` | light0 (bg0) / light2 (bg2) | `#FBF1C7` / `#D5C4A1` | pad & chip faces (rest / pressed) |
| `Ink` | dark0 | `#282828` | outlines, hard shadows, glyphs on cream |
| `DisplayBg` / `DisplayFg` / `DisplayRing` | dark1 / neutral yellow / dark3 | `#3C3836` / `#D79921` / `#665C54` | LCD glass / amber glyphs / inset ring |
| `DisplayDance` | bright yellow | `#FABD2F` | dancing-Miku OLED pixels |
| `GreyBtn` (+ pressed) | bright blue / neutral blue | `#83A598` / `#458588` | Key button (slate mode fill) |
| `YellowBtn` (+ pressed) | neutral yellow / faded yellow | `#D79921` / `#B57614` | Sound button |
| `RedBtn` (+ pressed) | neutral red / faded red | `#CC241D` / `#9D0006` | Mode button, danger, stick highlight |
| `CoralContrast` | light0 | `#FBF1C7` | text/icons on coral |
| `YellowContrast` | dark0 | `#282828` | text on the Sound button |
| `ChipFace` / `ChipFaceActive` | light0 / dark0 | `#FBF1C7` / `#282828` | chip faces at rest / active (text is the other one) |
| `Accent` | dark0 | `#282828` | pad / FnKey corner sketches, volume slider active track |

### Themes

Palette tokens are not constants: each `Components.kt` accessor resolves
through the active `ThemeId` (`Theme.kt`) — a `VintagePalette`, a joystick
art set and a settings label held in snapshot state (`AppTheme.current`).
`GRUVBOX` (the default) is exactly the table above; adding a theme is one new
enum entry plus its generated joystick PNGs, and no call-site changes. The
choice persists as the `set_theme` pref (loaded before the first frame by
`AppViewModel`), the settings screen's THEME row cycles the registry, and the
nav-strip tint follows the active theme.

| Theme | Look |
|---|---|
| `GRUVBOX` (default) | gruvbox light — parchment keys, dark ink, amber LCD |
| `MIKU` | Hatsune Miku (after the reference mock) — teal shell, light-mint keys, black-teal ink, pale Key, black Sound with mint text, pink Mode / STOP / corner sketches / volume track, dark chips with mint text whose active one turns mint, black LCD with mint glyphs. System-bar icons stay dark on the teal shell. |

## Displays

Two OLEDs share one construction — ink bezel, `DisplayRing` inset, `DisplayBg`
glass — and differ only in what lights up:

- **Status OLED** (`OledDisplay`, top bar): key, chord and scope text in
  `DisplayFg`.
- **Dancing Miku OLED** (`MikuDisplay`, beside the joystick): eight pixel
  poses in `DisplayDance` (bright amber on GRUVBOX, bright cyan on MIKU),
  played from one theme-independent sheet (`miku_dance.png`: white + alpha,
  exactly three levels — off, dim, bright — tinted at runtime). Nearest-
  neighbour scaling with whole-pixel cells keeps it crisp, and the frame
  counter is read in the draw phase only, so the dance redraws without
  recomposing anything.

## Assets — three PNGs per theme and one shared

The app is 100% Jetpack Compose. `painterResource()` decodes plain PNG and
`<vector>` XML only: **9-patch stretch chunks are never applied** by
BitmapPainter and `<selector>` StateList drawables have no consumer, so
committing `*.9.png` or `btn_mode_*.xml` would ship dead resources.

- `app/src/main/res/drawable/joystick_{ring,cap_rest,cap_pressed}_<theme>.png`
  — square art produced by the asset pipeline
  (`tools/vintage_assets/build_hichord_joystick.py` is the in-repo generator:
  the geometry is fixed, the colors come from each theme's ink / cream /
  cream-pressed, so every theme commits its own set), loaded with
  `ContentScale.Fit` so it can never distort.
- `app/src/main/res/drawable-nodpi/miku_dance.png` — the dancing Miku for the
  second OLED: eight 64×64 frames in one sheet, every pixel exactly off, dim
  or bright (white + alpha). `tools/vintage_assets/build_miku_dance.py` builds
  it from the AI-generated `source/miku-sheet.jpg` (it centres each frame,
  thresholds the line art and samples 64×64 cells of coverage: bright where
  the untouched art covers a cell, at least dim where the art thickened by
  one pixel covers it, which reconnects outlines thinner than a cell).
  `nodpi` keeps the decode 1:1 and `MikuDisplay` tints the sheet in the
  theme's `DisplayDance` color, so one asset serves every theme.
- Everything else — pads, FnKeys, chips, LCD, shell — is Compose-native:
  palette tokens, `border()` and `HardShadow`. Resolution-independent, and no
  per-device stretching (the HTML reference uses `object-fit: fill`, which
  would distort pads on unusual aspect ratios).
- `tools/vintage_assets/validate_assets.py` runs in CI before Gradle: PNG
  integrity + expected dimensions, rejects `*.9.png` / non-vector XML, and
  checks the committed ↔ `R.drawable` references both ways. Stdlib-only —
  ubuntu system `python3`, no Pillow, no Android SDK.

### Missing-drawables inventory — nothing else is consumed

| Pipeline output / placeholder | Consumed by the app? | Resolution |
|---|---|---|
| `joystick_{ring,cap_rest,cap_pressed}_<theme>.png` | **Yes** — `painterResource` in `Joystick` (active theme's set) | committed to `res/drawable/` |
| `miku-sheet.jpg` (AI sprite sheet, eight poses) | **Yes** — only as the source of `miku_dance.png` | kept in `tools/vintage_assets/source/`; reduced to three levels by `build_miku_dance.py` |
| `bg_hichord_speaker` | No — `SpeakerGrill` draws the dots on Canvas | none needed |
| `ic_hichord_key/wave/clock/gear` | No — gear is `Icons.Filled.Settings`; Key/Sound/Mode are text labels | none needed |
| LCD frame / bezel | No — ink bezel + inset ring are `border()` chains in `HiChordScreen` | none needed |
| `btn_mode_*.xml`, `vol_thumb_selector.xml`, `joystick_cap_selector.xml` | No — Compose has no StateList consumer | pressed states handled in Kotlin |
| `vol_track_rail.9.png`, `vol_thumb_split.png` | No — Material3 `Slider` renders track/thumb | `SliderDefaults.colors` |
| `pad_chord_*`, `pad_mode_*` (PNG/`.9.png`) | No — `PadButton`/`FnKey` are Compose | tokens + `HardShadow`; also avoids the baked-inset clipping trap (prompt §3.5): no bitmap insets to misalign against label bounds |

## Bottom chip bar

The seven fixed-width chips (Scale · V.Lead · Glide · VOC · OSC · LOOP · STOP)
total ~416 dp — wider than a 360 dp screen. The Row now carries
`horizontalScroll(rememberScrollState())`: fixed widths never compress, and
every chip stays reachable by scroll instead of clipping (the "(scroll)"
behavior the README already documents). Toggle states and the per-chip 10 Hz
recomposition scopes (stability-plan F6/S2a) are preserved.

## Device-test fixes (manual pass, 2026-12-26)

Found on a landscape device with visible status bar and right-edge 3-button
navigation:

- **Curved arrows removed** — the rotation arrows baked into
  `joystick_ring.png` are gone from the generator; the ring art is now
  cardinal ticks + pointers + hatching only.
- **Bigger joystick** — cell 120 → 136 dp, knob 48 → 56 dp, max pull
  36 → 40 dp (knob half + pull still equals half the cell, so the knob can
  never leave the cell), highlight dot 28 → 34 dp. The ring art is
  scaled ×1.2 in the generator (fills 65 % → 81 % of its canvas), so the
  visible ring grows ~40 %; drag/deadzone/sector logic is untouched. The
  generator's `<vector>`/`<selector>` writers were deleted with it — never
  committed, and rerunning the generator used to trip `validate_assets.py`.
- **OLED text no longer clipped** — the migration's bezel chain left the
  3-line block with 46 dp inside the 68 dp box (pre-migration: 52 dp), which
  cut "press a chord"; text padding vertical 8 → 5 dp restores 52 dp.
- **System bars blend with the window** — the shell is drawn outside
  `windowInsetsPadding` (edge to edge, with no device-frame outline — the
  3 dp rounded ink border was removed on 2026-12-31), so a visible status
  bar sits *inside* the window
  instead of leaving a gap above it; content stays inset, so no UI ever
  overlaps the bars (hiding the status bar in settings still works). The
  3-button nav strip takes the `Shell` tint via `window.navigationBarColor`
  (deprecated at targetSdk 35 but still colors 3-button nav; where it is
  ignored, the Shell drawn behind the bars shows through) with dark buttons
  for contrast.

### Round 2 (same day, 2026-12-26)

- **Corner sketches restored** — the reference art's corner scratches are back
  as Compose `drawBehind` line work: six diagonal strokes at top-left and
  bottom-right plus four short ticks at the other two corners on chord pads,
  three stronger/fainter pairs on Key/Sound/Mode (geometry mirrors the
  reference generators' `draw_keycap_hatching` / `draw_corner_hatching`).
- **Joystick lock dot on an octagon** — all eight quality locks now sit on
  one 48 dp radius (on the ring art) instead of the old ±48/±48 table, which
  put diagonals at radius 68 out at the cell corners (the "square angles"
  behavior). Drag/deadzone/sector logic is untouched.
- **OLED lines no longer collide** — the status column is top-aligned, so the
  chord line and the `Play · R · Reverb` line sit in separate bands, and both
  right-column lines are capped at one line with ellipsis so long statuses can
  never wrap down into the chord line.
- **Degree badges removed** — the tinted number chips on chord pads are gone
  (the pad shows only the chord name), and the `pad badge tints` palette row
  goes with them.

### Round 3 (2026-12-31)

- **Mixer no longer shrinks the pads or joystick** — opening the mixer (hold
  LOOP) used to add a ~48 dp cell strip under the pads; the fixed-height
  screen took that height from the area above, so the pads scaled down and
  the joystick was squeezed. The T1–T6 / MET cells now take the place of the
  mode chips in the bottom chip row (compact 44 dp pills in the same 30 dp
  row; LOOP and STOP stay put, so holding LOOP still closes it), and the
  status line above carries the mixer's hints.

## Verify

Local (no Android SDK required):

```bash
python3 tools/vintage_assets/validate_assets.py
```

Cloud is the gate, as always: `./gradlew check` + `assembleDebug` on GitHub
Actions (the workflow runs the asset validation first, so a bad drawable fails
in seconds).
