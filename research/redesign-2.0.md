# FrostPro 2.0 — radical simplification + redesign (2026-12-18)

The user (Xiaomi redwood, HyperOS 2, Android 14, fa) found 1.3.1 "too cluttered, messy, the permission steps are
confusing". 2.0 turns FrostPro into a KillApps-style app: one engine, one button, one list. Branch `v2` → `main`,
versionCode 8 / versionName 2.0.0, same `applicationId` (`com.milad.frostpro`) and signing key (`ee812bcf…`), so it
installs over 1.3.1.

## 1. What was removed

| Area | Removed |
|---|---|
| Engine backends | Shizuku (Shizuku-API + provider, UserService/AIDL `IFrostService`, `FrostServiceImpl`), root (libsu core/service, RootService), Device Owner (`FrostAdminReceiver`, device-admin XML), Dhizuku (Dhizuku-API), AndroidHiddenApiBypass, the JitPack repository |
| Engine features | freeze levels (restrict / suspend / disable / hide), unfreeze, per-app levels, backend order / preferred backend, speed / overlay / finish options, "degraded level" notices, `WRITE_SECURE_SETTINGS` accessibility self-heal, restart detector, wake-up inspector, rarely-used suggestions, messenger suggestions, conflict check, lock screen after runs, close-app-on-screen, Boost & open, re-freeze on leave / TempUnfrozen, background-timer automation, Freeze list |
| UI | Apps tab, Frozen tab, Groups, Schedules, History screen, Stats, Diagnostics, Backends / Setup screens, help sheet, picker sheets, detail sheet, home insight / wake-up chips, diagnostics cards, the haze backdrop, "Reset settings" button, corners / density / contrast / motion / font / text-size / amoled / start-tab options |
| Entry points | widget (Glance), 6 of the 7 QS tiles (Boost & lock, Freeze list, Freeze & lock, Close app, Cache, Auto), 4 of the 5 shortcuts, dynamic shortcuts, Tasker/MacroDroid API receiver, package-added receiver / new-app prompt, exact-alarm schedules |
| Permissions | `WRITE_SECURE_SETTINGS`, `SCHEDULE_EXACT_ALARM`, `KILL_BACKGROUND_PROCESSES`, `VIBRATE`, `REQUEST_INSTALL_PACKAGES`, `USE_BIOMETRIC`, Shizuku provider (`INTERACT_ACROSS_USERS_FULL`), device-admin receiver; WorkManager / Glance / biometric / haze dependencies (and the permissions they merge in) |
| Self-update | in-app APK download + install (needs `REQUEST_INSTALL_PACKAGES`): "Check for updates" now opens the GitHub release page |
| Tests | `ShizukuE2ETest`, `Features130E2ETest`, unit tests of removed features (self-heal list, lock policy, foreground picker, rarely-used, wake facts, restart detector, conflicts, messengers) |

Kept: the accessibility force-stop automation and clear-cache flows (SD Maid SE-derived, GPL attribution unchanged in
`NOTICE` / `THIRD_PARTY_NOTICES.md`), all clear-cache safety rules (exact cache labels only; data / storage / "all"
dialogs cancelled; one-app test run), the call guard (no run during a call; queued until it ends), VPN detection with
"Keep my VPN running", idle memo, screen dumps in the log, run-interrupted marker, log export.

### Permissions now (and why)
| Permission | Why it stays |
|---|---|
| Accessibility service | The only way without root to press Force stop / Clear cache. |
| `PACKAGE_USAGE_STATS` (Usage access, user-granted, optional) | Foreground-service events (keep music / navigation), "sign of life" events for ordering the list, recent app on screen, and `StorageStatsManager` cache sizes (Android returns them only with Usage access). Without it Stop all still works (uses Android's stopped flag); the Cache tab asks for it. |
| `QUERY_ALL_PACKAGES` | Android 11+ hides other apps' `ApplicationInfo` (stopped flag, labels, App info) without it; the list of running apps and the cache list need every installed app. |
| `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE` | Progress + Cancel while a run drives Settings (a run must not live in a receiver — 1.0.0 ANR). |
| `RECEIVE_BOOT_COMPLETED` | Only to restart the "close after screen off" listener after a reboot. |
| `INTERNET` | Only "Check for updates". |
| `ACCESS_NETWORK_STATE` (engine) | Is a VPN connected (Keep my VPN running / verify a VPN app stopped). |
| Overlay (`SYSTEM_ALERT_WINDOW`) | **Not requested**: the covering screen during a run is a `TYPE_ACCESSIBILITY_OVERLAY` window, which an accessibility service may add without it. |

## 2. The new model — "Stop all"

* **Home** lists the apps that may be running and has one big round button «بستن همه» / *Stop all* with the number
  of apps it will close. Tap = close them all (progress ring + "4 of 10" + Cancel in the button and the notification).
  The result shows as a chip ("10 apps closed · 480 MB freed") and a snackbar.
* **One list: "Never close"** (`exceptions` — the 1.x Boost Exceptions, kept as is). Shield icon on each Home row adds
  an app; Settings → Never close is a searchable picker. Everything else is closed.
* **Built-in essentials are always kept** (not shown as choices): FrostPro, System UI, Settings, phone / telecom,
  launcher, keyboard, default dialer & SMS, enabled accessibility services, device admins, Play Store / Play services /
  GSF, Xiaomi push (`com.xiaomi.xmsf`), SecurityCenter, WebView, root / Shizuku managers; the app on screen; apps with a
  running foreground service (music, navigation, call) shown as "left running"; the connected VPN's app (switch, default
  on).
* **Close system apps too** (Settings switch, default off, stored under the 1.x key `boostIncludeSystem`): with it on,
  running pre-installed apps **that have a launcher icon** (Gallery, Browser, Mi Video…) or a live foreground service are
  listed and closed; system services without an icon are never touched. E2E `t08` checks that the switch changes the
  list and the stopped set.
* **Auto-close after the screen turns off** (switch): after 5 s of screen-off the current list is queued; it is closed
  right after the next unlock (Android never lets an accessibility service open Settings over the lock screen), or
  when a call ends.
* **Freeze list migration**: dropped (with its levels, groups and schedules). Reason: in 2.0 the only action is a force
  stop of everything that runs, so a separate "always stop" list is redundant (every running app is stopped anyway); the
  user's 1.x Exceptions are the one list that still means something and is kept unchanged.
* **Cache tab** (second tab): total of the ticked caches, «پاک کردن کش» button, list with checkbox + size per app
  (unticked = `cacheExclusions`). 1.x "Cache list" (only these apps) is turned into "all other scanned apps unticked" once
  at the first scan (E2E `CacheE2ETest.t03`). Safety unchanged.
* **History screen removed** (clutter); History is still recorded and included in Settings → About → Send log.

### Running-app detection (why apps were missing) and speed
* 1.x without root required **"not stopped AND used in the last 12 h"** (Usage access). Apps started in the background
  by a push message, a boot receiver or a job (never opened by the user) were therefore never listed — the main reason
  the list "missed apps". Android 8+ gives third-party apps no process list (`getRunningAppProcesses` /
  `getRunningServices` return only the caller), so 2.0 uses the one per-app fact Android does give everyone:
  `ApplicationInfo.FLAG_STOPPED`. **Every not-stopped user app with an icon** is listed (KillApps does the same),
  plus user apps without an icon that show a sign of life (any Usage event since boot, a foreground service, or a VPN),
  minus the essentials above and apps App info recently showed as not running (idle memo, 3 h, woken by any usage
  event or the accessibility service seeing it on screen). Apps with a sign of life since boot (Usage events since
  `elapsedRealtime` 0 + every package the accessibility service saw on screen) are listed first.
* After a force stop `FLAG_STOPPED` is set, so the list shrinks exactly; an app App info shows greyed (HyperOS: no
  process) is a quick "was not running" and is remembered.
* Speed (final engine changes and measured numbers: `research/e2e-report.md` → 2.0.0): per-app timing is now recorded (`Report.perAppMs`, avg in the log, E2E `t09` writes `speed_apiNN.txt`).
  Defaults tightened: launch wait 2.6 s (was 3.0), page 4.0 s (4.5), confirm 1.7 s (2.0), verify 1.5 s (1.8),
  polling 50 ms (90), unnamed-page trust 650 ms (900), greyed-button stability 350 ms (450). Already-stopped apps are
  skipped without opening App info. Measured numbers: see the CI section of the final report.

## 3. Onboarding study (public sources only; nothing decompiled)

| App | What its first run does | Source |
|---|---|---|
| KillApps (com.tafayor.killall) | Main screen with RAM + one run button; on first use asks to enable its accessibility service, plus "display over other apps"; exception list via "+" | apptsu.com/killapps (2023 review with screenshots), Play listing text (play.google.com/store/apps/details?id=com.tafayor.killall), technewztop.com review |
| Greenify | Welcome → "Working mode" (rooted / not rooted / not sure) → one card per permission with a *Setting* button (Accessibility, Screen overlay, Usage), *Next* / *Finish* | howtogeek.com/198135, android.gadgethacks.com Greenify-without-root guide, techviral.net, toshio-web.com (step list) |
| SD Maid SE | Setup screen of cards, one per permission (Manage storage, Usage statistics, Notifications, Accessibility, Root, ADB); each card explains *why*, has one *Grant* button, turns green when granted; all optional | sdmse.darken.eu/setup |
| Hail | No wizard: README asks to choose a working mode (Shizuku / Root / Owner / Dhizuku…) | github.com/aistra0528/Hail README |
| Brevent | Three-step guide text: developer options → USB → command / brevent.sh | deepwiki.com/brevent/Brevent (setup), XDA thread 3635618 |
| App Manager | Mode chooser (no-root / ADB / root) on first launch | App Manager docs (not essential for 2.0) |

Lessons used: one permission per page (Greenify/SD Maid), say *why* in one sentence plus a short privacy line
(Play's accessibility disclosure; KillApps text), one button to *exactly* the right screen (Accessibility details →
list fallback; Usage access with `package:` URI; app notification settings; MIUI `PermissionsEditorActivity`), green
check when granted and automatic advance (SD Maid's green cards, done on resume), progress dots, Skip only on optional
pages, OEM step only on that OEM (Xiaomi), no "working mode" question at all (the source of Greenify/Hail confusion).
Android 13 restricted settings for sideloaded apps: a link to App info with the exact steps (SD Maid documents the
same).

### FrostPro 2 wizard
1. Welcome — «همهٔ برنامه‌ها را با یک لمس ببندید», *Start*.
2. Accessibility (Required) — why + disclosure, *Open Accessibility*, hint "Greyed out? App info → ⋮ → Allow restricted
   settings" (Android 13+).
3. Usage access (Recommended, Skip).
4. Notifications (Android 13+, Optional, runtime prompt, Skip).
5. Xiaomi only — "Display pop-up windows while running in the background" (+ Autostart / battery note), *Open
   permissions*, *Done*.
6. Done — *Go to Home*.
Pages already granted tick themselves (E2E `UiE2ETest.u07`). Settings → Permissions reruns it. After setup a missing
permission shows only as one compact banner with *Fix* (Home: accessibility off / stuck, Xiaomi pop-ups denied;
Cache: Usage access).

## 4. Settings navigation bug
`AppState.selectTab()` always resets the Settings sub-page to the root, whether the user switches to another tab or
re-selects Settings; system Back on a sub-page also returns to the root. E2E `UiE2ETest.u06` reproduces the report
(Settings → Appearance → change theme → Home → Settings ⇒ root).

## 5. Design
Calm, light-first Material 3: neutral surfaces with a faint tint of one accent (6 accents + wallpaper colours on
Android 12+), tonal palettes from the Material Color Utilities port, text in Material roles (AA contrast on their
surfaces), Vazirmatn, three tabs (Home, Cache, Settings), large type, 20 dp page margins, rounded groups instead of
stacked cards, no amber. Settings groups: Display (Appearance: theme / language / colour — no reset, no corners /
density / start screen), Closing apps (Never close, Close system apps too, Keep my VPN running, Auto-close after screen
off), Cache (show system apps), FrostPro (Permissions, About: version, update check, send log, source, licence).
