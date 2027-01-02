# Backlog — parked ideas (one line each)

> **DEFERRED (2026-12-24):** feature work waits until the stability/performance plan ([`stability-plan.md`](stability-plan.md)) lands — field test showed noticeable pad latency and chip-scroll lag. Nothing here is committed scope until a phase says so.

Source: [`hichord_software_blueprint.md`](hichord_software_blueprint.md) + field notes. Nothing here is committed scope until a phase says so.

## Harmony (closest to instrument feel)
- ~~Sixth quality~~ done (Phase 5)
- ~~Slash chords: hold 1 then 3 → Em/C~~ done (Phase 5)
- ~~Manual inversions~~ done (tap display cycles)
- ~~Joystick 8-way voicing + center reset~~ done (Phase 7)
- ~~Scale selection~~ done (Maj/Min/Dor/Mix chips)
- ~~Full scales~~ done (Harm/Mel/Phr/Lyd/Loc — Phase 16)
- ~~Smart voice leading (`V.LEAD`)~~ done (Phase 8)
- ~~Chord Lock (inversion pin)~~ removed earlier (user request); joystick quality stays until stick moves again
- ~~Voicing banks~~ removed (real HiChord has no joystick remap)
- Key menu: real octave shift done; ~~effects-on-yellow~~ done differently (Phase 44: with LPF on, dragging the idle joystick knob sweeps cutoff live — the hardware's wheel-cutoff shortcut; hold-Sound+pad quick-select parked below)
- Sound quick-select (hold Sound + pad 1–7 = instant sound, hardware manual §04) — parked

## Modes (hardware Mode menu — Play · Strum · Lead · Arp · Drone · Repeat · Seq · Drums · Loops · MIC done)
- ~~Strum~~ done (Phase 7: mode, 45ms ascending)
- ~~Lead~~ done (monophonic root)
- ~~Arp~~ done (Phase 9: rate via Mode ↑/↓)
- ~~Arp step grids~~ done (Phase 41: 16-step gate/accent mask; random pattern rolls it — manual editing stays with the companion app)
- ~~Drone~~ done (latched chord)
- ~~Repeat~~ done (Phase 17: BPM-synced chop, div via Mode ↑/↓)
- ~~Sequencer~~ done (Phase 18: 8-step chord pattern, Mode ↑ play / ↓ clear)
- ~~Drums~~ done (Phase 19: 7 procedural hits, kit via Mode ↑/↓)
- ~~Drum Loops~~ done (Phase 20: 6 genres, 16th grid @ TAP BPM, Mode ↑/↓ genre)
- ~~Auto-Drum~~ removed (Phase 21; user: unstable / redundant with Loops)
- ~~Mixer overlay + metronome~~ done (Phase 34b: 7-cell overlay, mute/clear/gain, click on the bar clock)
- ~~Vocoder~~ done (Phase 26: VOC chip, 12-band, gate, FX bypass)
- ~~Sampler~~ done (Phase 27: MIC mode, hold pad 1 record ≤3 s, pitch→C → Lead)
- ~~Sample as a browsable sound~~ done (Phase 40: **Sample** Sound-menu entry + polyphonic chords in every mode)
- ~~Ear trainer~~ removed (user: not needed)

## Synth
- 2 oscillators per voice (Phase 14 done); sub-bass removed by user request
- ~~ADSR presets: TOUCH, PLUCK, SWELL, LONG, SHORT, SUSTAIN~~ done (Phase 16: Sound ↓)
- ~~LFO pitch/filter~~ done (Phase 14 pitch LFO; Phase 39 filter LFO: preset LFO sweeps the LPF cutoff)
- ~~glide (portamento)~~ done (Phase 16: Glide chip)
- ~~Voicing spread / stereo unison~~ done (Phase 33: STEREO setting, right-channel detune)
- ~~FM (Wurli/Piano), sample playback, hybrid engine~~ done (Phase 42: WURLI/PIANO 2-op FM appended to the factory list; hybrid = sampler layered under synth in `SynthCore.renderCore`, gain 0.5)
- Hybrid sample+synth trigger policy (when a recorded take layers under chords) — parked

## Effects
- ~~Delay, chorus (Sound menu ↑)~~ done (Phase 8)
- ~~Reverb, LPF~~ done (Phase 10)
- ~~flanger, tremolo, drive~~ done (Phase 16)

## Looper / mixer — done (Phase 34: 34a core, 34b mixer + metronome)
- ~~6 loop tracks + metronome; transport state machine~~ done (34a transport, 34b tracks 2–6 + click)
- ~~Mute matrix; per-track gain via volume + track key~~ done (34b: overlay cells + stick ↑/↓; chord keys never gated, D4)

## Utilities
- ~~Chromatic tuner (mic)~~ removed from plan (user: not needed)
- ~~BPM + tap tempo~~ done (Phase 11: TAP button, quarter-note delay sync)
- ~~Random sound / pattern / all~~ done (Phase 24: menu hold + stick click; arp order added)
- ~~Preset slots P1–P4 (full snapshots)~~ done (Phase 25: Sound+Mode combo, confirm flow, 17-field snapshots)
- Companion app (WAV import, arpeggio grids, text-to-patch)
- ~~OSC View~~ done (Phase 32: OSC chip, live output scope on the OLED)
- ~~Stereo spread / stereo unison~~ done (Phase 33: STEREO setting, detuned right channel)
- ~~MIDI In (controller → chords)~~ done (Phase 33: settings gate, velocity, sustain, drum map)
- **MIDI subsystem (chip out + clock + In gate)** — parked (2026-12-24, user): removed from the build after a turn-off crash with nothing plugged; resume only on user request
- ~~Vocoder noise floor parameter~~ done (Phase 33: NOISE slider + adaptive room gate)
- ~~Factory reset (clear all prefs)~~ done (Phase 33: two-tap erase in Settings)
- ~~Settings: ADSR wheel gesture~~ done (Phase 33: rotary attack/release wheels)

## Build / ship
- ~~Re-enable signed release APK~~ done (Phase 13)
- ~~Audio focus via `AudioFocusRequest`~~ done (Phase 10)
