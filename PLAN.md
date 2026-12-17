# PLAN.md — PocketChord (Android HiChord)

Status: **planning** · Phase target: **0** · Companion to `AGENTS.md`

## 1. What we're building

A faithful **software HiChord** for Android: press a button, hear a perfect chord — no theory required. Modeled on the physical [HiChord](https://hichord.shop/) (Nashville-number chord buttons + quality joystick), not a full DAW.

**v1 = the instrument core.** Everything else (looper, drums, sampler, vocoder, MIDI out) is backlog.

## 2. Product model (from the hardware)

| Control | Behavior |
|--------|----------|
| **7 chord buttons (1–7)** | Diatonic chords of the current key: I, ii, iii, IV, V, vi, vii° |
| **Joystick / quality pad (9 positions)** | Shift quality: Maj · Min · Dom7 · 7th · 9th · sus4 · 6/sus2 · dim · aug (center = default) |
| **Key** | Cycle 12 keys (default C) |
| **Sound** | Small preset bank (start: 4–6 patches, not 28) |
| **Play mode** | v1: **Play** only; Strum/Arp/Lead etc. → backlog |

Chord math: button degree → root offset in key → quality from joystick → voicing (close, mid register) → note-on for held duration / strum-lite (5–15 ms stagger).

## 3. Technical approach

- **Stack:** Kotlin + Android (min SDK 26), single-activity, Compose UI — confirm in Phase 0.
- **Build (zero local SDK):** no Android SDK on this machine. All Gradle builds run on **GitHub Actions**; we only use **`gh` CLI** to trigger workflows, watch runs, and download APK artifacts. Local machine needs only `git` + `gh`.
- **Audio:** `AudioTrack` (or Oboe/AAudio via thin JNI only if latency demands it) on a dedicated audio thread; render simple DSP ourselves — no heavy engine lib in v1.
- **Synth voice (v1):** 2 oscillators (saw/sine/triangle), mixable; ADSR; 1× lowpass; 6-voice polyphony with simple voice stealing; master gain + soft clip.
- **Music theory:** tiny pure-Kotlin module `theory/` — key, scale degrees, chord qualities, voicing. Unit-test heavy (this is the correctness core).
- **State:** key, quality, sound, volume in `SavedStateHandle` + DataStore for last-used; no network.

```
ui/          Compose screens (play surface, sound/key sheets)
audio/       AudioEngine, VoicePool, envelopes  (never touches UI)
theory/      Key, Degree, Quality, Voicing      (pure, tested)
data/        presets, persistence
```

## 4. Phases → work breakdown

### Phase 0 — Foundation
- [x] Scaffold Gradle project (Kotlin, Compose), `README.md` with build/run
- [x] CI: GitHub Actions workflow (`build.yml`) — `./gradlew check` + `assembleDebug` on push/`workflow_dispatch`
- [x] Build via cloud only: `gh workflow run` / `gh run watch` / `gh run download` — no local SDK
- [x] Empty `theory/` + `audio/` packages with smoke tests (run **in CI**)
- [ ] Download debug APK artifact to phone via `gh`; install (manual plan item 1 on device)
- **Exit:** CI green ✓; APK artifact fetched with `gh` ✓; this plan linked from README ✓ — device install pending

### Phase 1 — Sound core
- [x] `AudioEngine`: pull-render callback, sine tone on touch
- [x] Oscillator + ADSR + gain; note on/off API
- [x] Unit tests: frequency→phase, envelope stages, voice alloc
- **Exit:** manual 1–3 pass (tone, sustain, no dropout) — **awaiting device listen**

### Phase 2 — Playable hichord
- [x] `theory/`: key (12), degrees 1–7, qualities (9 joystick targets), voicing
- [x] UI: 7 big chord buttons + 3×3 quality pad + key/sound labels
- [x] Polyphony (6), retrigger rules, visual press feedback
- [x] Theory unit tests: every degree × quality in every key (table-driven)
- [ ] Manual plan full run
- **Exit:** play a I–V–vi–IV in C and in F# without glitches — **awaiting device**

### Phase 3 — Polish & presets
- [x] 6 presets (wave + ADSR), **Snd** key cycles them; display shows name
- [x] Volume knob, haptics on press; tap display cycles quality
- [x] Persist last key/quality/preset/volume (SharedPreferences)
- [ ] Landscape layout check
- **Exit:** daily-driver usable; manual 4–7 pass — **awaiting device**

### Phase 4 — Ship
- [ ] Versioned signed APK (debug signing ok for friends), README screenshots
- [ ] Tag `v0.1.0`; optional internal Play track (later)
- **Exit:** installable build on a real phone

## 5. Manual test plan (v1 mapping)

| # | Check | Phase gate |
|---|--------|------------|
| 1 | Cold start < 3 s | 0+ |
| 2 | Tap → correct chord sound | 1–2 |
| 3 | 2 min continuous play, no dropout | 1+ |
| 4 | Background/return, clean audio stop | 2+ |
| 5 | Rotation keeps state (or locked portrait) | 3 |
| 6 | Audio focus loss (call/other app) → pauses cleanly | 3 |
| 7 | Upgrade install keeps presets | 3+ |

Commit trailer: `manual: 1✓ 2✓ …` (per `AGENTS.md`).

## 6. Explicit non-goals (v1)

Looper · drum machine · sampler/vocoder · MIDI/USB · 28 instruments · all 14 play modes · ear trainer · store release · iOS/desktop

→ one-liners go to `docs/backlog.md` when requested.

## 7. Risks & open questions

| Risk | Mitigation |
|------|------------|
| Android audio latency | Start AudioTrack; if >20 ms, evaluate Oboe in Phase 1 |
| Chord voicing "sounds right" | Table-driven tests + listen pass; match HiChord browser demo feel |
| Scope creep from full hardware feature list | Non-goals section; backlog only |
| CI-only builds (no local SDK) | Keep workflow fast (cache Gradle); `gh run download` for APKs; local edits still tested by push |

**Open (decide Phase 0):** min SDK, portrait-lock vs rotate, Compose vs Views (recommend Compose).

## 8. Immediate next steps

1. Phase 0 scaffold (Gradle + Actions workflow + README) — push, CI green
2. Confirm stack choices above
3. First `theory/` tests for C-major degree map
