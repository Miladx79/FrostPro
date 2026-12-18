# Progress 2.0.2 (resume file — keep updated)
Branch fix-2.0.2. WIP commit e224a66 = crashed worker's work (SheetSession state machine, CacheScreens.dialogs, isQuestion, overlay changes, onboarding, fixtures, Fixes202Test) — reviewed, kept.
## Done (worker 2, 2026-12-19)
- Unit tests fixed (129/129 local). Research: research/cache-research-2.0.2.md.
- Overlay: hold-to-cancel timed by Handler (animator-scale 0 safe), hint mentions notification Cancel. E2E t11_coverCancelNeedsAHold.
- sheetFlow: 20 s session cap; no retry of an app once its row was pressed (rowPressedFor).
- Signing: debug buildType uses release key when present (CI). versionCode 10 / 2.0.2. README en+fa notes (signing, hold-to-cancel, ⋮ menu, stuck service).
- a11y stuck: systemBound() in log, Cache tab banner, Recents-lock tip.
## Next
- local compile check → push → dispatch Build/Screenshots/E2E on fix-2.0.2 → review screenshots (ob_rs_*) → merge main → tag v2.0.2 → verify apksigner both APKs → release notes fa+en → fix-report-2.0.2.md, build-report.md.
- 90b698f on fix-2.0.2: Build 50401507548 ✅ (both APKs ee812bcf verified), Screenshots 50401510089 ✅ (ob_rs reviewed), E2E 50401512654 running.
- DONE: main 98a52d2 CI green (E2E 25/25 ×3), tag v2.0.2 released (latest), both APKs ee812bcf, reports written.
