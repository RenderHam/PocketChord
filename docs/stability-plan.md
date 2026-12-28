# Stability & Performance Plan

**Status: PLANNED — audit only, no code changes yet.** · 2026-12-24
**Trigger:** field test of v0.6.12 — touch→sound lag on pads is very noticeable, chip-row scrolling stutters slightly, and the Oboe risk tripwire (PLAN §7: latency > 20 ms) has fired.
**Focus:** stability, functionality, performance. All feature backlog is deferred and stays documented in [`backlog.md`](backlog.md).

---

## 1. Audit findings

Each finding cites evidence in the current tree (v0.6.12, commit `1549a04`).

### A. Audio path — the pad lag

| # | Finding | Evidence | Impact |
|---|---------|----------|--------|
| F1 | AudioTrack buffer floor is **≥ 200 ms** of stereo float (`sampleRate / 5 * 8` bytes) | `AudioEngine.kt:86` | Largest single latency contributor; track can queue a fifth of a second before starving |
| F2 | No `PERFORMANCE_MODE_LOW_LATENCY`, no `PROPERTY_OUTPUT_FRAMES_PER_BUFFER` sizing | `AudioEngine.kt:80-87` | Stays on the safe/legacy path; never requests the fast path the hardware offers |
| F3 | Render loop feeds **50 ms chunks** | `AudioEngine.kt:94` | A note-on waits up to 50 ms just to reach the callback |
| F4 | Audio thread runs at default priority (plain `thread {}`) | `AudioEngine.kt:93` | Competes with UI/GC → underruns (clicks) and added delay under load |
| F5 | No Oboe/AAudio low-latency layer | whole `audio/` package | Standard AudioTrack stream is the highest-latency supported route |

### B. UI path — the chip-scroll lag and touch delay

| # | Finding | Evidence | Impact |
|---|---------|----------|--------|
| F6 | A **10 Hz ticker runs forever** (`loopTick++` every 100 ms, unconditionally) and is read during composition | `MainActivity.kt:1460`, reads at `2140/2416/2444` | The entire 2 494-line screen **recomposes 10×/s at idle** — UI thread permanently busy → scroll hitches and delayed touch handling |
| F7 | `MainActivity.kt` is a **2 494-line monolith** — UI, state, transport, persistence, recording in one composable | `MainActivity.kt` (whole file) | Giant recomposition scopes; every state change re-evaluates huge subtrees; every edit risks the whole screen |
| F8 | No ViewModel; all state lives in `remember`; factory reset fakes a restart with `activity.recreate()` | `MainActivity.kt` state block; factory-reset handler | State churn on recreation, fragile lifecycle, harder to move work off the UI thread |
| F9 | Status line rebuilds its string with `append` chains on every recomposition | status `buildString` block | Minor, but adds to per-frame cost of F6/F7 |

### C. DSP — CPU load (underruns, heat, battery)

| # | Finding | Evidence | Impact |
|---|---------|----------|--------|
| F10 | Detune `2f.pow(...)` recomputed **per voice per sample** although it is a constant for the preset | `SynthCore.kt:229` (vs the correct hoisted use at `:120`) | Pure waste inside the hottest loop; `pow` is expensive |
| F11 | Sine oscillators call `sin()` **per sample** (up to 4 osc × 8 voices) | `Oscillator.kt:23` | ~1.4 M `sin` calls/s for sine-heavy chords; wavetable lookup is the standard fix |
| F12 | Pitch LFO does `sin` + `2f.pow` per sample; when depth > 0, four frequencies are rewritten per voice per sample | `SynthCore.kt:195-234` | Extra inner-loop work that only needs control-rate updates |
| — | *Good:* linear ADSR (no per-sample `exp`), cheap saw/tri/square, slew-limited master | `AdsrEnvelope.kt`, `Oscillator.kt` | Keep — these are already lean |

### D. Threading & structure — stability

| # | Finding | Evidence | Impact |
|---|---------|----------|--------|
| F13 | The UI thread writes engine state (preset fields, voices, FX params, sampler voices) that the audio thread reads with **no synchronization** | `MainActivity` → `AudioEngine`/`SynthCore` call sites; no locks/atomics in `audio/` | Races → clicks, torn parameter updates, the bug class that produced the MIDI ANR/crash era |
| F14 | **One thread runs everything**: synth + sampler + drums + vocoder (12-band SVF) + FX + looper + metronome + scope | `AudioEngine.kt:93-135` | Any heavy block (vocoder, reverb) risks a buffer underrun = audible crackle |
| F15 | Transport (arp/repeat/seq) is loose `scope.launch` jobs inside the composition | `MainActivity` `startArp`/`startRepeat`/`startSeq` | Lifecycles tied to composition; hard to reason about, easy to leak or double-start |

### E. Build & tooling

| # | Finding | Evidence | Impact |
|---|---------|----------|--------|
| F16 | Release builds have **R8/minify and resource-shrinking OFF** | `app/build.gradle.kts` `isMinifyEnabled = false` | Bigger APK, slower startup, no code shrinking/optimization pass |
| F17 | Dependencies ~1–2 years behind current stable (AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.10.01, lifecycle 2.8.7) | root + app Gradle files | Missed runtime/compiler perf fixes and Compose recomposition optimizations |
| F18 | **No performance measurement anywhere**: no Baseline Profile, no Macrobenchmark, no jank metrics, no latency probe, no underrun logging | repo has no `baselineprofile`/`macrobenchmark` modules | We are performance-blind; every fix would be unverifiable |

---

## 2. Modernization targets — existing, tested resources only

Nothing here is from-scratch. The DSP engine, Compose UI, and single-module layout **stay**.

| Problem | Adopt | Why this resource |
|---------|-------|-------------------|
| Pad latency (quick) | `AudioTrack.PERFORMANCE_MODE_LOW_LATENCY` + `PROPERTY_OUTPUT_FRAMES_PER_BUFFER` + 5–10 ms chunks + `THREAD_PRIORITY_URGENT_AUDIO` | Standard Android APIs (API 26+, our minSdk) — no new dependency, biggest expected win per line of code |
| Pad latency (escalation) | **Oboe** (Google's supported C++ audio I/O) | The industry-standard low-latency layer; only the I/O shim moves to C++/NDK — all DSP, logic and tests stay Kotlin. Decide only if the quick wins miss the target |
| State & lifecycle | **Jetpack ViewModel + StateFlow** | The standard Android architecture component; survives recreation (kills the `recreate()` hack), scopes background work correctly |
| UI↔audio races | **Engine command queue** — generalize the pattern already proven in `MidiEventQueue` (Phase 38b) | Existing, tested-in-this-codebase pattern: UI posts commands, audio thread drains them at buffer start; no locks on the hot path |
| Scroll jank measurement | **JankStats** (`androidx.metrics`) | Android's own jank instrumentation; numbers instead of feelings |
| Startup/scroll runtime | **Baseline Profile + Macrobenchmark** | Android's standard; generated once, improves frame times and cold start with zero app-code changes |
| Release perf | **R8** enabled (+ keep rules) | Built into AGP; shrinking + optimization pass for free |
| Toolchain currency | Bump AGP / Kotlin / Compose BOM / lifecycle to current stable | Drop-in upgrades; inherit upstream perf fixes |
| DSP hotspots | Constant hoisting + **wavetable sine** (control-rate parameter updates) | Standard synthesis techniques applied to *our* engine — not a replacement of it |

**Explicitly not adopted:** KMP/multi-module split, third-party synth frameworks (the DSP *is* the product), rewriting DSP in C++, any network stack (app stays offline).

---

## 3. Targets (definition of done)

| Metric | Target | Measured by |
|--------|--------|-------------|
| Touch → first audible sample | ≤ 40 ms (aim ≤ 20 ms) | latency probe (S0) |
| Chip-row scrolling | janky frames < 5 %, ~60 fps | JankStats |
| Audio underruns/clicks | zero in a 10-min play stress test | underrun log probe |
| Cold start (mid-range) | baseline first, then improve; no regression allowed | Macrobenchmark |
| Release build | R8-minified, single artifact verified in CI | APK checks |
| UI→audio shared writes | zero unsynchronized (audit) | code audit |
| File size guideline | no file > ~800 lines after decomposition | `wc -l` |

---

## 4. Phased plan (future implementation — plan only for now)

**Wave 0 — Measure (S0, S–M). ✅ shipped in v0.6.13.** Latency probe (`audio/PerfProbe.kt`: pad press → AudioTrack handoff, stamped in `MainActivity.pressDegree` and the render loop), JankStats hookup (`JankStats.createAndTrack` in `onCreate`), underrun + late-block counters, `tools/perf_log.py` reading the `PerfProbe` logcat tag through logdr. *Nothing gets fixed before we can prove it fixed.* See §6.

**Wave 1 — Fix the reported pain.**
- **S1 — Audio latency quick wins (M): ✅ shipped in v0.6.14.** F1–F4 replaced the buffering model: `PERFORMANCE_MODE_LOW_LATENCY`, buffer floor `max(minBuf, 3×10ms blocks)` (was ≥200 ms), 10 ms blocks (was 50 ms), render thread at `THREAD_PRIORITY_URGENT_AUDIO`. Write-pacing is unchanged (`WRITE_BLOCKING` against the small buffer keeps the queue ≈ buffer size). Gate on S0 targets — pending field numbers.
- **S2 — UI jank (M): ✅ shipped v0.6.17 (S2a) + v0.6.18 (S2b).** F6 closed — `loopTick` reads only inside local `LooperStatus()` / `LoopChip()` / `StopChip()` scopes, the ticker now skips idle frames (runs only while playing, mixer open, session loading or cap flash; save-drain untouched), the 12 scrolling scale chips became one fixed 60dp tap-cycles chip, and the pad grid moved into its own `RowScope.Pads()` scope. Left: F9 (`buildString` per recomposition) is minor — folded into S7.

**Wave 2 — Harden.**
- **S3 — Toolchain (M): S3a ✅ v0.6.19 (R8 + resource shrinking, F16); S3b ✅ v0.6.20 — AGP 9.5.3 + Gradle 9.6.0 + built-in Kotlin 2.2.10 (kotlin-android dropped; 9.6.0 stable not yet on Maven), compileSdk 37.2, Compose BOM 2026.12.00, activity-compose 1.13.0, lifecycle 2.11.1 (F17); S3c ✅ v0.6.21 — Baseline Profile via `:baselineprofile` producer module (plugin 1.5.0, benchmark 1.5.0, profileinstaller 1.4.1), GMD Pixel 6 API 34 emulator + KVM in CI, profile generated before every release build (F18).** Note: targetSdk deliberately stays 35 (behavior-change testing is separate from toolchain).
- **S4 — ViewModel migration (M–L): ✅ shipped v0.6.22 (F8 closed).** `AppViewModel` owns the 23 persisted settings (everything `persist()` writes + `AppSettings` + sample flag + preset slots) as Compose state objects — UI write sites unchanged (`var keyIndex by vm.keyIndex`); one `loadFromPrefs()` holds every default; factory reset now clears prefs/sample/vocoder in place and resets transient UI, and `activity.recreate()` is gone. Transient/perf state stays in `remember` (S7 moves the rest with the `ui/` split).
- **S5 — Engine command queue (M): ✅ shipped v0.6.23 (F13 closed).** ring-buffer `EngineCommandQueue` (producers serialized by a short lock, drain lock-free) (512 slots, drop-newest when full, never blocks): every UI→engine write posts an `EngineCommand`, the render thread drains at each buffer start **before** rendering — no added latency (commands land in the same block a direct call would have hit) and no locks on the hot path. 23 commands cover notes/preset/FX/sampler/drums/metro/vocoder-config/stereo/scope. Documented exceptions that stay direct: `setVocoder`/`micCapture`/`micRelease` mic start/stop (needs synchronous results; the reset itself is queued), `looper.*` (its own lock), `clock` reads. Unit-tested in `EngineCommandQueueTest`. **Audit pass v0.6.24:** the sample-restore IO coroutine also posts, so producers are now serialized by a short lock (drain stays lock-free); `vocoder.reset()` queued via `VocoderReset` instead of racing `process()` from the UI thread; concurrent-producer test added.
- **S6 — DSP hotspots (S–M): ✅ shipped v0.6.25 (F10/F11/F12 closed).** Detune `2f.pow` hoisted out of the per-voice loop (preset constant, once per block); pitch LFO now control-rate (one `sin`+`pow` per block, phase advances per block — per-voice freq writes stay per-sample so glide is unchanged); sine oscillators use a shared 1024-point wavetable with linear interpolation (max error ~5e-6, unit-tested vs `sin()` < 1e-4) instead of ~1.4 M `sin()`/s. Savings: F10 ≤352,800 pow/s → ~100/s; F12 44,100 pow/s + 44,100 sin/s → ~100/s each; F11 ~1.4 M sin/s → table lookups.

**Wave 3 — Structure.**
- **S7 — MainActivity decomposition (L, sub-phases):** split into `ui/` screens/components + `TransportController` + `AppViewModel` until no file exceeds ~800 lines (F7, F15). **S7a ✅ v0.6.26:** `TransportController` owns arp/repeat/seq jobs + sequencer (F15); `MainActivity` 2520 → 2407 lines. **S7b ✅ v0.6.27:** `RecordingController` owns the mic-capture state machine (permission flow stays screen-side); MainActivity 2407 → 2360. **S7c ✅ v0.6.28:** `PresetController` owns user-slot snapshots + dice randoms (MainActivity 2360 → 2248). **S7d ✅ v0.6.29:** `ui/PadsRow` extracted (MainActivity 2248 → 2198). **S7e ✅ v0.6.30:** `ui/LooperBar` (LooperStatus + LoopChip + StopChip; 10 Hz tick read via provider lambda so S2b scoping is preserved), MainActivity 2198 → 2007. **S7f ✅ v0.6.31:** `ui/OledDisplay` (scope canvas + menu/status text screens; tick reads via providers so only the display subscribes, MainActivity 2007 → 1727). **S7g ✅ v0.6.32:** `ui/ChipRow` (MainActivity 1727 → 1634). **Vintage-comic UI merged ✅ v0.6.33** (`ui/vintage-comic-migration`, 16 presentation commits, zero engine changes; decomposition continues on the merged tree). **S7h ✅ v0.6.34:** `ChordVoicing` pure helpers extracted (MainActivity 1669 → 1631). **S7i ✅ v0.6.35:** `ui/TopBar` (LogoColumn + FnKeyRow + GearButton; 12 gesture callbacks screen-side), MainActivity 1631 → 1583. **S7j ✅ v0.6.36:** `ui/ControlsColumn` (volume/tap/joystick), MainActivity 1583 → 1519. **S7k ✅ v0.6.37:** `VoicingController` (held-pad state + press/release/build/refresh; MainActivity 1519 → 1358). **S7l ✅ v0.6.38:** effects block extracted to `ui/EngineEffects` (live reads as providers — mixer/drumKit/vocoderOn — so hook/tick semantics preserved; MainActivity 1358 → 1197). **S7m ✅ v0.6.39:** `JoystickController` owns onJoy dispatch + toggleMenu + menu/mixer/hold state (MainActivity 1197 → 969). **S7n ✅ v0.6.42 (final trims):** enums + `chordLabel` to `ChordTerms.kt`, 30 orphaned imports swept; MainActivity 969 → 898. S7 decomposition complete in substance — remaining ~100 lines over the ≲800 guide are the Activity shell + screen glue (no safe further moves; accepted).

**Conditional.**
- **S8 — Oboe (L):** only if S1 misses the latency gate; NDK/CMake added to CI, thin JNI shim around the existing Kotlin engine.
- **S9 — Audio-thread split (L):** only if S0 shows underruns persist after S1/S6 (move vocoder/FX to a second stage) — not planned by default (F14 stays as accepted risk unless proven).

Each future phase follows the standing protocol: plan → implement → CI green → **measure against §3 targets** → field-test APK.

---

## 6. S0 shipped (v0.6.13, 2026-12-24) — how to read the numbers

The app now logs two lines every 5 s under the logcat tag **`PerfProbe`** (low volume, ~24 lines/min):

| Line | Meaning | Target (§3) |
|------|---------|-------------|
| `lat n=.. p50=.. p90=.. max=.. ms underrun=.. late=..` | Finger-down → AudioTrack handoff, percentiles over the window. **What it is not:** excludes the ~20 ms the block then waits in the speaker queue — true onset ≈ measured + ~20 ms. `underrun` = AudioTrack underruns since last line; `late` = blocks with a >1.5× period wall gap (runs hot ~30 % on this device's scheduler — a threshold artifact, not a fault; zero underruns is the real health signal) | p50 ≤ 40 ms (aim ≤ 20); underrun 0 |
| `jank frames=.. janky=.. avg=..ms max=..ms` | JankStats UI frames in the window; `janky` = frames over the 16.7 ms budget | janky / frames < 5 % |

**Pull them from the phone** — PocketChord serves the lines on a **loopback socket** (`127.0.0.1:47821`, backlog ~20 min + live stream). Discovery while building this: Android only lets an app read *its own* logcat entries — the logdr reader (kept as `--logdr`) sees cl0udly's lines but never PocketChord's, and the container has no shared-storage mount, hence the socket. Loopback only; the app stays offline.

```sh
python3 tools/perf_log.py            # backlog + ~8 s live, print PerfProbe lines
python3 tools/perf_log.py --follow   # stream live while playing
python3 tools/perf_log.py --all      # every line, not just PerfProbe
```

Workflow per wave: field-test the APK → read the baseline numbers → apply the wave's fix → compare after.

---

## 5. Non-goals

- No rewrite, no from-scratch rebuild, no KMP, no multi-module split.
- The custom DSP engine stays in-house — it is the instrument, not a solvable-by-library problem.
- Feature backlog (FM/Wurli/Piano + hybrid engine, companion app, MIDI re-add, effects-on-yellow) stays **deferred** in [`backlog.md`](backlog.md) until this plan's waves land.
- The never-re-add list is unchanged (sub-bass, Chord Lock, voicing banks, Auto-Drum, tuner, Ear Trainer, Chord Hiro, sound-quality lock).
- App remains offline (no network code).
