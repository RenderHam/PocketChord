# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.2.0 + Phase 29 (MIDI out)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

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
| **Joystick** | **Drag** for voicing: ↑maj/min ↗dom7 →maj7 ↘9 ↓sus4 ↙6 ←dim ↖aug · **tap knob = reset** · **hold knob = arp order** (Arp mode: UP/DOWN/UPDN/RAND) |
| **Key** (grey) | **Tap** = next key · **hold** = key menu (stick ←/→ key, ↑/↓ octave) · **hold + stick click** = random all |
| **Sound** (yellow) | **Tap** = next preset · **hold** = sound menu (stick ←/→ sound, **↑ = fx** Off/Delay/Chorus/Reverb/LPF/Dly+Cho/Flang/Trem/Drive, **↓ = envelope** TOUCH/PLUCK/SWELL/LONG/SHORT/SUSTAIN) · **hold + stick click** = random sound |
| **Mode** (red) | **Tap** = Play → Strum → Lead → Arp → Drone → Repeat → Seq → Drums → Loops → HIRO → MIC · **hold** = mode menu (Arp ↑/↓ rate · Repeat ↑/↓ div · Seq ↑ play / ↓ clear · Drums ↑/↓ kit · Loops ↑/↓ genre) · **hold + stick click** = random pattern |
| **Display** | Key, chord, quality, mode, fx, bpm · **tap = cycle inv** · **hold = reset inv** |
| **Scale chips** | Maj · Min · Dor · Mix · Harm · Mel · Phr · Lyd · Loc (scroll) · **V.Lead** · **Glide** · **VOC** |
| **Vol** | Master volume |
| **TAP** | Tap 2–4 times to set BPM — **delay locks to quarter notes** |
| **Sound + Mode** | **Press together** = preset menu: stick ←/→ picks **P1–P4**, ↑ = save, ↓ = load (confirm with ↑ yes / ↓ no); `*` = saved, auto-closes after 5 s · a chord press also closes it |

**Strum** rolls notes ascending (~45 ms apart). **Drone** latches a chord until you play another or open a menu. **Drums** maps pads to Kick · Snare · CH · OH · Clap · Tom · Perc (procedural hits; kits Classic/Electro/Room). **Loops** plays a bar of 16ths at TAP BPM — genres Rock/Funk/HipHop/Techno/Jazz/Latin (Mode hold + ↑/↓); pads still fire one-shots over the groove.

**Randomizers** (hold a menu's button + click the stick, dice splash follows): **Sound menu** = new preset/fx/envelope (key & tempo stay) · **Mode menu** = new seq pattern, arp order and arp rate (sound stays) · **Key menu** = the full slot-machine (sound, key, scale, tempo, patterns).

**VOC** (chips row) toggles the 12-band vocoder — needs mic permission. Your voice is analyzed in real time and shapes the synth's spectrum; silence or breath closes the gate (output mutes), and chorus/flanger/delay/LPF step aside while it's on.

**MIC** (Mic Sample mode): hold pad 1 to record up to 3 s from the mic (permission needed). The take is trimmed, peak-normalized and pitch-detected; when a pitch is found it's tuned to C, saved to app storage (survives restart) and the mode jumps to **Lead** — pads then play your sample at different pitches. No clear pitch shows `NO PITCH` and you stay in MIC to retry.

**HIRO** (Chord Hiro mode): a rhythm game over authored chord progressions — 10 songs across 5 tiers (Folk · Rock · Modern · Jazz · Fusion), each debuting one skill (the vi button, sus4, half-bar pushes, borrowed iv, 7ths, secondary dominants). Stick ←/→ picks the level, click starts; hit each chord with the pads as it crosses the playhead — Perfect / Great / OK / Miss scoring with streaks, results screen, click = next level. Down = practice mode (slower, `P` badge, ↑/↓ sets speed 50–100%). The song sets key, sound and tempo; your setup is restored when you leave. Hold the stick ~0.8 s = EXIT GAME.

**MIDI** (chip): mirrors what you play to the first connected MIDI device — class-compliant USB interfaces work with no extra app. Tap = connect and switch on, tap again = off (All Notes Off first); with nothing plugged the status flashes `NO MIDI`, and unplugging mid-song shows `MIDI LOST` and switches off. The internal synth keeps sounding either way.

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
