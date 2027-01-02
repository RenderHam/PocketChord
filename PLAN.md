# PLAN.md — PocketChord (Android HiChord)

Status: **v0.6.44 — FOCUS SHIFT: stability / performance / architecture** — S0 measurement + S1 latency rework **field-confirmed: p50 ≈ 15 ms handoff (+~20 ms queue), 0 underruns, jank 0.7 %**; S0b loopback stats channel hardened; **S2 UI jank shipped; S3 toolchain shipped (R8 · AGP 9.5.3/Gradle 9.6/Kotlin 2.2.10/Compose BOM 2026.12.00/compileSdk 37.2 · Baseline Profile in CI); S4 ViewModel shipped (AppViewModel, factory reset without recreate); S5 engine command queue shipped (F13 closed — command queue, render thread is sole writer; v0.6.24 audit: producer lock + queued vocoder reset)**; next wave S7 MainActivity decomposition per [`docs/stability-plan.md`](docs/stability-plan.md); feature backlog deferred, see [`docs/backlog.md`](docs/backlog.md); v0.6.44 personalization: swappable themes (Gruvbox default, Miku theme); v0.6.45 mixer cells move into the chip row so the pads no longer shrink; v0.6.46 dancing-Miku OLED beside the joystick (joystick moved left); v0.6.47 Miku dance from the AI sprite sheet (three-level alpha mask); v0.6.48 clearer 64×64 Miku sprite · v0.6.49 sound: WURLI/PIANO 2-op FM presets + hybrid sampler layer (Phase 42) · v0.6.51 sound: live LPF cutoff — LPF on + idle knob drag sweeps the filter while you play (Phase 44; replaces the reverted Phase 43 pad-hold FX)

## 1. What we're building

A faithful **software HiChord** for Android: press a button, hear a perfect chord — no theory required. Modeled on the physical [HiChord](https://hichord.shop/) (Nashville-number chord buttons + quality joystick), not a full DAW.

**v1 = the instrument core.** Everything else arrived as later phases; the looper landed as Phase 34 (34a core + 34b mixer/metronome, shipped).

## 2. Product model (from the hardware)

| Control | Behavior |
|--------|----------|
| **7 chord buttons (1–7)** | Diatonic chords of the current key: I, ii, iii, IV, V, vi, vii° |
| **Quality (9 positions)** | Maj · Min · Dom7 · Maj7 · 9th · sus4 · dim · aug · Diatonic (default) |
| **Key** | Cycle 12 keys (default C) |
| **Sound** | 6 factory presets (wave + ADSR) |
| **Play mode** | v1: **Play** only; Strum/Arp/Lead etc. → backlog |

Chord math: button degree → root offset in key → quality → voicing (close, mid register) → note-on while held.

## 3. Technical approach

- **Stack:** Kotlin + Android (min SDK 26), single-activity, Compose UI.
- **Build (zero local SDK):** all Gradle builds on **GitHub Actions**; local machine needs only `git` + `gh`.
- **Audio:** `AudioTrack` on a dedicated thread; pure-Kotlin `SynthCore` (osc/ADSR/poly) — unit-tested.
- **Music theory:** `theory/` — key, degrees, qualities, voicing (table-tested every degree × quality × key).
- **State:** SharedPreferences (key, quality, preset, volume); landscape locked; no network.

```
audio/    Oscillator, AdsrEnvelope, SynthCore, Preset, AudioEngine
theory/   ChordTheory, PitchClass, Degree
MainActivity.kt  HiChord face UI
```

## 4. Phases → work breakdown

### Phase 0 — Foundation
- [x] Scaffold Gradle project (Kotlin, Compose), README
- [x] CI: `build.yml` — `./gradlew check` + `assembleDebug` on push
- [x] Build via cloud only (`gh workflow run` / `watch` / `download`)
- [x] `theory/` + `audio/` smoke tests in CI
- [x] APK fetched and installed on device
- **Exit:** CI green ✓ · APK on phone ✓ · plan linked ✓

### Phase 1 — Sound core
- [x] `AudioEngine` + sine tone on touch
- [x] Oscillator + ADSR; note on/off
- [x] Unit tests: phase, envelope, voice alloc
- **Exit:** manual 1–3 ✓ (user report 2026-12-17)

### Phase 2 — Playable hichord
- [x] `theory/`: 12 keys, degrees 1–7, 9 qualities, voicing
- [x] UI: 7 pads (HiChord 3+4 face) + quality + key labels
- [x] Polyphony (6), retrigger, visual feedback
- [x] Table-driven theory tests (degree × quality × key)
- [x] Manual plan run — **I–V–vi–IV check ✓**
- **Exit:** complete ✓

### Phase 3 — Polish & presets
- [x] 6 presets; **Sound** key cycles; display shows name
- [x] Volume slider, haptics, **Quality** key
- [x] Persist key/quality/preset/volume
- [x] Portrait locked (rotation N/A) · `allNotesOff()` on pause
- **Exit:** complete ✓ · manual 4–7 ✓ (user report 2026-12-17)

### Phase 4 — Ship
- [x] Version `0.1.0` (versionCode 3)
- [x] README usage + install instructions
- [x] Tag `v0.1.0` pushed
- [x] **manual: 1✓ 2✓ 3✓ 4✓ 5–(locked) 6✓ 7✓**
- **Exit:** shipped ✓

## 5. Manual test plan (v1 mapping)

| # | Check | Phase gate | Status |
|---|--------|------------|--------|
| 1 | Cold start < 3 s | 0+ | ✓ |
| 2 | Tap → correct chord sound | 1–2 | ✓ |
| 3 | 2 min continuous play, no dropout | 1+ | ✓ |
| 4 | Background/return, clean audio stop | 2+ | ✓ |
| 5 | Rotation (landscape locked) | 3 | N/A — locked |
| 6 | Audio focus loss → pause | 3+ | ✓ |
| 7 | Upgrade install keeps presets | 3+ | ✓ |

**Manual: 1✓ 2✓ 3✓ 4✓ 5– 6✓ 7✓** (2026-12-17)

Reference: [`docs/hichord_software_blueprint.md`](docs/hichord_software_blueprint.md) — full hardware feature map; gaps → `docs/backlog.md`.

## 6. Explicit non-goals (v1)

28 instruments · all 14 play modes · store release · iOS/desktop

→ one-liners go to `docs/backlog.md` when requested.

## 7. Risks & open questions

| Risk | Mitigation |
|------|------------|
| Android audio latency | AudioTrack stream; revisit Oboe if >20 ms reported |
| Chord voicing feel | Table tests + user listen vs HiChord demo |
| Scope creep | Non-goals + backlog only |
| CI-only builds | Gradle cache in Actions; `gh run download` for APKs |

## 8. Immediate next steps

1. ~~Ship v0.1.0~~ done (2026-12-17)
2. ~~Harmony cluster~~ done (Phase 5: 6th, slash, inversions)
3. ~~Scales + strum~~ done (Phase 6)
4. ~~Hardware-faithful UI~~ done (Phase 7: joystick, menus, pad 2·4·6/1·3·5·7, modes Play/Strum/Lead/Drone)
5. ~~Effects + voice leading~~ done (Phase 8: Delay/Chorus via Sound ↑, V.LEAD chip)
6. ~~Arp mode~~ done (Phase 9: Mode menu, rate ↑/↓)
7. ~~Reverb/LPF + audio focus~~ done (Phase 10)
8. ~~Tap tempo + delay sync~~ done (Phase 11)
9. ~~Chord Lock~~ removed (user request; no Sound-button lock) · ~~signed release~~ done (Phase 13)
10. ~~2-osc + pitch LFO~~ done (Phase 14)
11. ~~Sub-bass~~ removed (user request; Phase 15 rolled back)
12. ~~Full scales + ADSR presets + glide + voicing banks + Flang/Trem/Drive~~ done (Phase 16)
13. ~~Repeat mode~~ done (Phase 17: clock-synced chord chop)
14. ~~Sequencer~~ done (Phase 18: 8-step degree pattern)
15. ~~Drums~~ done (Phase 19: Kick/Snare/CH/OH/Clap/Tom/Perc, kits Classic/Electro/Room)
16. ~~Drum Loops~~ done (Phase 20: Rock/Funk/HipHop/Techno/Jazz/Latin, 16th grid @ TAP BPM)
17. ~~Auto-Drum~~ removed (Phase 21; user: unstable, redundant with Loops)
18. ~~Randomizers~~ done (Phase 24: hold menu + stick click → sound/all/pattern, dice splash; arp order UP/DOWN/UPDN/RAND + knob hold)
19. ~~Preset slots P1–P4~~ done (Phase 25: Sound+Mode pressed together, save/load with confirm, `*` = saved, 5s auto-close, full snapshots in prefs)
20. ~~Ear Trainer~~ removed (user: not needed)
21. ~~Vocoder~~ done (Phase 26: VOC chip, 12-band analysis + voice gate, mic permission, chorus/flanger/delay/LPF bypass)
22. ~~Mic Sample~~ done (Phase 27: MIC mode, hold pad 1 ≤3 s, trim + pitch→C, auto-Lead, sample playback, survives restart)
23. ~~Chord Hiro~~ removed (user: not needed)
24. ~~MIDI out~~ done (Phase 29: MIDI chip, first input-port device, note mirror incl. panic on pause/focus loss, NO MIDI / MIDI LOST status)
25. ~~Looper~~ done (Phase 34: 34a = LOOP chip, bar-quantized transport, snapshot grid freeze, min(8 bars, 32 s) cap, post-FX-only recording, persistence + factory-reset wipe; 34b = 7-cell mixer overlay T1–T6+MET — mute/clear/gain with stick picker, chord keys never gated (D4) — plus metronome click on the shared bar clock, never recorded into takes)
26. ~~Settings + accuracy pass~~ done (Phase 31: corner gear → settings screen (voice 8/4/2/1, glide levels, bass OFF/ROOT/SLASH, strum speed, envelope fine-tune, vocoder formant/Q/gate/attack/release, output level); manual ADSR table incl. KEYS; pentatonic/blues scales; MainActivity split into Components/Settings; bass under chords)
27. ~~OSC View~~ done (Phase 32: OSC chip → live output oscilloscope on the OLED — post-FX ring buffer, ~30 fps trace, chord/mode overlay)
28. ~~Vocoder noise + factory reset + ADSR wheels~~ done (Phase 33: NOISE slider → band-filtered consonant hiss (0–100 %, calibrated ~−17 dB under the carrier); gate learns the room via an adaptive noise floor on top of the GATE setting; rotary attack/release wheels 0.1–5000 ms (manual +wheel gesture, shape AUTO/CLR); two-tap FACTORY RESET clears prefs + mic sample; OSC scope skips MIC mode)
29. ~~MIDI In~~ done (Phase 33: settings gate default OFF → first MIDI-sending device, any channel (hot-plug connects on arrival); notes play the current sound with velocity, Drums mode maps 36/38/42/46/56; CC64 sustain with re-strike safety, CC120/123 panic, other CCs ignored; `MIDI IN ON` / `NO MIDI IN` / `MIDI IN LOST` status)
30. ~~Stereo spread~~ done (Phase 33: Settings STEREO ON/OFF, default OFF; always-stereo AudioTrack with interleaved output, right oscillators +0.3 % detune (left/mono untouched), twin FX for the right channel, mono sources centered, vocoder stays mono; tap tempo drives both delay channels)
31. ~~Portrait-only layout~~ done (Phase 35: locked landscape; 35b refined to hardware-mirroring per user photo — top bar = logo/speaker · OLED · Key/Sound/Mode · gear, main = controls left (Vol+TAP, knob) + big pads right, bottom = status/mixer line above the scrolling chips strip; one manifest line + main-column restructure, audio untouched)
32. ~~Looper global transport stop~~ done (Phase 36: STOP chip next to LOOP — stop all playing tracks = silence + rewind to start, takes kept, RECORDING untouched; start all = together from 0; `LoopState.STOPPED`, LOOP tap restarts a stopped track; plus Settings STATUS BAR HIDDEN/VISIBLE row, persisted `set_hidesb`)
33. ~~Looper position display~~ done (Phase 36b: status line shows take position `▶ 2.4/8.0s` for PLAYING/OVERDUB/STOPPED, driven by the existing 10 Hz loop tick, 44.1 kHz sample math)
34. ~~Looper undo~~ done (Phase 37: one-level restore — snapshot the take when OVERDUB starts, hold **STOP** chip = undo the selected track, in-place copy so the audio thread never sees torn refs, snapshot dropped on clear/wipe/import; blueprint §6A "Undo / Clear")
35. ~~MIDI clock out~~ done (Phase 38: Start/Stop + `0xF8` at 24/ppq from a dedicated nanoTime-paced thread while MIDI is on, tempo follows TAP BPM, pause/resume send Stop/Start — §1C "clock sync")
35b. ~~MIDI send ANR~~ done (Phase 38b hotfix: user hit "app not responding" on chord press with MIDI on — `MidiInputPort.send` can block forever on a stalled sink and ran on the UI thread; all output now goes through a bounded queue drained by one sender thread, UI producers never block; plus mic-take restore moved off the main thread)
35c. **MIDI (chip out + clock + MIDI In gate)** — parked (2026-12-24, user decision): whole feature removed from the build after a turn-off crash with nothing plugged and repeated complexity; resume only when the user says so
36. ~~Filter LFO~~ done (Phase 39: while the LPF effect runs, the preset's existing LFO rate/depth sweep the cutoff open↔shut — depth 0 keeps the static cutoff, Pad breathes gently, Vibra wide; blueprint §3B pitch/filter modulation)
37. ~~Sample as browsable sound~~ done (Phase 40: mic take is a **Sample** Sound-menu entry once recorded; sampler is now polyphonic (8 voices, oldest stolen) so chords play the take in every mode; recording auto-selects it and still jumps to Lead; synth mutes while Sample is selected)
38. ~~Arp step grids~~ done (Phase 41: 16-step rest/gate/accent mask over arp output — default all-gate, rolled by the Mode-menu random pattern, persisted in prefs + P1–P4 snapshots with legacy17-field slots still loading; manual/companion editing stays with the companion-app phase)
39. ~~FM sounds + hybrid engine~~ done (Phase 42: WURLI/PIANO 2-op FM appended to the factory list so indices stay stable, FM via wavetable phase modulation; hybrid = sampler layered under synth voices in `renderCore` at 0.5 gain — sample trigger policy parked in backlog; P1–P4 slots gained a rev field, pre-FM slots remap the old Sample index)
40. ~~Effects on the yellow keys~~ → reworked: Phase 43's pad-hold momentary FX reverted (coupled chord/FX release, unpredictable one-shot sweep — not how the hardware works); Phase 44 delivers the hardware-faithful version instead: with the LPF effect on, dragging the idle joystick knob sweeps cutoff live (`SetLpfCutoff` command, knob gesture consumes events only while sweeping, `LPF n%` status flash); hold-Sound + pad 1–7 sound quick-select parked in backlog
