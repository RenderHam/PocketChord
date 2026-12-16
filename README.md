# PocketChord

Android software version of the [HiChord](https://hichord.shop/) chord synthesizer: press a button, hear a perfect chord.

**Status: Phase 0 (Foundation)** — CI green, APK via `gh run download`; device install pending. See [`PLAN.md`](PLAN.md) for the full plan and [`AGENTS.md`](AGENTS.md) for working rules.

## Build (cloud only — no local Android SDK)

All builds run on GitHub Actions. From any machine with `git` + `gh`:

```bash
# push triggers CI automatically; or force a run:
gh workflow run build.yml

# watch it
gh run watch

# grab the signed release APK
gh run download --name app-release
```

## Local checks

Unit tests and lint run in CI on every push. There is intentionally **no local Gradle/SDK setup**.

## Layout

```
app/src/main/java/com/renderham/pocketchord/
  theory/   pure chord math (tested)
  audio/    synth engine (Phase 1+)
  ui/       Compose screens (Phase 2+)
```
