# Vintage sun-faded comic UI

**Status: on branch `ui/vintage-comic-migration`** · 2026-12-26

The Compose UI is restyled to a vintage sun-faded comic look: parchment shell,
ink outlines, hard offset shadows, muted mode fills. Purely presentational —
audio/MIDI/touch logic, state handling and gesture targets are untouched.

## Design rules

1. **Ink outline everywhere** — every face gets a 2–2.5 dp `#231F1D` border.
2. **Hard shadow, no blur** — an ink copy of the shape offset down-right
   (`HardShadow` in `Components.kt`). Controls that press (pads, FnKeys) drop
   their shadow while held and slide 2 dp into the freed space: matches the
   reference `pad_*_pressed` art, which has no baked shadow.
3. **Active = inversion** — chips/pills flip to ink face + cream text and keep
   their shadow (reference `.pill.active { background: #231F1D; color: #E8D9BC }`).
4. **Pressed faces darken**, never elevation: cream `#E8D9BC` → `#D1BE9B`;
   each mode fill ships a darker pressed pair.

## Palette (tokens in `Components.kt`)

| Token | Hex | Use |
|-------|-----|-----|
| `Shell` | `#E4D5B5` | outer parchment |
| `Cream` / `CreamPressed` | `#E8D9BC` / `#D1BE9B` | pad & chip faces (rest / pressed) |
| `Ink` | `#231F1D` | outlines, hard shadows, glyphs on cream |
| `DisplayBg` / `DisplayFg` / `DisplayRing` | `#26312B` / `#9BC2AC` / `#4A5B51` | LCD glass / glyphs / inset ring |
| `GreyBtn` (+ pressed) | `#7F8F94` / `#647378` | Key button (slate mode fill) |
| `YellowBtn` (+ pressed) | `#D49E34` / `#B27F20` | Sound button |
| `RedBtn` (+ pressed) | `#C2513B` / `#9B3B2A` | Mode button, danger, stick highlight |
| `CoralContrast` | `#EFE3C8` | text/icons on coral |

### Themes

Palette tokens are not constants: each `Components.kt` accessor resolves
through the active `ThemeId` (`Theme.kt`) — a `VintagePalette` + settings
label held in snapshot state (`AppTheme.current`). `VINTAGE` is exactly the
table above; adding a theme is one new enum entry and no call-site changes.
The choice persists as the `set_theme` pref (loaded before the first frame
by `AppViewModel`) and the settings screen's THEME row cycles the registry;
the nav-strip tint follows the active theme.

## Assets — why only three PNGs

The app is 100% Jetpack Compose. `painterResource()` decodes plain PNG and
`<vector>` XML only: **9-patch stretch chunks are never applied** by
BitmapPainter and `<selector>` StateList drawables have no consumer, so
committing `*.9.png` or `btn_mode_*.xml` would ship dead resources.

- `app/src/main/res/drawable/joystick_{ring,cap_rest,cap_pressed}.png` —
  square art produced by the asset pipeline
  (`tools/vintage_assets/build_hichord_joystick.py` is the in-repo reference
  generator), loaded with `ContentScale.Fit` so it can never distort.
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
| `joystick_{ring,cap_rest,cap_pressed}.png` | **Yes** — `painterResource` in `Joystick` | committed to `res/drawable/` |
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
- **System bars blend with the window** — the ink frame is drawn outside
  `windowInsetsPadding`, so a visible status bar sits *inside* the window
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

## Verify

Local (no Android SDK required):

```bash
python3 tools/vintage_assets/validate_assets.py
```

Cloud is the gate, as always: `./gradlew check` + `assembleDebug` on GitHub
Actions (the workflow runs the asset validation first, so a bad drawable fails
in seconds).
