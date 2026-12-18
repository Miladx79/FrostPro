# FrostPro 2.0.2 — HyperOS "Clear cache?" dialog, touch-proof cover, one signing key (2026-12-19)

Source: the user's real-device log of 2.0.1 debug — Xiaomi 22101320G (redwood), HyperOS OS2.0, Android 14, en-US:
`files/uploads/FrostPro-logs-20261219-0129-9e25a02fc695.txt` (four accessibility screen dumps) and screenshots
`Screenshot_2026-12-19-00-16-13-952` (sheet "Clear data": *Clear all data* / *Clear cache* / *Cancel*) and
`…00-16-17-861` (dialog "Clear cache?" Cancel / OK). Branch `fix-2.0.2` from `main` (v2.0.1); a first worker crashed,
its uncommitted work was saved as `e224a66` and reviewed/kept by the second worker. versionCode 10 / versionName 2.0.2,
same `applicationId` and key (`ee812bcf…`). Research: `research/cache-research-2.0.2.md` (SD Maid SE HyperOS spec).

## 1. Clear cache: every app pressed twice, "the Clear cache row did not respond"

### What the log shows (verified)
- All four dumps (01:28:33, :37, :41, :43) show **the "Clear cache?" dialog**, not the sheet: `#alertTitle "Clear cache?"`,
  `#button2 "Cancel"`, `#button1 "OK"`, pkg `com.miui.securitycenter`, `dialog_root_view › parentPanel`. So FrostPro's
  gesture on the row **worked** every time.
- The traces say `click_row n/a · click_ancestor n/a · gesture sent → no reaction`: the sheet row is not clickable on
  this HyperOS build (SD Maid SE: "now it is usually an unclickable TextView"), the gesture is what HyperOS takes.
- 01:28:43 (`com.chrome.dew`): the dialog was still sliding in (`parentPanel 33,2076-1047,2400`, `buttonPanel [h]`,
  buttons `[ch]` = not yet visible) and 2.0.1 reported *"stopped for safety: the screen offered to delete app data"*.
- History: 9 apps failed (6 × "row did not respond", 2 × safety stop, 1 × "cache size did not change"), freed 0.

### Root cause
1. `Labels.norm` drops punctuation, so the dialog **title "Clear cache?" normalised to the row label "Clear cache"**.
   `CacheScreens.sheet()` therefore found a "Clear cache row" (the title) and `CacheScreens.dialog()` flagged the dialog
   as `cacheRow` (= the sheet). 2.0.1's reaction check (`awaitSheetReaction`) saw "the sheet is still there" for 1.8 s →
   *no reaction* → dump + `backOut` (pressed **Cancel** on the real "Clear cache?" dialog) → `Watchdog.retrying` ran the
   app a second time → the row was pressed again → the user saw every app pressed twice, and nothing was ever confirmed.
2. The false safety stop: during the hand-over the reaction check reads a frame where the old sheet is fading out (title
   "Clear data", only *Cancel*, no cache row visible). `dialogAction` = CANCEL and `cacheRow` = false → classified
   DATA_DIALOG on a single frame, although that "dialog" could not confirm anything. The dump taken a moment later shows
   the sliding cache dialog. (Inferred from timing; the fading frame itself is not in the log.)

### What 2.0.2 changes (engine)
- **A question is never a press target** (`CacheSafety.isQuestion`, `isClearCacheTarget`): text ending in `?`, `؟`, `？`
  (RLM/LRM trimmed). A node with `id/alertTitle` is never a sheet row (`CacheScreens.sheet`), never `cacheRow`
  (`CacheScreens.dialogs`). SD Maid SE solves the same confusion by matching dialog titles only on alert-id nodes.
- **`SheetSession`** (new, pure state machine, unit-tested against the dumps): SETTLE (row bounds unchanged 400 ms, cap
  2.5 s) → press the exact row **once** (ACTION_CLICK if clickable → safe clickable ancestor → gesture at the row centre
  outside every data-labelled node) → REACT: a **cache-titled dialog is the reaction** (even in the same window / panel);
  the row is pressed again only if the very same sheet stayed untouched for the whole wait and no other dialog ever
  appeared; a gesture cancelled by a user's finger is retried that way (≤ 2) → CONFIRM: OK only when it is visible (not
  `[h]` / sliding), enabled, found by `button1` id (framework / MIUIX, or the dialog's own `…:id/button1` **only inside a
  cache-titled dialog and only with an exact confirm word**) or by exact confirm word (OK / «تأیید» / «باشه» …), bounds
  unchanged 200 ms; **never by position** (RTL swaps the buttons) → AFTER_OK.
- **Data safety kept:** a cache-titled dialog is never a data dialog. A real data / "all" dialog (`isDataConfirm`: data
  or "all" wording, not cache-titled, **can confirm** = has button1 / a non-cancel button) that stays the same for two
  scans ≥ 250 ms apart → SAFETY_ABORT, cancelled at once. The fading sheet (cannot confirm) is not a data dialog.
  "Clear all data" / data / storage / "all" rows are never pressed (unchanged `CacheSafety` + `safeTapPoint`).
- **One row press per app:** `clearCaches` no longer retries an app whose row was already pressed in this run
  (`rowPressedFor`), so a timeout after the press cannot press the row again. Whole-session cap 20 s.
- Screen dumps keep framework / MIUIX id prefixes (`#android:button1` vs an app's own `#button1`).
- Log export / dump traces: `sheet · settled … · gesture sent → cache dialog · ok sent · confirmed`.

## 2. Touch-proof covering screen
- Every touch on the cover and on the shield windows is swallowed and only noted (`fingerDown`); **no touch stops the
  run** (2.0.1's shields still forwarded a tap at the Cancel spot as Cancel).
- **Cancel = hold for 1 s** (fill runs across the button; sliding off / second finger / lifting early lets go), timed by
  a `Handler` — not by the animator, which ends at once when "animator duration scale" is off — plus the notification's
  Cancel. Copy: "Touches are ignored. To stop, hold Cancel for 1 second or tap Cancel in the notification." (fa + en).
- FrostPro clicks by node `ACTION_CLICK` wherever the node takes it. For the unavoidable gesture (HyperOS row): waits
  (≤ 1.5 s) until no finger is on the screen, opens a **2 × 2 px** hole only for the ~0.2 s of the gesture, the cover is
  invisible to input meanwhile, a finger lands on a shield; a gesture cancelled by a real touch (`onCancelled`) is
  reported as TOUCH_CANCELLED and retried only if the sheet is unchanged.
- E2E: `t10_coverLetsOnlyFrostProsTapThrough` (unchanged, user taps swallowed, FrostPro's tap passes) and new
  `t11_coverCancelNeedsAHold` (short tap on Cancel → not cancelled; 1.4 s hold → cancelled exactly once).

## 3. Signing — both APKs install over each other
`app/build.gradle.kts`: the **debug** build type uses the release signing config when the release key is present (CI
secrets / `keystore/release.properties`); E2E / local builds without it keep the debug key. Release assets
`FrostPro-v2.0.2.apk` and `FrostPro-v2.0.2-debug.apk` are both signed with `ee812bcf…`. README (en + fa): both files
share the key; a 2.0.1-or-older *debug* APK must be uninstalled once.

## 4. Onboarding "Allow restricted settings"
On HyperOS (user's phone) the option is in App info's **⋮ menu at the top right**, as on stock Android — not under
*Advanced settings*. The drawn picture now shows the App info bar with ① ⋮ and ② the menu item "Allow restricted
settings" (mirrored in RTL); copy fa + en updated; README updated.

## 5. "Accessibility: enabled, service not running"
The same log shows exit reason `SwipeUpClean` at 01:28:55: HyperOS force-stopped FrostPro from Recents; Android then
keeps the switch on but does not bind the service again until it is toggled.
- Self-check: not reported in the first 4 s after process start (`isConnecting`, Android is still binding); the log
  export adds what Android itself lists as bound (`AccessibilityManager.getEnabledAccessibilityServiceList`) and the
  process age, with the fix in words.
- In-app: Home and now also the Cache tab show "Android stopped FrostPro's service (Xiaomi does this when FrostPro is
  swiped away). Tap Fix, turn FrostPro off, then on again" → Fix opens Accessibility; the notification adds "lock FrostPro
  in Recents" (fa + en).

## Tests
- Engine unit tests: **129 / 129** locally (`Fixes202Test` 15 new: the real dumps as fixtures — dialog with app ids /
  android ids / sliding `[h]`, sheet, sliding sheet, fading sheet; a question is never a target; the dialog is not the
  sheet; sliding dialog waited for, never pressed; **exactly one row press and one OK per app**; OK only after settle;
  "Delete all data?" after the press only cancelled; fading sheet alone no safety stop; re-press only while the sheet is
  unchanged; no second press once any dialog appeared; finger-cancelled gesture retried; Persian RTL dialog by id/word).
  `Fixes131Test` updated: a "…؟" title is no longer a target; dump format with id prefixes.
- CI: see below.

## Not verified on a real device
- The whole HyperOS flow end-to-end (no HyperOS emulator); covered by replaying the user's dumps through `SheetSession`.
- Whether the "Clear cache?" OK on this phone carries `android:id/button1` or `com.miui.securitycenter:id/button1`
  (2.0.1 dumps hid the prefix) — both variants are tested; 2.0.2's dumps show it.
- Hold-to-cancel and shields on HyperOS (emulator only); whether HyperOS rebinds the service without a toggle.

## CI and release
- Branch `fix-2.0.2` @ `90b698f`: Build 50401507548 ✅ (debug **and** release APK both cert `ee812bcf…`), Screenshots
  50401510089 ✅ (`ob_rs_xiaomi` / `ob_rs_stock` fa + en, light + dark reviewed: ① ⋮ ② menu item, mirrored in fa),
  **E2E 50401512654 ✅ 25/25 on API 30, 34 and 35** (t10 cover hole, new t11 hold-to-cancel; data-sentinel
  CacheE2ETest t01–t04 and UiE2ETest u03 pass on every API).
- `main` merge `98a52d2` (no-ff): Build 50404748292 ✅, Screenshots 50404748380 ✅, E2E 50404748248 ✅ 25/25 on API 30, 34, 35.
- Tag `v2.0.2` → `98a52d2`, tag Build 50405528677 ✅ attached the assets. Release (published, latest, not draft, fa + en notes
  from `research/release-notes-2.0.2.md`): https://github.com/Miladx79/FrostPro/releases/tag/v2.0.2
- `FrostPro-v2.0.2.apk` 2,455,363 B and `FrostPro-v2.0.2-debug.apk` 14,511,594 B: apksigner v2 + v3, one signer each, cert
  SHA-256 `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7` on **both**; aapt2 `com.milad.frostpro`
  2.0.2 (code 10) on both. `SHA256SUMS.txt` verified (`sha256sum -c`).

## What the user should test (HyperOS)
1. If the 2.0.1 debug APK is installed: uninstall once, then install either 2.0.2 file (they now install over each other).
2. Cache tab → Clear cache (test run on one app): expected sheet → "Clear cache" pressed once → "Clear cache?" → OK once →
   size drops. Settings → About → Send log: the dump/trace line should read `… gesture sent → cache dialog · ok sent · confirmed`.
3. During a run, touch / hold the blue screen: nothing happens underneath and the run continues; holding Cancel 1 s stops it.
4. Setup on a fresh install: step 1 picture shows App info's ⋮ menu.
5. After swiping FrostPro away in Recents: Home / Cache show "Android stopped FrostPro's service …" with Fix.
