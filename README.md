# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.1.0 (Phase 4 — Ship)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

## Install

Grab the debug APK from the latest CI run, then install on your phone:

```bash
gh run list --workflow=build.yml --limit 1
gh run download --name app-debug   # paste the run id with -n as needed
```

Or open the artifact page on GitHub → **Actions** → latest green run → `app-debug`.

Uninstall any older build first if the signature differs.

## How to play

| Control | Action |
|--------|--------|
| **Pads 1–7** | Hold to play the diatonic chord for that degree (labels show the chord name) |
| **Key** | Cycle C → B |
| **Sound** | Cycle 6 presets: Soft, Organ, Brass, Pluck, Pad, Bass |
| **Quality** | Cycle default · Maj · Min · Dom7 · Maj7 · 9 · sus4 · dim · aug |
| **Mode** | Reserved (backlog) |
| **OLED** | Key, held chord, quality, sound |
| **Vol** | Master volume slider |

Settings (key, quality, sound, volume) persist across restarts. Portrait only.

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
