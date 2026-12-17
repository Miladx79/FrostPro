# FrostPro 1.3.1 — fixes from the user's HyperOS log (2026-12-17)

Source: `files/uploads/FrostPro-logs-20261217-1417-9ed689029323.txt` (Xiaomi redwood, HyperOS OS2.0, Android 14, system
locale fa,en-US, app fa, Accessibility only, 1.3.0 debug). Branch `fix-1.3.1` from `main` = v1.3.0 (`860e2a6`).
versionCode 7 / versionName 1.3.1.

## 1. Clear cache test run failed: "com.ludashi.dualspaci … clear-cache option not found"

### What the log proves
- The message is the bare `CacheText.OPTION_NOT_FOUND` (no " · screen …" suffix). In 1.3.0 that exact string is returned
  only by the HyperOS **sheet flow** (`sheetFlow`, or `confirmCache` when the sheet stayed open after the row tap). So on
  both attempts FrostPro **found and pressed** the «پاک کردن داده‌ها» menu of `com.miui.securitycenter`; the failure is
  after that press. (Persian labels for the *menu* matched: they are read from SecurityCenter's own fa resources.)
- It is **not** "only data rows" (that ends as "no cache to clear") and not a safety abort.

### Leading causes (not provable from this log; no screen dump existed in 1.3.0)
1. **The tap on the sheet row never reached the sheet** (most likely, moderate confidence). HyperOS 2 draws the sheet
   rows as `RadioButton`s that are *not clickable* (SD Maid SE #1648 crawl), so FrostPro taps them with a **gesture**.
   During a run FrostPro's full-screen cover is shown; `tap()` set the cover "not touchable" and dispatched the gesture
   in the same moment, but the flag only takes effect after the next layout pass, so the gesture can land on the cover.
   The re-tap had the same race → "sheet still open" → OPTION_NOT_FOUND. Every *force stop* uses ACTION_CLICK on a
   clickable button (never a gesture), which fits Boost/Freeze working on the same phone. The emulator E2E never
   exercised gesture taps (AOSP buttons are clickable).
2. **The sheet was not read at all**: drawn into App info's own window inside a container id FrostPro did not know
   (only `parentPanel` / `dialog_root_view` / `action_sheet_root_view` were scanned there), or rows exposing their label
   only as content-description.
3. **Persian wording differences** (half-space ZWNJ vs space, «حافظهٔ» with hamza, Arabic ي/ك, «اطلاعات» for data):
   1.3.0 removed ZWNJ (joining words), so «پاک‌کردن» ≠ «پاک کردن». Would explain a missing cache row only if the row
   label differs from SecurityCenter's own resource string (FrostPro reads `app_manager_clear_cache` in fa).
4. **The test app itself**: `com.ludashi.dualspaci` is a Dual Space plugin, possibly with its own "Manage space"
   screen (android:manageSpaceActivity); HyperOS may open that app or show «مدیریت فضا» instead of a cache row.

### What 1.3.1 changes (the safety rules are unchanged: exact cache labels only, data / storage / "all" never pressed)
- `Labels.norm`: ZWNJ and other Unicode spaces → space, Arabic diacritics / hamza above / tatweel dropped, ۀ → ه, آ/أ/إ
  → ا, Arabic ي ى ك → ی ک. New `Labels.hasLabel` compares exact labels **ignoring where spaces fall** (so «پاک‌کردن» =
  «پاک کردن» = «پاککردن»); used for every label set (cache, data, opener, storage, manage space, confirm, cancel,
  force stop). Data / "all" checks still run on the spaced text (whole-word «همه» etc.). «اطلاعات» added to the data
  words; more exact Persian cache / data / opener spellings and "Manage space" labels (built-in + resource keys).
- Sheet / page readers use `text ?: contentDescription`; more container ids for a sheet drawn into App info's window
  (`design_bottom_sheet`, `bottom_sheet`, `action_sheet`, `select_dialog_listview`, `popup_list`).
- `tap()`: waits 120 ms after making the cover pass-through before the gesture; `press()` also tries ACTION_CLICK on the
  exact row node itself when it offers it (never on a parent).
- **Manage space**: a sheet with «مدیریت فضا» and no cache row → `SheetScan.ManageSpace`; the target app opening after
  the menu press → back out. Either way the app is **skipped with "app manages its own storage (Manage space)"**;
  App info showing only "Manage space" is reported the same way (was "no cache").
- Clear failure text says which step: "no sheet appeared after Clear data" / "the sheet showed no Clear cache row" /
  "the Clear cache row did not respond" (translated in fa).
- **Screen dumps** (`NodeDump` / `A11yDiag`): on every failing clear-cache step (sheet, storage page, confirm, safety
  abort, page not found) and force-stop failure, a compact dump of the Settings-like windows (class, view id, text /
  description cut to 32 chars, clickable / disabled / hidden / scrollable flags, bounds; other windows by package/type
  only; **all digits masked**) is kept in `files/a11y-dumps.txt` (last 4) and added to the log export under
  "Accessibility screen dumps". The next log will show the real HyperOS sheet.
- **Test-run app** (`CacheSelection.trialPick`): an ordinary user app with a launcher entry, not a cloner / dual-space
  app (`com.ludashi.*`, parallel / multiaccount / clone hosts), no manageSpaceActivity, largest cache ≥ 5 MB (falls back
  step by step).
- Tests: `Fixes131Test` (Persian normalisation and spellings, data wording never a target, Persian dialogs, five new
  Persian HyperOS fixtures `hyperos2_fa_*.xml` — ZWNJ + Arabic kaf menu, description-only menu, sheet with hamza cache
  row, manage-space sheet, «اطلاعات» data-only sheet — node dump format and masking, trial pick). Existing safety tests
  untouched; one Cache120 assertion changed from `Wait` to the new `ManageSpace` for a "Manage space" row (nothing is
  pressed either way).

## 2. Boost stopped the connected VPN (v2rayNG)
Cause: since 1.0.2 a VPN app was never "busy" for Boost (by design then). 1.3.1 adds **Settings → Engine → Boost
targets → "Keep my VPN running"** (`keepVpn`, default **on**). Owner detection (`VpnFacts.ownerGuess`, unit-tested):
owner uid Android reports (API 29+, usually hidden) → VPN-capable apps with a running foreground service (+ Always-on
app) → if a VPN is up and nothing matched, every not-stopped VPN-capable app. Works with split tunnelling (rule 2).
Kept apps are never Boost targets (`BoostTargets.Policy.keepVpn` → `Selection.keptVpn`) and get a History row "Kept
running: your connected VPN". Freeze list keeps its behaviour; its screen shows a warning when the connected VPN's app
is on the list. E2E `EngineE2ETest.t07_boostKeepsTheConnectedVpn` (dummy VPN up → not a target, still up after Boost).

## 3. Repeated "needs Shizuku or root for suspend — force-stopped instead" on every row
Per-row note removed; one History row per run ("This level needs Shizuku or root, so the apps were force-stopped
instead"). `FreezeEngine.effectiveLevel(level)` tells what a level becomes with the ready backends; a single amber notice
with "Set up Shizuku" appears on the Freeze list screen and in Settings → Engine → Levels when the default level falls
back (replaces the older generic note there).

## 4. Boost skip list
Boost never targets Play Store, Play services, GSF, Xiaomi push (`com.xiaomi.xmsf`), SecurityCenter, WebView (added
to `BoostTargets.NEVER`; the Freeze list can still hold them). Default protection otherwise unchanged (keyboard,
launcher, dialer, SMS, accessibility services, admins, FrostPro, busy foreground-service apps, now the connected VPN).
Exceptions screen: **"Never touch your messengers?"** card listing installed messengers (Telegram + forks, WhatsApp,
Signal, Eitaa, Bale, Soroush, Rubika, Nagram, …) not yet in Exceptions, tap one or "Add all". The other rows in the user's
log (Hark, messengers) were mostly "was not running — nothing to stop" (Usage access thought they were used recently).
Log export now also prints boost-system, recent-hours, exceptions count, overlay, effective level, kept VPN apps.

## 5. "other … SwipeUpClean"
Diagnostics: new card "HyperOS closed FrostPro from Recents" (shown when the newest exit reason's description is
SwipeUpClean / OneKeyClean / clean-all) with plain Persian/English text, 3 steps (open Recents, long-press FrostPro →
lock, allow Autostart), buttons **Open Recents** (accessibility global action) and **Autostart**. Runs: a marker is
written when a run starts (`RunMarker`) and removed when it ends; after a kill the next start adds a History error row
"The run was interrupted: Android closed FrostPro before it finished" (+ "SwipeUpClean" when that was the reason).
Runs are not resumed automatically (deliberate: a half-done Boost should not restart by itself).

## Tests / CI
- `:engine:testDebugUnitTest` **108 tests, 0 failures** (92 in 1.3.0; new `Fixes131Test` 16).
- Branch `fix-1.3.1`: Build 50045326197 ✅ (`ab40f0d`), E2E 50045332808 ✅ (`ab40f0d`: **27/27 on API 30, 34, 35**, t07
  meaningful on all three: VPN dummy kept with the switch on, a target with it off), Screenshots 50045329395 ❌ (new
  `level_notice_*` used `LocalUi` inside the bare `content()` harness) → fixed in `fa10409`: Build 50046583346 ✅,
  Screenshots 50046586653 ✅ (106 PNGs; new recents_kill / level_notice / settings_engine shots reviewed fa + en).
- `main` merge `a082b96`: **Build 50048891769 ✅, Screenshots 50048891833 ✅, E2E 50048891732 ✅** (API 30 27/27,
  API 35 27/27, API 34 26 pass + t07 skipped by its assumption "the dummy VPN did not come up on this image" — an
  emulator VPN flake; the same test passed on API 34 in 50045332808).
- Not verified on a device: the HyperOS sheet tap (no HyperOS emulator; gesture taps with the cover are not exercised by
  the AOSP E2E), the Manage-space detection, ownerUid on HyperOS, the Recents global action on HyperOS.

## What the user should test (HyperOS, Accessibility only)
1. Clear cache → the test run (should pick a normal app with a big cache, not Dual Space). If it fails again, export the
   log: the new "Accessibility screen dumps" section shows the real sheet.
2. Connect v2rayNG, tap Boost: v2rayNG must stay connected; History shows "Kept running: your connected VPN".
3. Freeze list screen: one amber notice about Suspend → Force stop; History has one run row instead of a note per app.
4. Exceptions: the messengers suggestion card; Settings → Engine → Boost targets: "Keep my VPN running".
5. Lock FrostPro in Recents (Diagnostics card) and check no more "SwipeUpClean" exits.

## Release
- `main` merge `a082b96` tagged **v1.3.1**; tag Build 50052884235 ✅ attached the assets.
- Release (published, latest, not draft): https://github.com/Miladx79/FrostPro/releases/tag/v1.3.1 — Persian + English notes.
- `FrostPro-v1.3.1.apk` 4,372,279 B: apksigner v2 + v3, one signer, cert SHA-256
  `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7` (permanent key); aapt2: com.milad.frostpro 1.3.1
  (code 7). `FrostPro-v1.3.1-debug.apk` 18,836,608 B. `SHA256SUMS.txt` verified. Installs over 1.3.0 in place.
