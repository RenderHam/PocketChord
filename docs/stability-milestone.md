# Stability milestone — S0–S7 shipped (2026-12-28)

PocketChord's stability plan (`docs/stability-plan.md`) is complete:
v0.6.13 → v0.6.43 across fourteen increments, each built in CI, field-tested,
and shipped. This note records what changed, the measured results, and the
lessons worth keeping.

## Measured results (field, 2026-12-24 session)

| Metric | Before | After | Target |
|---|---|---|---|
| Touch → handoff latency (p50) | ~35 ms perceived lag | **≈15 ms** | ≤40 ms (aim ≤20) |
| Janky frames | noticeable chip-scroll lag | **0.7 %** | <5 % |
| Audio underruns | occasional dropouts | **0** | zero |
| `MainActivity.kt` | 2563 lines | **898 lines** | ≲800 |
| Largest other file | — | 546 lines | ≲800 |
| Release APK | ~6.5 MB | **~1.0 MB** (R8) | — |

## Wave by wave

- **S0 Measure (v0.6.13)** — latency probe, JankStats, underrun counters.
  *Nothing gets fixed before we can prove it fixed.*
- **S1 Latency (v0.6.14)** — 10 ms low-latency AudioTrack blocks on an
  URGENT_AUDIO thread. Field-confirmed p50 ≈ 15 ms, 0 underruns.
- **S0b stats channel (v0.6.15–16)** — Android logcat is uid-filtered, so a
  loopback probe server (`127.0.0.1:47821`) replaced it; app stays offline.
- **S2 UI jank (v0.6.17–18)** — scrolling scale-chip row replaced by one
  tap-cycling chip; 10 Hz ticker gated to active frames; recomposition
  scopes isolated (`LooperStatus`, pads).
- **S3 Toolchain (v0.6.19–21)** — R8 minify (6.5 MB → ~1 MB), AGP 9.5.3 /
  Gradle 9.6 / built-in Kotlin 2.2.10 / Compose BOM 2026.12.00 /
  compileSdk 37.2, Baseline Profile generated in CI (GMD emulator) and
  bundled in every release.
- **S4 ViewModel (v0.6.22)** — `AppViewModel` owns the 23 persisted
  settings; factory reset re-loads defaults in place.
  `activity.recreate()` deleted (F8).
- **S5 Engine command queue (v0.6.23–24)** — all UI→engine writes post
  commands; the render thread drains them at each buffer start (F13 race
  class closed, zero added latency). Audit pass fixed a multi-producer
  race and queued the vocoder reset.
- **S6 DSP hotspots (v0.6.25)** — detune `pow` hoisted (≤352,800/s → ~100/s),
  pitch LFO at control rate, 1024-point wavetable sine (~1.4 M `sin()`/s → lookups).
- **S7 Decomposition (v0.6.26–42)** — `TransportController`,
  `RecordingController`, `PresetController`, `VoicingController`,
  `JoystickController`, `ui/EngineEffects`, and the whole UI tree
  (`OledDisplay`, `PadsRow`, `LooperBar`, `ChipRow`, `TopBar`,
  `ControlsColumn`) extracted one field-tested increment at a time.
- **Vintage-comic UI (v0.6.33)** — the `ui/vintage-comic-migration` branch
  (16 presentation commits, zero engine changes) merged fast-forward
  mid-S7, before further divergence could make it conflict; decomposition
  continued on the merged tree.

## Field bugs caught by playing the app (and fixed)

- **Joystick crash (v0.6.40):** a `lateinit` controller wiring was missing
  (my omission) — first stick touch crashed. Lesson: after any wiring
  surgery, grep *every* `lateinit` declaration against its assignments.
- **Inversion sound (v0.6.41):** OLED tap cycled the display R→1st→2nd→3rd→R
  correctly, but voice-leading kept re-inverting the chord toward the
  previous voicing, so "R" still sounded like 3rd. Fix: explicit inversion
  taps clear the voice-leading memory once.

## Process lessons (paid for once, kept)

- One extraction per increment; verbatim moves verified by "sounds identical."
- Brace/syntax check before every push; CI is the compiler (no local JDK).
- Two sessions garbled mid-refactor (S5, first S7b attempt) — recovered by
  discarding uncommitted trash and restarting from the last green tree.
  Never commit what hasn't compiled.

## What remains

Nothing in the stability plan. **S8 (Oboe)** and **S9 (audio-thread split)**
were conditional — their gates (latency, underruns) passed in S1, so they
never triggered. Everything else lives in `docs/backlog.md`, implemented
only on request, each feature still behind CI + field test.
