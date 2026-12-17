# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.1.0 + Phase 7 (hardware UI: joystick + menus)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

## Install

Grab the debug APK from the latest CI run, then install on your phone:

```bash
gh run list --workflow=build.yml --limit 1
gh run download --name app-debug   # paste the run id with -n as needed
```

Or open the artifact page on GitHub → **Actions** → latest green run → `app-debug`.

Uninstall any older build first if the signature differs.

## How to play

Mirrors the hardware (see [manual](https://updater.hichord.shop/manual/)):

| Control | Action |
|--------|--------|
| **Pads 1–7** | Hold to play diatonic chords — layout is hardware **2·4·6 / 1·3·5·7** |
| **Joystick** | 8-way voicing: ↖aug ↑maj/min ↗dom7 →maj7 ↘9 ↓sus4 ↙6 ←dim · **● resets** (stays until center) |
| **Key** (grey) | Opens key menu — joystick ←/→ key, ↑/↓ octave, ● exit |
| **Sound** (yellow) | Opens sound menu — joystick ←/→ preset, ● exit |
| **Mode** (red) | Opens mode menu — **Play · Strum · Lead · Drone**, joystick ←/→ pick, ● exit |
| **Display** | Key, chord, quality, mode · **tap = cycle inversion** |
| **Scale chips** | Maj · Min · Dor · Mix (app extra) |
| **Vol** | Master volume |

**Strum** rolls notes ascending (~45 ms apart). **Drone** latches a chord until you play another or open a menu.

Settings persist across restarts. Portrait only.

## Build (cloud only — no local Android SDK)

```bash
gh workflow run build.yml   # optional; push to main also builds
gh run watch
gh run download --name app-debug
```

CI runs `./gradlew check` (unit tests + lint) then `assembleDebug`.

## Layout

```
app/src/main/java/com/renderham/pocketchord/
  theory/    pure chord math (tested)
  audio/     synth engine: Oscillator, ADSR, SynthCore, Preset, AudioEngine
  MainActivity.kt
```
