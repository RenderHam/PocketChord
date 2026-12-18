# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.2.0 + Phase 23 (chromatic tuner + metronome toggle)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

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
| **Joystick** | **Drag** for voicing: ↑maj/min ↗dom7 →maj7 ↘9 ↓sus4 ↙6 ←dim ↖aug · **tap knob = reset** |
| **Key** (grey) | **Tap** = next key · **hold** = key menu (stick ←/→ key, ↑/↓ octave) |
| **Sound** (yellow) | **Tap** = next preset · **hold** = sound menu (stick ←/→ sound, **↑ = fx** Off/Delay/Chorus/Reverb/LPF/Dly+Cho/Flang/Trem/Drive, **↓ = envelope** TOUCH/PLUCK/SWELL/LONG/SHORT/SUSTAIN) |
| **Mode** (red) | **Tap** = Play → Strum → Lead → Arp → Drone → Repeat → Seq → Drums → Loops · **hold** = mode menu (Arp ↑/↓ rate · Repeat ↑/↓ div · Seq ↑ play / ↓ clear · Drums ↑/↓ kit · Loops ↑/↓ genre) |
| **Loop** (green) | **Tap** = open/close the recorder/looper progress screen — recording keeps running in any mode |
| **Tune** (blue) | **Tap** = open/close the chromatic tuner (mic) — play a single note, needle shows cents |
| **Display** | Key, chord, quality, mode, fx, bpm · **tap = cycle inv** · **hold = reset inv** |
| **Scale chips** | Maj · Min · Dor · Mix · Harm · Mel · Phr · Lyd · Loc (scroll) · **V.Lead** · **Glide** |
| **Vol** | Master volume |
| **TAP** | Tap 2–4 times to set BPM — **delay locks to quarter notes** |

**Strum** rolls notes ascending (~45 ms apart). **Drone** latches a chord until you play another or open a menu. **Drums** maps pads to Kick · Snare · CH · OH · Clap · Tom · Perc (procedural hits; kits Classic/Electro/Room). **Loops** plays a bar of 16ths at TAP BPM — genres Rock/Funk/HipHop/Techno/Jazz/Latin (Mode hold + ↑/↓); pads still fire one-shots over the groove.

The green **Loop** button is a **global recorder/looper** (not a mode): it captures the whole mix — chords, arp, drone, sequencer, drums — and keeps recording across mode changes. Knob tap on its progress screen = Empty→Rec→Play→Overdub on the selected layer; the screen shows transport state, elapsed/loop time, a position bar with quarter-note ticks, and tappable T1–T6/MET chips (tap = select). **Hold a pad = mute** that layer (1–6, 7 = metronome), **hold knob = clear** selected (MET clears all). Layers play back through the master FX; session length quantizes up to a bar at TAP BPM. The metronome click is toggleable: select the **MET** chip + knob tap (or hold pad 7), and the chip shows `♪`/`x` — the choice persists.

The blue **Tune** button opens a **chromatic tuner** over the display: it listens on the microphone (permission requested on first use), detects the pitch of a single note, and shows the nearest note (e.g. `A4`), frequency in Hz, and a cents needle (green ≤ ±5¢, yellow ≤ ±15¢, red beyond). Pads and synth stay live while the tuner is open; it stops automatically when the app pauses.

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
