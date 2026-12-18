# FrostPro 2.0.1 — HyperOS clear cache + "Allow restricted settings" step (2026-12-19)

Source: the user's real-device report — Xiaomi 22101320G (redwood), HyperOS OS2.0, Android 14, system locale fa,en-US,
Accessibility only, 2.0.0 debug: `files/uploads/FrostPro-logs-20261219-0012-f734c14ee581.txt` (with accessibility screen
dumps) and three screenshots (HyperOS App info "Advanced settings" card; the "Clear data" sheet; the "Clear cache?"
dialog). Good news in the same log: Stop all closed 178 apps, 0 failed, avg 886 ms per app opened.
Branch `fix-2.0.1` from `main` (v2.0.0). versionCode 9 / versionName 2.0.1, same `applicationId` and key (`ee812bcf…`).

## 1. Clear cache stopped at the HyperOS "Clear data" sheet

### What the log shows
- Both clear-cache runs failed with `clear-cache option not found · the Clear cache row did not respond`
  (Instagram as the one-app test run, then `com.ludashi.dualspaci`).
- Dump 00:11:50 (`confirm step: sheet still open`): the sheet is a MIUIX AlertDialog list in its own SecurityCenter window
  — `dialog_root_view › parentPanel › alertTitle "Clear data"`, `select_dialog_listview` with two **clickable**
  `TextView #text1` rows "Clear all data" (33,1659-1047,1813) and "Clear cache" (33,1813-1047,1967), one `#button3
  "Cancel"`. FrostPro had found the right row and pressed it twice; the sheet stayed.
- Dump 00:11:31 (Instagram): the sheet was gone but no "Clear cache?" dialog came within the wait.
- Dump 00:11:51 (`click refused · app com.ludashi.dualspack`): a **"Delete all data?"** dialog (title + message about
  files, accounts, databases; Cancel = `button2`, OK = `button1`) was on screen. FrostPro did not confirm it — its press of
  the cache row had *failed* ("click refused"), it pressed Cancel (`backOut`) and the run was cancelled one second later
  (History 00:11:52 "cancelled").

### Root cause
1. **The press on the sheet row was not verified and not escalated.** 2.0.0 pressed the row on the very first scan, while
   the HyperOS bottom sheet was still sliding in (SD Maid SE waits for the row's bounds to stop moving, 500 ms debounce, for
   exactly this sheet — `HyperOsSpecs.kt`), and took `ACTION_CLICK` returning `true` as success. The row is a clickable
   ListView item, so `ACTION_CLICK` "succeeded" without doing anything, the gesture fallback was never reached, and the
   one re-tap after 900 ms re-used the **same node object from the first scan**. Result: the sheet stayed → "row did not
   respond". (Exactly why MIUIX ignores the click is not provable from a log — animation, a re-bound list view or an item
   listener that does not take accessibility clicks; the fix does not depend on which.)
2. **The covering screen let every touch through while FrostPro tapped.** For a gesture tap 1.3.1–2.0.0 set the whole
   cover `FLAG_NOT_TOUCHABLE` for ~1.2 s. The cover's own *Cancel* button sits in the middle-lower part of the screen,
   i.e. right over the sheet's "Clear all data" row (y ≈ 1660–1810). The dualspack dump is consistent with the user
   pressing the cover's Cancel during such a gesture: the finger went through to **"Clear all data"** (→ "Delete all
   data?"), and the user's touch cancelled FrostPro's own gesture (→ "click refused"). FrostPro never pressed OK; the dialog
   was cancelled. (High confidence from timing + layout, not provable from the log; a ROM spring "overshoot" of the sheet
   between reading and tapping is the other, less likely, explanation — also closed now, see the gesture guard.)

### What 2.0.1 changes (engine)
- **Sheet flow** (`FrostAccessibilityService.sheetFlow`): wait until the exact "Clear cache" row's bounds are unchanged
  for 400 ms (cap 2.5 s), then try in order, **each on a fresh scan and each followed by an event-driven wait (1.2 s; 1.8 s
  for the gesture) for the sheet to react** (sheet gone or another dialog up):
  1. `ACTION_CLICK` on the row node itself;
  2. `ACTION_CLICK` on its nearest clickable ancestor (≤ 3 up) **whose whole subtree holds no data / storage / "all"
     wording** (`CacheScreens.safeAncestor`; the ListView, which also holds "Clear all data", is never used);
  3. a **tap gesture at the row's own centre** — only on the node whose own normalised text equals a cache label, only
     when its bounds do **not overlap any data-labelled node** of the sheet and the point is outside every such node
     (`CacheScreens.safeTapPoint`, pure + unit-tested), re-read right before the tap.
  If a data dialog ever appears after a press → cancelled at once (SAFETY_ABORT). Nothing reacted → Cancel / Back and
  "the Clear cache row did not respond" with the press trace in the screen dump.
- **Confirm** (`confirmCache`): waits (event-driven, `t.confirm + 3 s`) for the dialog; the sheet fading out is waited
  out, never pressed; after the sheet the dialog must have a **title that is exactly cache wording**
  (`CacheSafety.isCacheTitle`: "Clear cache?", «حافظه پنهان پاک شود؟», «حافظه پنهان برنامه پاک‌سازی شود؟», …; nothing with
  data / storage / all); the positive button is chosen **only by id** (`android:id/button1`, `miuix:id/button1`,
  `miui:id/button1` — not an app's own `…:id/button1`, AOSP's storage page calls *Clear storage* that) **or by an exact
  confirm word** (OK / «تأیید» / «باشه» / …), re-checked right before the press. Sheet closed but no dialog → nothing more is
  pressed, the cache-size check decides.
- **Covering screen with a one-point hole** (`OverlayCover.openHole/closeHole`, `tapAt`): for every gesture tap four
  opaque shield windows cover the whole screen except a 12 × 12 px square at the tap point; the cover itself becomes
  invisible to input (window alpha 0 + not touchable, so it neither takes nor *obscures* the tap — security apps may filter
  obscured touches). A finger of the user lands on a shield; a tap where the cover's Cancel is still cancels the run.
- **No position logic** anywhere in the cache or force-stop flows (audit): dialogs by id / exact words; Cancel by
  `button2` id or exact cancel word; the Android 15+ force-stop "column" fallback is a hit test on the label's own column
  and now also refuses a container that shows another button's label (`holdsOtherLabel`). No index / left / right picks.
- `press()` in the cache flows no longer clicks a blind parent (`parentFallback = false`; `CacheScreens.target` already
  checked the subtree).
- **Persian HyperOS strings** from the real MIUI SecurityCenter `values-fa-rIR` (github.com/Dissociable/MIUI-XML-12-PERSIAN,
  copy in the project `web/downloads/miui12-securitycenter-fa-strings.xml`) and SD Maid SE `HyperOsLabels`:
  cache «پاک‌سازی حافظه پنهان», «پاک کردن حافظه پنهان»; title «حافظه پنهان پاک شود؟», «حافظه پنهان برنامه پاک‌سازی شود؟»;
  data «پاک‌سازی همه داده‌ها», «پاک‌سازی داده‌ها», «همه داده‌ها حذف شوند؟», «پاک کردن داده‌ها»; force-stop title
  «به اجبار متوقف شود؟». New resource keys read from the phone: `storage_app_detail_clear_cache(_title)`,
  `app_manager_clear_dlg_title` (data), `app_manager_dlg_cancel`. Normalisation unchanged (ZWNJ, ی/ک, hamza, ۀ).
- Log export: "Clear cache: last HyperOS sheet: settled … ms · click_row sent → reacted" (which press worked).

## 2. Setup: "Allow restricted settings" as an explicit first step
On Android 13+ the Accessibility page is now two numbered cards:
1. **Allow restricted settings** — why in one sentence, a small drawn picture of where the switch is (HyperOS / MIUI:
   App info → *Advanced settings* card → switch, from the user's screenshot; stock: App info → ⋮ menu, with "not in the
   menu? try Accessibility once and come back"), button **Open App info**. Ticks itself (`Perms.restricted`) from the
   app-op `android:access_restricted_settings` (`unsafeCheckOpNoThrow` for FrostPro's own uid: ALLOWED → ✓; ERRORED /
   IGNORED → needed); if the op cannot be read, a store install counts as not needed, otherwise the step stays first with
   "do this first if the switch is greyed out". Accessibility already on → ✓.
2. **Turn on Accessibility** — *Open Accessibility*, "Installed apps → FrostPro → On".
The main button follows the step ("Step 1: Open App info" / "Step 2: Open Accessibility"). Persian and English copy
(AOSP's own fa wording «اجازه دادن به تنظیمات محدودشده»). Below Android 13 the page is unchanged.

## Tests
- Engine unit tests: **114 / 114** locally (101 + `Fixes201Test` 13): real-sheet fixtures in English and Persian (two
  spellings, Arabic kaf / ZWNJ / hamza), the exact row and its centre (540, 1890) outside "Clear all data", gesture refused
  when the row overlaps a data row, no ancestor with data wording, the sheet is never confirmed, "Clear cache?" pressed by
  `button1`, **RTL Persian dialogs where OK is on the left and Cancel on the right (android ids, MIUIX ids and no ids)
  handled by id / word**, LTR and RTL pick the same button at opposite positions, "Delete all data?" cancelled in English
  and RTL Persian, exact cache titles, dialog-id prefixes (an app's own `button1` is not a dialog button — caught a
  regression against the AOSP storage fixture on the first run). Existing safety tests unchanged.
- E2E: new `EngineE2ETest.t10_coverLetsOnlyFrostProsTapThrough` (dummy shield UI: FROST-TOP filters obscured touches,
  like a security app): a "user" tap with the cover up and a "user" tap beside the hole are both swallowed, FrostPro's
  gesture through the hole clicks FROST-TOP once; without the cover the same tap works.
- Screenshots: `ob_rs_xiaomi`, `ob_rs_stock`, `ob_rs_allowed`, `ob_rs_all_done` (fa + en, light + dark) reviewed.
- CI results: see "CI and release" below.

## Not verified on a real device
- Which of the three presses HyperOS 2 takes (the log export now says); the "Clear cache?" title wording on the user's
  phone in Persian (the phone's own `app_manager_dlg_clear_cache_title` is read at run time, plus the built-ins).
- The shield windows on HyperOS (accessibility overlays; emulator-tested only), the app-op read on HyperOS 2 and whether
  HyperOS's toggle sets the same op.
- No HyperOS emulator exists; the sheet flow is covered by fixture tests built from the user's dumps.

## CI and release
- Branch `fix-2.0.1` @ `3177847`: Build 50390072564 ✅, Screenshots 50390075535 ✅ (ob_rs_* reviewed fa + en, light +
  dark), **E2E 50390078798 ✅ — 24/24 on API 30, 34 and 35** (72/72; new t10 passed on all three: logcat
  `t10 clicks=[top]`, i.e. the two "user" taps under the cover / beside the hole never reached the page, FrostPro's
  gesture through the hole reached an obscured-touch-filtering button). Data-sentinel tests CacheE2ETest t01–t04 and
  UiE2ETest u03 pass on every API. t09 avg per app: API 30 2150 ms, API 34 3697 ms, API 35 3421 ms.
- `main` merge `ca042ab` (no-ff): Build 50392925508 ✅, Screenshots 50392925464 ✅, E2E 50392925571 ✅ 24/24 on API 30, 34 and 35.
- Tag `v2.0.1` → `ca042ab`, tag Build 50392928499 ✅ attached the assets. Release (published, latest, not draft):
  https://github.com/Miladx79/FrostPro/releases/tag/v2.0.1 — Persian + English notes.
- `FrostPro-v2.0.1.apk` 2,454,087 B: apksigner v2 + v3, one signer, cert SHA-256
  `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7`; aapt2 `com.milad.frostpro` 2.0.1 (code 9).
  `FrostPro-v2.0.1-debug.apk` 14,448,249 B. `SHA256SUMS.txt` verified. Installs over 2.0.0 in place.

## What the user should test (HyperOS, Persian and English)
1. Cache tab → Clear cache (test run on one app). Expected: sheet → «پاک‌سازی حافظه پنهان» pressed → «حافظه پنهان پاک شود؟» →
   «تأیید» → size drops. Then Settings → About → Send log: the line "Clear cache: last HyperOS sheet: …" says which press
   worked (click_row / click_ancestor / gesture).
2. During a clean, touching the blue screen must never open anything underneath; its Cancel still cancels.
3. Fresh install from the APK on Android 13+: setup → Accessibility page shows step 1 "Allow restricted settings" first;
   after turning the switch on in App info and coming back, step 1 shows ✓ (if it does not tick, the app-op is not readable
   on HyperOS — tell us; the step still works as a guide).
4. Check `com.ludashi.dualspack` (Dual Space plugin) still has its data: in the 2.0.0 run a "Delete all data?" dialog
   appeared for it (most likely a touch through the cover during FrostPro's tap) and was cancelled by FrostPro.
