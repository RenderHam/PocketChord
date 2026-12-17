# PLAN.md — PocketChord (Android HiChord)

Status: **Phase 4 — Ship (v0.1.0)** · Companion to `AGENTS.md`

## 1. What we're building

A faithful **software HiChord** for Android: press a button, hear a perfect chord — no theory required. Modeled on the physical [HiChord](https://hichord.shop/) (Nashville-number chord buttons + quality joystick), not a full DAW.

**v1 = the instrument core.** Everything else (looper, drums, sampler, vocoder, MIDI out) is backlog.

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
- **State:** SharedPreferences (key, quality, preset, volume); portrait locked; no network.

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
- **Exit:** manual 1–3 — **device listen pending user report**

### Phase 2 — Playable hichord
- [x] `theory/`: 12 keys, degrees 1–7, 9 qualities, voicing
- [x] UI: 7 pads (HiChord 3+4 face) + quality + key labels
- [x] Polyphony (6), retrigger, visual feedback
- [x] Table-driven theory tests (degree × quality × key)
- [x] Manual plan run — **I–V–vi–IV device check pending user report**
- **Exit:** code complete ✓

### Phase 3 — Polish & presets
- [x] 6 presets; **Sound** key cycles; display shows name
- [x] Volume slider, haptics, **Quality** key
- [x] Persist key/quality/preset/volume
- [x] Portrait locked (rotation N/A) · `allNotesOff()` on pause
- **Exit:** code complete ✓ · manual 4–7 pending user report

### Phase 4 — Ship
- [x] Version `0.1.0` (versionCode 3)
- [x] README usage + install instructions
- [ ] Tag `v0.1.0` after CI green
- [ ] Optional: signed release keystore path (secrets already set if we re-enable)
- **Exit:** tagged, installable build on a real phone

## 5. Manual test plan (v1 mapping)

| # | Check | Phase gate | Status |
|---|--------|------------|--------|
| 1 | Cold start < 3 s | 0+ | done earlier |
| 2 | Tap → correct chord sound | 1–2 | user report pending |
| 3 | 2 min continuous play, no dropout | 1+ | pending |
| 4 | Background/return, clean audio stop | 2+ | `allNotesOff` on pause added |
| 5 | Rotation (portrait locked) | 3 | N/A — locked |
| 6 | Audio focus loss → pause | 3+ | notes released on `onPause` |
| 7 | Upgrade install keeps presets | 3+ | SharedPreferences; test on upgrade |

Commit trailer: `manual: 1✓ 2✓ …` (per `AGENTS.md`).

## 6. Explicit non-goals (v1)

Looper · drum machine · sampler/vocoder · MIDI/USB · 28 instruments · all 14 play modes · ear trainer · store release · iOS/desktop

→ one-liners go to `docs/backlog.md` when requested.

## 7. Risks & open questions

| Risk | Mitigation |
|------|------------|
| Android audio latency | AudioTrack stream; revisit Oboe if >20 ms reported |
| Chord voicing feel | Table tests + user listen vs HiChord demo |
| Scope creep | Non-goals + backlog only |
| CI-only builds | Gradle cache in Actions; `gh run download` for APKs |

## 8. Immediate next steps

1. CI green → tag `v0.1.0` → push tags
2. User: manual 1–7 report (especially I–V–vi–IV in C and F♯)
3. Backlog candidates: strum stagger, audio-focus API, more presets, landscape
