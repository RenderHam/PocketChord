# AGENTS.md — PocketChord

Android app: a software version of the **hichord** synthesizer instrument.
Human-facing docs live in `docs/`; this file is the working contract for AI and contributors.

## Mission & scope

- **In scope:** playable hichord synth on Android — sound engine, UI for performance, presets/scales relevant to the instrument.
- **Out of scope (for now):** social features, accounts/cloud, store listings, multi-instrument workstations, plugins, desktop/iOS ports.
- **Minimal scope rule:** every feature must answer "does this make the hichord more playable or more correct?" If not, it waits for a later phase or a separate proposal.

## Simplicity policy

- Prefer the smallest change that works. No speculative abstractions, no config for configs.
- One way to do a thing; delete dead code and unused options when you touch them.
- Dependencies: justify in one line before adding. Prefer platform/Android stdlib over libraries.
- UI: few screens, few settings, big touch targets — it's an instrument, not a settings app.
- If a change needs more than ~200 lines of new surface, split it or reconsider the approach.

## Phases

| Phase | Goal | Exit criteria |
|-------|------|---------------|
| **0 — Foundation** | Choose stack (Kotlin + Android recommended), scaffold project, CI, this doc | App installs on emulator; `./gradlew check` green |
| **1 — Sound core** | Minimal synth voice: note on/off, pitch, gain, one oscillator path | Audible tone from UI tap; latency acceptable by ear |
| **2 — Playable hichord** | Instrument layout (chords/strum as per hichord model), scales/voicing | Can play a full chord progression without glitching |
| **3 — Polish & presets** | Preset save/load, basic tone controls, visual feedback | Daily-driver usable; manual test plan passes |
| **4 — Ship** | APK/AAB, README, versioning | Tagged release installable on a real device |

Rules:
- One phase in progress at a time; finish exit criteria before opening the next.
- New ideas go to `docs/backlog.md` (one line each), not into the current phase.
- Phases are reorderable only by explicit decision recorded in this file or a PR note.

## Documentation

- `README.md` — what it is, build/run, current phase status.
- `docs/testing.md` — manual test plan (below, expand as features land).
- `docs/backlog.md` — parked ideas, max one line each.
- Update docs **in the same change** as the behavior they describe. Stale docs count as a bug.
- Keep everything short; no generated walls of text.

## Manual testing plan

Run before calling any phase "done" (emulator or device):

1. **Cold start** — app launches < 3 s, no crash, no blank screen.
2. **Core gesture** — tap/play the primary control; sound matches expectation (pitch/timbre).
3. **Sustained use** — play continuously for 2 minutes: no audio dropouts, no runaway CPU/battery heat.
4. **Backgrounding** — home button then return: audio stops cleanly, UI state preserved, no crash.
5. **Rotation/recreate** (if supported) — no crash, no lost preset state.
6. **Error path** — deny/revoke any permission; app explains and stays usable (or fails fast with a clear message).
7. **Install path** — fresh install over previous version keeps user presets.

Record results as a short checklist in the PR/commit message: `manual: 1✓ 2✓ 3✓ 4✓ 5✓ 6✓ 7✓` (or list failures).

## Skills / conventions for this repo

- **Language & style:** Kotlin + Android (min SDK 26), Compose UI. Follow official Kotlin style; CI (`./gradlew check`) is the gate — no local SDK on this machine.
- **Build & CI:** zero local Android SDK. Builds/tests run on GitHub Actions only; use `gh workflow run`, `gh run watch`, `gh run download` for APKs.
- **Architecture:** unidirectional data flow for UI; audio on a dedicated thread/worker — never on the main thread.
- **State:** instruments/presets persist locally (app storage only); no network in Phases 0–3.
- **Testing:** unit tests for sound-engine math (frequency, envelope, chord mapping); everything else by the manual plan above. Don't chase coverage numbers.
- **Git:** small commits, imperative subject, no WIP on `main`; PRs reference the phase they advance.
- **Secrets:** none expected; never commit keystores or tokens.

## Definition of done (any change)

- [ ] Builds and lints clean with the documented command
- [ ] Relevant unit tests pass
- [ ] Manual plan items affected by the change pass
- [ ] Docs updated if behavior changed
- [ ] Still within phase scope — or backlog/phase table updated deliberately
