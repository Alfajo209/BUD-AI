# BUD AI — Project status

_Last updated: 2026-12-13_

| Phase | State |
|---|---|
| 0 Research & audit | ✅ Complete — audit approved; facts recorded in `documentation/` |
| 1 Android foundation | ✅ Acceptance test passed on HONOR X8a |
| 2 Voice | ⏳ Next — awaiting approval to start |
| 3–10 | Not started |

## Phase 1 — result on HONOR X8a (release build)
- Installs and opens. Cold start: **0.64–0.95 s** (debug build: 2.3 s). APK: 1.4 MB.
- Cosmic Blue is the default; the layout fits the 1080×2388 screen at the user's density (408).
- Verified on device: home screen, battery quick action (Processing → Executing ring → Done), status card.

### Rendering performance (home screen, idle)
| | Before | After optimisation |
|---|---|---|
| Frames drawn per second | ~46 at uneven times | steady 30 (aligned clocks) |
| GPU time per frame | 15–16 ms | 12 ms |
| Frame completion (median) | 38 ms (debug), 22–24 ms (release) | 24–27 ms, inside the 33 ms budget |
| BUD CPU (one core = 100%) | 61–89% | ~67% |

Changes: static sky cached in an offscreen layer; stars on their own layer at 15 fps; orb glow
cached and only faded/scaled; orb idles at 30 fps; all animation clocks tick on one shared grid.

⚠️ **Pending:** the latest change (clocks sleep between ticks to cut CPU wake-ups) compiled and passed
unit tests but has **not yet been measured on the phone** — the phone was in use.
Idle CPU should come down further before Phase 7 (the model needs the CPU).

## Repository
- Android project moved to `android/` (history preserved; backup tag `stage1-backup`).
- Spec folder structure, `CLAUDE.md` and `documentation/` added. Model weights are git-ignored.

## Open decisions (owner)
- Server hardware: this laptop (CPU only, ≤ ~3B models) for now; NVIDIA GPU machine later?
- Colab tier (free / Pro / Pro+).
- Old `com.gatcha.os` app on the phone: keep or uninstall; is its source available?
- Free some phone storage (8.2 GB free) before Phase 7.
