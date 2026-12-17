# Backlog — parked ideas (one line each)

Source: [`hichord_software_blueprint.md`](hichord_software_blueprint.md) + field notes. Nothing here is committed scope until a phase says so.

## Harmony (closest to instrument feel)
- ~~Sixth quality~~ done (Phase 5)
- ~~Slash chords: hold 1 then 3 → Em/C~~ done (Phase 5)
- ~~Manual invisions (Inv key cycles R/1st/2nd/3rd)~~ done (Phase 5)
- Joystick-style direction mapping (N=maj/min flip, NE=7, E=maj7, SE=9, S=sus4, SW=6, W=dim, NW=aug)
- Smart voice leading (`V. LEAD`)
- Scale selection: minor, modes (Dorian…Locrian) — we only major
- Chord Lock (pin voicing per key)
- Voicing banks: Extended / Chromatic / Borrow / OG

## Synth
- 2 oscillators per voice + sub-bass root follower
- ADSR presets: TOUCH, PLUCK, SWELL, LONG, SHORT, SUSTAIN
- LFO pitch/filter; glide (portamento)
- Voicing spread / stereo unison
- FM (Wurli/Piano), sample playback, hybrid engine

## Effects
- LPF, reverb, delay (BPM), chorus, flanger, tremolo, drive

## Modes (14 — v1 has Play only)
- Strum · Lead · Drone · Arp · Repeat · Sequencer
- Drums · Drum loops · Auto-drum
- Vocoder · Sampler · Chord Hiro · Ear trainer

## Looper / mixer
- 6 loop tracks + metronome; transport state machine
- Mute matrix; per-track gain via volume + track key

## Utilities
- Chromatic tuner (mic)
- BPM + tap tempo
- Random sound / pattern / all
- Preset slots P1–P4 (full snapshots)
- Companion app (WAV import, arpeggio grids, text-to-patch)

## Build / ship
- Re-enable signed release APK (keystore secrets already in repo)
- Audio focus via `AudioFocusRequest` (currently notes-off on pause)
- Strum-lite note stagger (5–15 ms)
