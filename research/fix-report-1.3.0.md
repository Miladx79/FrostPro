# FrostPro 1.3.0: "do tonight" feature report (2026-12-17)

- Repo: https://github.com/Miladx79/FrostPro (public, GPL-3.0-or-later). Built on branch `features-1.3` (from `main` = v1.2.0
  `5218d0a`), then merged with `e2e-tests` into **`release-1.3`** → `main`, tagged **v1.3.0** (see the E2E section at the end
  and `research/e2e-report.md`).
- versionCode 6 / versionName 1.3.0 (same app id `com.milad.frostpro`, same key → in-place update over 1.2.0 once released).
- Source of the feature list: `research/gap-research-1.3.md` (committed on this branch in `1790a1d`), items T1–T10 + W4/W5.

## Commits on `features-1.3`
| Commit | What |
|---|---|
| `1790a1d` | research: 1.3 feature-gap research (copied from the e2e working copy, untouched there) |
| `ed05b4c` | engine: self-heal, call guard, screen lock, close-current pick, rarely-used, wake-up facts, restart watch, conflicts / exit reasons, label-cache invalidation, greyed clear control skip + unit tests |
| `a2bd680` | app: setup / Home / tiles / shortcuts / WorkService / Automation / UI for all of the above, strings fa+en, screenshot tests |
| `3b05db8` | visual pass 1: softer amber warnings, Diagnostics cards first, offenders higher in Stats, shorter lock text, card screenshots; self-heal also for 1.2.0 upgraders who granted the permission |
| `99e3751` | LockPolicy (tested), HyperOS control-center package (`miui.systemui.plugin`) never counts as "the app on screen", README |
| `6a88c2a` | visual pass 2: self-heal switch / "Repair now" only after the grant; screenshot with the permission granted |
| (this file) | `research/fix-report-1.3.0.md` |

## What is implemented (all usable with Accessibility only on HyperOS / Android 14)

1. **Accessibility self-heal** (`engine/a11y/SelfHeal.kt`: `A11yList`, `A11ySelfHeal`).
   - Manifest asks for `WRITE_SECURE_SETTINGS` (never granted at install). Granted once with
     `adb shell pm grant com.milad.frostpro android.permission.WRITE_SECURE_SETTINGS`, or **one tap with Shizuku**
     (new AIDL verb `grantSecureSettings` = 18, implemented in `FrostServiceImpl` and `RootShellOps`; only that permission).
   - Setup → Accessibility has a new **"Keep Accessibility on"** card: status pill, the command in a `CommandBox` with
     **Copy**, "Grant with Shizuku" when Shizuku is up, **Xiaomi note** about "USB debugging (Security settings)", an
     "Open Web ADB" link, then (once granted) the **Repair automatically** switch, **Repair now** and the last result.
   - Repair: off → our entry is added back + `accessibility_enabled=1`; on-but-not-bound for > 5 s ("stuck") → our entry
     removed, 1.8 s, re-added, then waits for `onServiceConnected`. Only FrostPro's own entry is ever touched; the list is
     trimmed (no spaces / blank entries: W19). Same trimming added to the Shizuku / root `enableAccessibility` paths.
   - Triggers: app start (+2.5 s), a `ContentObserver` on `enabled_accessibility_services` (3 s debounce), unlock, every
     5 min in AutomationService, boot / package-replaced (`SystemReceiver`, `goAsync`), and **right before every
     accessibility run** (`AccessibilityBackend.apply`). Home's "service not running" card repairs at once when the
     permission is there ("FrostPro is switching it back on…"), otherwise it offers "Keep it on" (→ setup) and Settings.
   - Only acts when the user set Accessibility up (disclosure accepted, and the service ran once or the permission was
     granted on purpose) and the switch is on. The switch text says to turn it off first if you want Accessibility off.
2. **Freeze & lock / Boost & lock**: `WorkService.FREEZE_LOCK` / `BOOST_LOCK`; two new **QS tiles**, a static launcher
   shortcut (Freeze & lock) + pinnable ones (Freeze & lock, Boost & lock), and the **"Lock the phone when done"** option
   for Freeze list / Boost started from a tile, shortcut, widget or notification (`LockPolicy`, unit-tested). Lock =
   `performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)` (API 28+, fingerprint / face keep working), fallbacks Shizuku
   `input keyevent 223` and `DevicePolicyManager.lockNow()` if FrostPro is admin. Never locks during a call. Toast when
   locking is impossible.
3. **Close the app on screen**: QS tile **"Close app"** (subtitle names the app under the shade; picked at click time from
   the accessibility foreground history) and a static + pinnable **"Close last app"** shortcut (launcher is in front,
   so it closes the app you just left). Without Accessibility: last `ACTIVITY_RESUMED` from Usage access (30 min).
   Excluded: launchers, IME, System UI, HyperOS control center (`miui.systemui.plugin`), Settings, Security, FrostPro;
   SafetyGuard-protected apps → "… is protected". Flow: dismiss shade → Home → force-stop (`skipForeground = false`).
4. **Boost & open**: pinned shortcut per app (icon = the app's icon with a rocket badge). From Settings → Automation →
   Shortcuts & tiles → "Boost & open…" (single-app picker with search) or the app's detail sheet. Runs Boost on every
   other target (`boostPlan()` minus the app), then `unfreezeAndLaunch`.
5. **Call guard** (`CallGuard`): `AudioManager.mode` ∈ ringtone / in call / in communication / screening / redirect, or
   (API < 31, no permission needed) `TelephonyManager.callState`. `AccessibilityBackend` returns `IN_CALL` → the engine
   queues the apps in `PendingQueue` ("Waiting: a call is in progress" in History). Clear-cache with Accessibility skips
   too; a scheduled clean waits (`cachePending`). The queue runs when the call ends: Android 12+
   `addOnModeChangedListener`, older phones the 60 s tick; `runPending()` refuses while still in a call; unlock path too.
6. **Rarely used suggestions** (`RarelyUsed`): user, launchable apps not on screen for 3/7/14/30 days (installed
   before the window; protected / exceptions / already listed excluded), "based on N days of history" when the phone keeps
   less. Card at the top of the Freeze list screen (chips, icons, **Review** → picker preselected, **Add all**) and a
   dismissible Home notice ("N rarely used apps could go on the Freeze list").
7. **Wake-up chips** (`WakeFacts` / `WakeInspector`, cached per version): push (FCM `c2dm RECEIVE` receiver or
   permission), boot receivers (incl. LOCKED_BOOT / QUICKBOOT), widgets, exact alarms, sync adapters, `JobService`s,
   foreground service, accessibility / notification-listener services. "Can wake up by itself" section in the app
   sheet, a small bell on app rows for push apps, and a **warning dialog** (Keep / Remove them) when push or
   notification-listener apps are added to the Freeze list from the sheet, the Freeze-list picker or the suggestions.
8. **Restart detector** (`RestartWatch`): every force-stop whose stopped flag is really set is watched; if the flag is
   cleared without the user opening the app (accessibility foreground or Usage access `ACTIVITY_RESUMED`/last used),
   it counts as "came back on its own" (History info row + counter). Checked at app start, every 10 min in
   AutomationService and when Stats opens. Stats → **"Came back on their own"** (worst offenders, bars, tap → app sheet,
   tip). Reset with Stats reset. Entries older than 3 days are dropped.
9. **Battery restriction helper**: app sheet row **"Battery restriction"** → HyperOS `miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY`
   → `com.miui.powerkeeper/.ui.HiddenAppsConfigActivity` → SecurityCenter `ApplicationsDetailsActivity` → App info
   (first that opens). OEM checklist: "Battery saver" button for FrostPro itself on Xiaomi, and a new step
   **"Don't pause FrostPro if unused"** (API 30+, done = `isAutoRevokeWhitelisted`, opens `ACTION_AUTO_REVOKE_PERMISSIONS`).
10. **Diagnostics**: "Other cleaners" (Greenify, KillApps `com.tafayor.killall`, Hibernator, Baxa, SD Maid / SE,
    SuperFreezZ, Ice Box, Zenify, CCleaner…) whose accessibility service is enabled, with a Home warning; "Why FrostPro
    last stopped" (`ApplicationExitInfo`, API 30+) with a force-stop explanation and Fix → setup. Both, plus the
    self-heal state, call state and offenders, are in the **log export**.
11. **Bug fixes**: (W4) `LabelSource` caches are keyed by languages **and** `package@versionCode:lastUpdateTime` of
    Settings / SecurityCenter / … (`KeyedCache`, `LabelCacheKey`), so an updated Security app is re-read; (W5) a greyed
    HyperOS "Clear data" menu (opener) is detected and the app is skipped at once (`CacheText.GREYED`, "Clear control is
    greyed out: skipped") instead of waiting for the sheet deadline twice.

**Clear-cache safety rules unchanged**: no new tap target; the only change in the cache flow is that a disabled opener
is never pressed and the app is skipped; the IN_CALL check only skips.

## Tests
- `:engine:testDebugUnitTest`: **79 tests, 0 failures** (65 in 1.2.0). New `Features130Test` (14): self-heal list add /
  remove / spaces / other services kept; call-guard modes and queue-until-call-ends; lock policy; close-current pick
  (launcher / self / System UI / HyperOS control center skipped); rarely-used rules + history days; wake-up chip
  parsing (messenger vs game, C2DM permission, locked boot, notification listener); restart detector (came back /
  opened by user / uninstalled / too old / opened before the stop) + offender counting; conflicting services;
  exit-reason mapping; **label cache invalidation** (same versions cached, SecurityCenter update / language change reload).
- Local: `:app:compileDebugUnitTestKotlin` OK (arm64 sandbox, `--no-daemon`).
- CI on the branch: Build 49934000165 ✅ (`a2bd680`), Screenshots 49934003070 ✅ and 49934920310 ✅; final runs on
  `6a88c2a`: **Build 49935739834 ✅** (engine tests, debug + release, artifact `FrostPro-6a88c2a` 21.3 MB) and
  **Screenshots 49935742890 ✅** (47 PNGs per language, reviewed; nothing left to fix).

## Screenshots reviewed (fa + en, light + dark)
New tests: `lists_suggest_light/dark`, `stats_offenders_light/dark`, `diagnostics_light/dark`, `setup_a11y_heal_light/dark`,
`settings_automation_light/dark`, `detail_wake_light/dark` (app sheet with chips, `captureScreenRoboImage`),
`heal_card_light/dark`, `heal_card_granted_dark`, `shortcuts_card_light/dark` (47 per language now).
Fixed after review: the amber warning was a saturated orange slab (NoticeCard re-applies 55 % alpha) → soft
`amberContainer()`; Diagnostics' new cards were below the long device dump → moved first; offenders card was below the
fold → under the totals; the "lock when done" subtitle was five lines → shortened; the self-heal switch showed as a
disabled "on" switch and "Last check: Self-repair is off" before the grant → hidden until granted; the Freeze & lock row
icon was too dark in dark mode → theme primary. RTL, Persian digits and Jalali dates are right on all new screens.

## Not done / caveats
- **No device test.** Not exercised on a phone: the self-heal cycle on HyperOS (and whether `pm grant` needs "USB
  debugging (Security settings)" there — the UI says so), GLOBAL_ACTION_LOCK_SCREEN on HyperOS, the tile picking the
  app under HyperOS's Control Center (package `miui.systemui.plugin` assumed), the powerkeeper battery page intents,
  `ACTION_AUTO_REVOKE_PERMISSIONS` on HyperOS, the call-guard listener, the restart detector's real counts.
- Self-heal cannot help after FrostPro itself is force-stopped until something starts its process again (boot, opening
  the app); the OEM steps (autostart, no restrictions, lock in Recents) still matter.
- If the user switches FrostPro's service off on purpose while "Repair automatically" is on, it comes back within ~3 s
  (documented in the switch text; that is the intended trade-off).
- Static launcher shortcuts are now 5 (Boost, Freeze list, Freeze & lock, Close last app, Frozen drawer); launchers that
  show only 4 hide the drawer one. Dynamic group shortcuts only appear when the launcher allows more than 5.
- No widget button for Freeze & lock (P2-8), no overnight report (T11), no Device Owner Xiaomi warnings text (T12),
  no on-demand Accessibility (P1-3).
- `PendingQueue` keeps waiting until the call ends only while AutomationService runs (it does whenever "Finish on
  unlock" is on with Accessibility, the default); otherwise the queue runs at the next unlock.
- Robolectric renders: placeholder icons, no blur. `home_conflict` was dropped (the warning is below the fold there);
  the conflict card is covered by the Diagnostics shots.

## Merge with the emulator E2E work (release-1.3)
`release-1.3` = `e2e-tests` (emulator E2E workflow + the bugs it found) + `features-1.3`. Conflicts: `app/build.gradle.kts`
(versionCode 6 / 1.3.0 **and** the `testInstrumentationRunner`) and `FrostAccessibilityService.kt` (the e2e branch had
moved the cache-page reader into the pure `CacheScreens`; the 1.3 greyed-"Clear data" skip (`openerDisabled`,
`CacheText.GREYED`) was ported there). FrostUi.kt, settings.gradle.kts, CacheCleaner, Connectors and FrostServiceImpl
merged cleanly (checked by hand: `grantSecureSettings` + the Android 14 Shizuku cache guard both present).

Fixes made while getting E2E green on the merged code (details in `e2e-report.md`):
- Shizuku (adb mode) cache clean that frees nothing on an older build (Android 11 emulator): remembered per OS build,
  the same clean is redone with Accessibility at once.
- Android 14 SPA App info scrolled past its header → scroll back up after three scrolls down ("force-stop button not
  found" on the VPN dummy).
- Boost: an app that only declares a VpnService is a VPN app (never "busy") only while a VPN is connected.
- New E2E class `Features130E2ETest`: Freeze & lock, Close app tile, self-heal (adb grant → service off → back on by
  itself), Repair now. Call guard not automated (no in-device way to start a call).

Tests after the merge: `:engine:testDebugUnitTest` **92 tests, 0 failures** (79 from 1.3 + 13 HyperOS/AOSP screen-fixture
tests from the E2E branch); 26 emulator tests × 3 API levels (results in `e2e-report.md`).

## Final E2E and release (2026-12-17)
- Last test-side fixes (no app change): per-launch ready nonce from the dummy (u03 raced a slow 9 MB cache fill on
  API 35), Boost busy check waits for the late foreground-service usage event (t02, API 30), bulk watchdog ignores the
  test's own UiAutomation lock wait (API 30). See `e2e-report.md` "Final-round log".
- **E2E 49957756640 ✅ on `2ba9b38`: 26/26 on API 30, 34, 35 (78/78)**, Build 49957772338 ✅, Screenshots 49957775127 ✅.
- Merged `release-1.3` → `main` (no-ff, `bc78e1a`), tagged **v1.3.0**; tag Build 49961169484 ✅ attached the APKs.
  Release (published, latest): https://github.com/Miladx79/FrostPro/releases/tag/v1.3.0 — `FrostPro-v1.3.0.apk`
  4,349,709 B (apksigner v2+v3, cert SHA-256 `ee812bcf77f2…cfd7` = the permanent key; com.milad.frostpro 1.3.0 code 6),
  `FrostPro-v1.3.0-debug.apk` 18,781,316 B, `SHA256SUMS.txt` (verified). Installs over 1.2.0 in place.
