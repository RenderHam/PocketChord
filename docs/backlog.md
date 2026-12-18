# Backlog — parked ideas (one line each)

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
- Key menu: real octave shift done; effects-on-yellow still open

## Modes (hardware Mode menu — Play · Strum · Lead · Arp · Drone · Repeat · Seq · Drums · Loops done)
- ~~Strum~~ done (Phase 7: mode, 45ms ascending)
- ~~Lead~~ done (monophonic root)
- ~~Arp~~ done (Phase 9: rate via Mode ↑/↓)
- ~~Drone~~ done (latched chord)
- ~~Repeat~~ done (Phase 17: BPM-synced chop, div via Mode ↑/↓)
- ~~Sequencer~~ done (Phase 18: 8-step chord pattern, Mode ↑ play / ↓ clear)
- ~~Drums~~ done (Phase 19: 7 procedural hits, kit via Mode ↑/↓)
- ~~Drum Loops~~ done (Phase 20: 6 genres, 16th grid @ TAP BPM, Mode ↑/↓ genre)
- ~~Auto-Drum~~ removed (Phase 21; user: unstable / redundant with Loops)
- Vocoder · Sampler · Ear trainer

## Synth
- 2 oscillators per voice (Phase 14 done); sub-bass removed by user request
- ~~ADSR presets: TOUCH, PLUCK, SWELL, LONG, SHORT, SUSTAIN~~ done (Phase 16: Sound ↓)
- ~~LFO pitch/filter~~ done (Phase 14: pitch LFO via preset; filter LFO still open)
- ~~glide (portamento)~~ done (Phase 16: Glide chip)
- Voicing spread / stereo unison
- FM (Wurli/Piano), sample playback, hybrid engine

## Effects
- ~~Delay, chorus (Sound menu ↑)~~ done (Phase 8)
- ~~Reverb, LPF~~ done (Phase 10)
- ~~flanger, tremolo, drive~~ done (Phase 16)

## Looper / mixer
- ~~Global recorder/looper: 6 layers + metronome, transport state machine~~ done (Phase 22: whole-mix capture, runs across modes)
- ~~Mute matrix~~ done (Phase 22: pad hold = T1–6/MET mute)
- ~~Recording-progress screen + dedicated Loop button~~ done (Phase 22: green Loop key, position bar, track chips)
- Per-track gain via volume + track key (LoopTrack reserved, UI open)

## Utilities
- ~~Chromatic tuner (mic)~~ done (Phase 23: blue Tune button, note/Hz/cents needle)
- Metronome toggle (MET + knob / pad 7 hold, persisted) — done with Phase 23
- ~~BPM + tap tempo~~ done (Phase 11: TAP button, quarter-note delay sync)
- Random sound / pattern / all
- Preset slots P1–P4 (full snapshots)
- Companion app (WAV import, arpeggio grids, text-to-patch)

## Build / ship
- ~~Re-enable signed release APK~~ done (Phase 13)
- ~~Audio focus via `AudioFocusRequest`~~ done (Phase 10)
