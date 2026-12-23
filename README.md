# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a pad, hear a perfect chord.

**Status: v0.6.8 + Phase 38b (MIDI send ANR fix)** — see [`PLAN.md`](PLAN.md) and [`AGENTS.md`](AGENTS.md).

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
| **Sound** (yellow) | **Tap** = next preset · **hold** = sound menu (stick ←/→ sound, **↑ = fx** Off/Delay/Chorus/Reverb/LPF/Dly+Cho/Flang/Trem/Drive, **↓ = envelope** TOUCH/PLUCK/SWELL/LONG/SHORT/SUSTAIN/KEYS — picking a shape clears any fine-tune) · **hold + stick click** = random sound |
| **Mode** (red) | **Tap** = Play → Strum → Lead → Arp → Drone → Repeat → Seq → Drums → Loops → MIC · **hold** = mode menu (Arp ↑/↓ rate · Repeat ↑/↓ div · Seq ↑ play / ↓ clear · Drums ↑/↓ kit · Loops ↑/↓ genre) · **hold + stick click** = random pattern |
| **Display** | Key, chord, quality, mode, fx, bpm · **tap = cycle inv** · **hold = reset inv** · **OSC chip = live scope** |
| **Scale chips** | Maj · Min · Dor · Mix · Harm · Mel · Phr · Lyd · Loc · MPent · mPent · Blues (scroll) · **V.Lead** · **Glide** (cycles OFF/SHORT/MEDIUM/LONG) · **VOC** · **OSC** · **MIDI** · **LOOP** · **STOP** (scroll) |
| **Vol** | Master volume |
| **⚙ gear** (top-right corner) | **Settings**: voice pool 8/4/2/1, glide level, bass OFF/ROOT/SLASH, strum speed, MIDI In gate, stereo spread (ON = detuned right channel, OFF = mono), status bar HIDDEN/VISIBLE, envelope fine-tune wheels (attack/release 0.1–5000 ms on top of the named shape), vocoder formant/Q/gate/noise/attack/release, output level HOT/LINE, two-tap **factory reset** |
| **TAP** | Tap 2–4 times to set BPM — **delay locks to quarter notes** |
| **Sound + Mode** | **Press together** = preset menu: stick ←/→ picks **P1–P4**, ↑ = save, ↓ = load (confirm with ↑ yes / ↓ no); `*` = saved, auto-closes after 5 s · a chord press also closes it |

**Strum** rolls notes ascending (~45 ms apart; speed adjustable in Settings). **Drone** latches a chord until you play another or open a menu. **Drums** maps pads to Kick · Snare · CH · OH · Clap · Tom · Perc (procedural hits; kits Classic/Electro/Room). **Loops** plays a bar of 16ths at TAP BPM — genres Rock/Funk/HipHop/Techno/Jazz/Latin (Mode hold + ↑/↓); pads still fire one-shots over the groove.

**Bass** (Settings): OFF / ROOT (root note two octaves down under every chord) / SLASH (fifth two octaves down; third on minor triads, fourth on sus4). LEAD mode stays root-only.

**Randomizers** (hold a menu's button + click the stick, dice splash follows): **Sound menu** = new preset/fx/envelope (key & tempo stay) · **Mode menu** = new seq pattern, arp order and arp rate (sound stays) · **Key menu** = the full slot-machine (sound, key, scale, tempo, patterns).

**VOC** (chips row) toggles the 12-band vocoder — needs mic permission. Your voice is analyzed in real time and shapes the synth's spectrum; silence or breath closes the gate (output mutes), and the gate keeps adapting to steady room noise on its own. **NOISE** (Settings) adds band-filtered hiss for consonants (0–100 %, starts high). While it's on, chorus/flanger/delay/LPF are switched off and refuse to return (`FX LIMIT` flashes).

**OSC** (chips row) turns the display into a live oscilloscope of the final output — synth, drums, FX and vocoder as you hear them, ~30 fps, with the chord name and mode overlaid. Menus and status flashes take over the screen as usual; tap the chip again for the normal display.

**MIC** (Mic Sample mode): hold pad 1 to record up to 3 s from the mic (permission needed). The take is trimmed, peak-normalized and pitch-detected; when a pitch is found it's tuned to C, saved to app storage (survives restart) and the mode jumps to **Lead** — pads then play your sample at different pitches. No clear pitch shows `NO PITCH` and you stay in MIC to retry.

**MIDI** (chip): mirrors what you play to the first connected MIDI device — class-compliant USB interfaces work with no extra app. Tap = connect and switch on, tap again = off (All Notes Off first); with nothing plugged the status flashes `NO MIDI`, and unplugging mid-song shows `MIDI LOST` and switches off. The internal synth keeps sounding either way. While MIDI is on the app also streams **MIDI clock** — Start/Stop plus `0xF8` ticks at 24/ppq paced to the TAP BPM — so external sequencers and drum machines slave to PocketChord (backgrounding sends Stop, returning sends Start).

**MIDI IN** (Settings, default OFF): plug in a class-compliant controller and its notes play the current sound **with velocity** — any channel; in **Drums** mode the manual's map applies (36 kick · 38 snare · 42 CH · 46 OH · 56 bell). CC64 is the sustain pedal, CC120/123 panic, other CCs are ignored; the status flashes `MIDI IN ON` / `NO MIDI IN` / `MIDI IN LOST`.

**LOOP** (chips row): the looper — tap to arm the selected track (starts on the next bar; sets BPM 120 if you haven't tapped one), tap while recording to close at the next whole bar, tap while playing to toggle overdub. **Hold** opens the mixer overlay: seven cells **T1–T6 + MET** — tap a cell to mute that track (MET toggles the metronome click), hold a cell to clear that track (hold MET wipes the whole loop session); stick **←/→** picks which track LOOP drives, stick **↑/↓** sets its level (MET = click level), stick click closes. Chords keep playing while the overlay is open. Takes record the live mix of whatever mode you're in (post-FX — never the looper's own playback and never the click), survive restart, and auto-close at 8 bars / 32 s with a `CAPPED` flash. The status line shows `LOOP T3 ○ARM · ●REC · ▶ · OD · ■` — and while a take is playing, overdubbing or stopped it also shows position as `▶ 2.4/8.0s` (current / take length, refreshed 10× a second).

**STOP** (chips row): global transport — tap **STOP** to silence every playing track at once and rewind it to loop start (takes are kept; a recording in flight is never interrupted), tap **PLAY** to start them all together from the downbeat. With no takes yet the tap flashes `EMPTY`. A stopped track also restarts from its LOOP chip tap. **Hold STOP** = undo the selected track's last overdub pass (one level — the take returns to how it sounded before that pass and drops back to plain playback; flashes `UNDID`, or `NO UNDO` when there's nothing to roll back).

Settings persist across restarts. Landscape only.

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
