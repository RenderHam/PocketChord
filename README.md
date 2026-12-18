# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.2.0 + Phase 22 (Looper + progress screen; voicing banks removed)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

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
| **Mode** (red) | **Tap** = Play → Strum → Lead → Arp → Drone → Repeat → Seq → Drums → Loops → Looper · **hold** = mode menu (Arp ↑/↓ rate · Repeat ↑/↓ div · Seq ↑ play / ↓ clear · Drums ↑/↓ kit · Loops ↑/↓ genre · Looper ↑/↓ track) |
| **Loop** (green) | **Tap** = open/close the looper progress screen (enters Looper mode; pads stay live) |
| **Display** | Key, chord, quality, mode, fx, bpm · **tap = cycle inv** · **hold = reset inv** |
| **Scale chips** | Maj · Min · Dor · Mix · Harm · Mel · Phr · Lyd · Loc (scroll) · **V.Lead** · **Glide** |
| **Vol** | Master volume |
| **TAP** | Tap 2–4 times to set BPM — **delay locks to quarter notes** |

**Strum** rolls notes ascending (~45 ms apart). **Drone** latches a chord until you play another or open a menu. **Drums** maps pads to Kick · Snare · CH · OH · Clap · Tom · Perc (procedural hits; kits Classic/Electro/Room). **Loops** plays a bar of 16ths at TAP BPM — genres Rock/Funk/HipHop/Techno/Jazz/Latin (Mode hold + ↑/↓); pads still fire one-shots over the groove. **Looper** = 6 loop tracks + metronome: knob tap = Empty→Rec→Play→Overdub on the selected track (Mode hold + ↑/↓ picks T1–T6/MET), pads hold a chord to record, **hold a pad = mute** (1–6 tracks, 7 = metronome), **hold knob = clear** selected (MET clears all); OLED shows `1○2▶…` states. The green **Loop** button opens the progress screen: transport state + elapsed/loop time, a position bar with quarter-note ticks, and tappable track chips (tap = select) — pads and joystick stay live while recording.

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
