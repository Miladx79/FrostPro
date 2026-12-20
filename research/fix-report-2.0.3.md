# FrostPro 2.0.3 — clear cache: what really happened, honest results, faster (2026-12-21)

Source: the user's real-device log of 2.0.2 debug — Xiaomi 22101320G (redwood), HyperOS OS2.0, Android 14, en-US:
`files/uploads/FrostPro-logs-20261220-2312-dc4ff3c3d0c6.txt` (3 screen dumps 23:01–23:02, History of the 23:07 run
and the cancelled 23:10 run) and `Screenshot_2026-12-20-23-12-40-526_com.milad.frostpro` (Cache tab still 5.8 GB /
61 apps, top rows DualSpace clones 1 GB / 943 MB / 782 MB / 505 MB, "1 failed · cancelled"). Branch `fix-2.0.3` from
`main` (v2.0.2). versionCode 11 / versionName 2.0.3, same `applicationId` and key (`ee812bcf…`).

## 1. What was really cleared and what was not (23:07 run)
- History: **99 apps "ok"**, 316 MB freed in total; **24 apps FAIL "cache size did not change"** (7 DualSpace apps/clones
  `com.ludashi.dualspac{e,f,g,h,i,j,k}` = the biggest caches, Chrome-Beta clones `betj/betl/betn/betq/betu`, Kiwi,
  Iron (`srwarw`), Ecosia, Helium, Arsnova, Tapnav, InstaPro ×2, ir.nasim, ir.balad, Sibche, ringtone maker).
  6 "ok" rows carry "cleared, but the app rebuilt part of its cache right away" with tiny amounts (Chrome Beta 114 KB,
  betw 74 KB, betm 70 KB, Kiwi `browses` 66 KB, Startpage 4 KB, Google Voice 25 KB) — in 2.0.3 terms these are
  *unverified*, not "rebuilt" (see §2).
- The 23:10 run was cancelled by the user after `dualspaci` (again "did not change"). The log's "last HyperOS sheet"
  trace is that app: `sheet · settled 743 ms · click_row refused · settled 1158 ms · click_ancestor n/a · gesture sent
  → cache dialog · ok sent · confirmed` — **the press and OK were really sent and confirmed**; the failure was in the
  size check, not on screen.
- The Cache tab kept 5.8 GB because 2.0.2 updated the list by *subtracting the freed bytes* — apps whose check failed
  kept their old size and were never re-read.

## 2. Root causes
1. **Browsers: the HyperOS storage page has no Clear-cache button** (verified, dumps). The 23:01:04 dump (`com.chrome.beta`)
   is the Security app's "Storage-Chrome Beta" page: rows *Total / App size / User data / Cache* (sizes only) and one
   bottom item **"Clear data"** — no "Clear cache", no "Manage space". FrostPro got there because App info's list (with
   its "Storage" row) is drawn a moment before the bottom bar with "Clear data"; 2.0.2 accepted the first actionable
   frame and took the Storage row → `storageFlow` looked for an exact "Clear cache" button → *"clear-cache option not
   found (storage page)"*. The 23:01:41 (`betq`) and 23:02:44 (Iron) dumps show App info with the bottom bar
   (Force stop greyed `[cd]`, Uninstall, Clear data) — taken after backing out. The Watchdog retry then went through the
   sheet. (Iron `srware` never shows up in History: its retry ended without a row — inferred "no cache"/skipped.)
2. **"Cache size did not change" was decided too early** (verified mechanism, inferred share). 2.0.2 polled
   StorageStats for **3 s per app** right after OK. SD Maid SE documents that `queryStatsForPackage` can keep the
   pre-clear `cacheBytes` **for more than 10 s** while Settings already shows 0 (PR #2865,
   https://github.com/d4rken-org/sdmaid-se/pull/2865) and now decides "freed nothing" only after a shared observation
   window, keeping the minimum of all reads (commit fb11064,
   https://github.com/d4rken-org/sdmaid-se/commit/fb110648d5fb3eb3d2bef7372fa8b87012562053). Big caches (DualSpace
   ≈1 GB, browsers' many small files) also take installd longer to delete. The confirmed trace + no drop within 3 s fits
   a false negative; the user's Cache tab cannot tell, because it was never re-read.
3. **DualSpace: possibly not clearable by the system at all** (inferred, unverified). On Android 8+ with quota
   support, `cacheBytes` = bytes owned by the app's *cache GID* (+ ext-cache GID) — the GID is inherited by files created
   in `cache/` (setgid dirs) and stays with a file that is later moved out of it
   (https://android.googlesource.com/platform/frameworks/native/+/3dfae0c008576c873c4039bb4c2e54a6adf3720a), while
   "Clear cache" only deletes the contents of `cache/` + `code_cache/` (+ external cache). A virtual-app container like
   DualSpace that keeps cloned apps' files under its own data could therefore report space as "cache" that Clear cache
   never reaches. Whether that is the case on this phone needs one 2.0.3 log (see "What the user should test").
4. **Not a rebuild by running apps** (verified for most): the freeze run right after (23:10–23:12) found the DualSpace
   apps, browsers etc. "was not running — nothing to stop", and the dumps show Force stop greyed.
5. **Speed** (verified from the log): per opened app ≈ **3.5 s** on average (23:01:41 = app #20 → 23:07:47 = app #122:
   366 s / ~103 apps, incl. the 3 s size polls of the ~24 non-dropping apps), ≈ 7.4 s per app for the Chrome clones that
   hit the storage page first (apps #15–#20: 37 s / 5). The trace shows two settle waits on every app (refused
   ACTION_CLICK on the row → re-settle → gesture: 743 + 415 ms), a 3 s per-app size poll whenever the size had not
   dropped, OK settle 200 ms, up to 1.5 s waiting for the dialog after OK. 35 of the 99 "ok" apps freed < 256 KB.
   Force stop (0.85 s/app) is fast because it uses id queries, async verification and no settles.

## 3. Fixes (2.0.3)
**Engine** (`FrostAccessibilityService`, `SheetSession`, `CacheScreens`, `CacheVerify`, `CacheCleaner`)
- **HyperOS page choice** (`CacheScreens.acceptable`): in the Security app the "Clear data" menu is the way in; the
  Storage row is accepted only if no menu appeared for 1.2 s. **HyperOS storage page** (`StorageScan.Opener`): if a
  storage page has no Clear-cache button but the Security app's "Clear data" menu, that menu opens the same sheet →
  only the exact "Clear cache" row → only a cache-titled dialog's OK. AOSP storage pages unchanged (Clear-cache button).
- **Batch size check** (`batchVerify`): one cheap read right after each app; everything not clearly dropped is re-read
  together after the run, every 700 ms for ≤ 10 s, keeping each app's **minimum** (SD Maid SE approach). Result:
  cleaned, or **"Clear cache was confirmed, but Android still reports the same cache size"** (`NOT_FREED`, only for
  presses that were really confirmed on screen) or the old "cache size did not change" (no confirmation seen).
- **Late re-check** (`CacheCleaner.lateCheck`): 20 s and 60 s after the run the open apps are read again; a drop turns
  the result into **"Cleared (Android updated the size later)"** + a History row; the list is refreshed either way.
- **Cache tab refresh**: after every run each worked app's size is re-read from StorageStats (no more stale 5.8 GB);
  each app shows its result under its name (cleared · freed / kept · why / skipped · why); a card explains apps whose
  confirmed clear freed nothing (DualSpace/cloners) with **"Untick them"**; Settings → Clear cache → **"Untick apps
  Android can't clear"** (off by default; unticks after two runs in a row).
- **Force-stop first** (`stopBeforeClear`): on the app's own App-info page, only if Android does not list it as stopped
  **and** the Force-stop button is enabled (id query, no waiting when greyed) → press → confirm only the real
  "Force stop?" dialog (same `findConfirm` as FrostPro's force stop) → re-read the page.
- **Speed**: sheet settle 400 → **200 ms** stable bounds (event-driven scans), no second settle after a refused
  ACTION_CLICK, the press that worked (**gesture** on this phone) is reused for the next apps (`startWith`, trace
  "learned gesture"), OK settle 200 → **120 ms** (still only when visible, enabled, by id/exact word), after OK the next
  app starts as soon as the dialog is gone (cap 1.5 → 1 s), no per-app 3 s size poll, caches **< 256 KB skipped**
  ("cache under 256 KB — skipped to save time"), cover updates posted without waiting, on Xiaomi the first try opens the
  Security app's App info by component when Android reports it exported (no Settings trampoline; retry = documented
  intent). Opening the storage page directly is not used: on HyperOS the "Clear data" menu lives on App info itself, and
  AOSP has no public per-app storage intent.
- **Timings in the log export**: "Clear cache last run" (cleared/failed/skipped + failure reasons), "Clear cache timing"
  (apps, ms, avg per app, batch check, average step marks) and "Clear cache per-app steps" (`app <pkg> open= appeared=
  page= stopped= opener= sheet= settled+ row+ dialog+ ok+ done= total= -> result`, plus `verify <pkg> before= min=
  confirmed= -> …` lines). Also in logcat tag `FrostSpeed`.

**Data safety — unchanged**: only exact clear-cache labels are pressed; "Clear all data" / data / storage / "all"
rows never; a question is never a target; OK only by id / exact word, never by position; any stable data dialog is
cancelled at once; the gesture point must lie outside every data-labelled node; one row press per app. The new paths
add no new press target except the Security app's "Clear data" *menu* on its storage page (the same opener already
used on App info, followed only by the sheet session) and Force stop + its confirmation (FrostPro's existing force-stop
rules).

## 4. Before / after ms per app
| | 2.0.2 (user's log) | 2.0.3 |
|---|---|---|
| average per opened app | ≈ 3.5 s (366 s / ~103 apps, 23:01:41–23:07:47) | **not measured on HyperOS yet**; estimate ≈ 2.0–2.4 s |
| Chrome clones (storage page first) | ≈ 7.4 s (5 apps in 37 s) | sheet at once (≈ same as other apps) |
| sheet settle → press | 743 ms + 415 ms (second settle) | ≈ 400 ms (200 ms stable after the slide-in), no second settle, learned gesture |
| OK settle / after OK | 200 ms / ≤ 1.5 s | 120 ms / ≤ 1 s (usually ≈ 0.3 s) |
| size check per app | ≤ 3 s poll for every non-drop | one read; ≤ 10 s once for the whole batch |
| apps < 256 KB | opened (35 of 99 "ok" apps) | skipped (≈ 0 ms) |
The estimate is arithmetic on the logged trace, not a measurement; the next log's "Clear cache timing" line gives the
real number. Emulator E2E timings (AOSP, different flow) are in the CI logcat, not comparable to HyperOS.

## Tests
- Engine unit tests **142 / 142** locally (`Fixes203Test` 13 new, from the log's dumps converted 1:1 to fixtures
  `hyperos2_v203_storage_page.xml`, `…_app_info_scrolled.xml`, `…_app_info_iron.xml`, and `…_app_info_no_bar.xml`
  derived = bottom bar removed): storage page → only the "Clear data" opener, nothing on it is a clear-cache target;
  AOSP storage page still uses its Clear-cache button; App info with bar → sheet at once; without bar → Storage row
  refused until 1.2 s; Force stop greyed on the log's pages; lagging size decided by the minimum read; confirmed + no
  drop → NOT_FREED, unconfirmed → "did not change", growth → NOT_FREED; settle 200 ms; refused click → gesture without
  a second settle; learned gesture skips refused clicks; OK 120 ms after the dialog settles, exactly once.
- Screenshots: new `cache_results_light` (en + fa) reviewed (summary, "These 2 apps kept their cache" card, Untick).
- CI and release: see below.

## CI and release
- Branch `fix-2.0.3` @ `35407f2`: Build 50689958937 ✅, Screenshots 50689960880 ✅ (`cache_results_light` en + fa
  reviewed; the card text was shortened afterwards in `12dc2be`), **E2E 50689962666 ✅ on API 30, 34 and 35** (all
  classes; data-sentinel `CacheE2ETest` t01–t04 and `UiE2ETest` pass; the emulator log shows force-stop-first working:
  step marks `stopped=…` on the running dummy app, sentinels intact).
- Emulator timings (AOSP, `FrostSpeed` "cache run"): 3.3–4.0 s per app = open ≈ 0.05 s, App info ≈ 0.3–1.0 s, page
  ≈ 0.6–1.1 s, force stop of the running dummy ≈ 0.4–1.0 s, Storage page ≈ 0.3 s, press ≈ 0.5 s, then **≈ 1.2 s waiting
  for an optional confirmation that AOSP never shows** (next speed target for AOSP; not HyperOS-relevant).
- `main` merge `b1fb426` (no-ff): Build 50691671913 ✅, Screenshots 50691671946 ✅, E2E 50691671912 ✅ on API 30, 34, 35
  (API 30 first failed `UiE2ETest.u07_wizardDetectsGrantedPermissions` "onboarding not saved" — onboarding wizard timing,
  untouched by 2.0.3, passed on the branch run; re-run of the failed job ✅).
- Tag `v2.0.3` → `b1fb426`, tag Build 50695035390 ✅ attached the assets. Release (published, latest, fa + en notes from
  `research/release-notes-2.0.3.md`): https://github.com/Miladx79/FrostPro/releases/tag/v2.0.3
- `FrostPro-v2.0.3.apk` 2,474,305 B and `FrostPro-v2.0.3-debug.apk` 14,530,526 B: apksigner v2 + v3, one signer each, cert
  SHA-256 `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7` on **both**; aapt2 `com.milad.frostpro`
  2.0.3 (code 11) on both. `SHA256SUMS.txt` verified (`sha256sum -c`).

## What the user should test (HyperOS)
1. Install either 2.0.3 file over 2.0.2 (same key). Cache tab → Clear cache on the usual selection.
2. After the run: the list shows fresh sizes and a result under each app; DualSpace & co. either show "Cleared (Android
   updated the size later)" within a minute, or the "kept their cache" card.
3. Settings → About → Send log: "Clear cache timing" (ms per app) and the per-app steps + `verify … min=` lines tell
   the real speed and whether DualSpace's size ever dropped.

## Not verified on a real device
- The whole 2.0.3 HyperOS flow and its speed (no HyperOS emulator); whether the Security app's App-info activity is
  exported on this phone (otherwise the documented intent is used, as before).
- Whether DualSpace's ~1 GB is a StorageStats lag or space Clear cache can't reach — the next log's `verify … min=`
  lines and the late re-check answer it.
- Force-stop-first on HyperOS (the log's apps were all stopped; exercised on AOSP by E2E `CacheE2ETest.t04_runningAppKeepsItsDataToo`).
