# Progress 2.0.3 (resume file — keep updated)
Branch fix-2.0.3 from main (v2.0.2 98a52d2/1afb590). Log: files/uploads/FrostPro-logs-20261220-2312-dc4ff3c3d0c6.txt.
## Findings
- Dumps 23:01–23:02 = App info / HyperOS "Storage-<app>" page: FrostPro took App info's Storage row before the bottom
  bar ("Clear data") appeared → HyperOS storage page has no Clear-cache button (only "Clear data") → "option not found".
- "cache size did not change": per-app verify polled StorageStats only 3 s; SD Maid SE #2865 / fb11064: StorageStats lags >10 s.
  Last trace shows press confirmed. DualSpace (1 GB) — inferred: space outside cache dirs or lag; batch re-check decides.
- Speed: trace "settled 743 · click_row refused · settled 1158 · gesture" (double settle) + 3 s verify on non-drops.
## Done
- engine: SheetSession (settle 200, OK 120, after-OK 1 s, no re-settle after refused click, learned method, step ms),
  CacheScreens.acceptable (HyperOS waits for Clear data menu 1.2 s), StorageScan.Opener (HyperOS storage page → sheet),
  service: TINY skip <256 KB, force-stop first (page button enabled only), batch verify 10 s (min of reads), cacheConfirmed,
  NOT_FREED text, CacheMarks per-step timings + run summary, miui App info direct on attempt 0. engine compiles.
## Next (updated)
- CacheCleaner post-run re-query + late re-check (LATE), unfreed tracking/auto-untick setting, UI per-app result + card,
  LogExport timings, strings fa/en, tests (fixtures from 2.0.3 dumps), version 11, CI, release.
- 35407f2 pushed: Build 50689958937 ✅, Screenshots 50689960880 ✅ (cache_results reviewed; card text shortened after), E2E 50689962666 running.
- Then: wait E2E → merge main (no-ff) → main CI → tag v2.0.3 → verify APKs → release notes (research/release-notes-2.0.3.md) → build-report.
- DONE 2026-12-21: main b1fb426 CI green (E2E ×3, API30 u07 flake re-run ✅), tag v2.0.3 released (latest, fa+en notes),
  both APKs ee812bcf / code 11 verified, SHA256SUMS ok, fix-report + build-report updated.
