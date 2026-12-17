# FrostPro feature-gap research for 1.3 (baseline: v1.2.0)

_Date: 2026-12-17. Research only: nothing in the repo was changed except this new, **uncommitted** file.
Closed-source apps were studied from their public store listings, changelogs and docs only. Nothing was decompiled.
Open-source projects were read from README/source; the 28 repos cloned for earlier reports are in
`/workspace/projects/e0eae12c-2ba9-40db-b477-90abb3b0ffbb/work/src/`._

Target device for feasibility: **Xiaomi HyperOS, Android 14, Accessibility only** (no root, no Shizuku).

---

## 0. TL;DR

FrostPro 1.2.0 already matches or beats most competitors on the core loop: multi-backend freezing, verified
force-stop, Boost, Frost list, screen-off and background auto-freeze, schedules, tiles, widget, drawer, groups,
history/stats, clearing cache safely, backup, self-update and fa/en. The gaps that matter most to an Accessibility-only
HyperOS user are:

1. **Keeping the Accessibility service alive** (HyperOS turns it off, and so does any force-stop of FrostPro itself).
   No other gap costs this user as much.
2. **"Freeze & lock" instead of "freeze on screen-off".** Accessibility cannot work behind the lock screen. Every
   non-root competitor (Greenify, Hibernator, Ice Box, Hail, KillMyApps) offers a "do it, then lock" action instead.
3. **Smart targeting and proof:** which apps are unused, which have push or boot wake-ups, which came back on their
   own, and whether overnight drain improved.
4. **Small one-tap surfaces** others have: close the app on screen, boost then open a game.
5. **Safety and diagnostics:** don't automate during a call, warn when another force-stop service is on, record why
   FrostPro's own process died.

### ★ Recommended "do tonight" set (high value, feasible in a few hours, works with Accessibility only)

| # | Feature | Effort | Why tonight |
|---|---|---|---|
| T1 | **Accessibility self-heal**: one-time `WRITE_SECURE_SETTINGS` grant (via Shizuku if ever started, otherwise an ADB / Web-ADB command shown in-app), then automatic re-enable and repair of a "stuck crashed" service, plus a health check | S–M | HyperOS switching the service off is the #1 failure in competitors' issue trackers |
| T2 | **Freeze & lock / Boost & lock** (tile + shortcut + "lock when done" option) using `GLOBAL_ACTION_LOCK_SCREEN` | S | The non-root replacement for "freeze on screen-off"; one API call |
| T3 | **Close the app on screen** (QS tile + launcher shortcut) | S | Appzuku, Ice Box, Hail; reuses the foreground tracking FrostPro already has |
| T4 | **Boost & open** pinned shortcut ("game mode lite") | S | App Control game mode / Baxa shortcuts; reuses Boost and LAUNCH |
| T5 | **Don't automate during a call / VoIP** (defer the queue) | S | Opening Settings over the in-call screen is the worst possible UX; tiny code |
| T6 | **"Rarely used" suggestions** → one tap adds them to the Frost list | S | SuperFreezZ / Greenify analyzer; Usage access is already granted |
| T7 | **Wake-up insight chips** (push, boot, widget, exact alarms, sync, jobs) + a warning when adding push apps | S–M | Autostarts / Greenify; explains *why* an app wakes up; all public PackageManager APIs |
| T8 | **"Came back on its own" detector** + Top offenders in Stats | S–M | Appzuku "Top offenders", App Control; FLAG_STOPPED + usage events, no privilege |
| T9 | **Restriction helper**: open HyperOS's per-app *Battery saver* page (and AOSP App info), and FrostPro's own "Pause app activity if unused" in OEM setup | S | The only persistent background restriction an Accessibility-only user can get today, at one tap |
| T10 | **Diagnostics**: warn about other Accessibility force-stoppers that are on; show FrostPro's own **exit reasons** (`ApplicationExitInfo`) in Diagnostics and the log export | S | Pinpoints "HyperOS force-stopped FrostPro, so Accessibility went off" |
| T11 *(optional)* | **Overnight report** (battery % at screen-off vs unlock, frozen count, restarts) | S–M | Battery Guru's morning report; proves value |
| T12 *(optional, text only)* | Xiaomi **Device Owner warnings** (Dual apps / Second space block `dpm set-device-owner`; Device Owner breaks Dual apps; "USB debugging (Security settings)") | S | Prevents a known support trap |

Details for each are in §3 (T-items first).

---

## 1. What FrostPro 1.2.0 already has (baseline, from README + code)

- **Engine:** levels Force stop → Restrict background (`RUN_IN_BACKGROUND`/`RUN_ANY_IN_BACKGROUND` appops + standby
  bucket) → Suspend → Deep freeze (disable/hide). Backends: Accessibility, Shizuku and root (one shared privileged
  service), Device Owner and Dhizuku. Automatic fallback; remembers the backend and method per app; verifies every
  action; SafetyGuard (core system apps, defaults, enabled accessibility services, device admins); TargetFilter
  (overlays, static libraries); IdleMemo (skips apps whose button is greyed until they run again); VPN verdicts.
- **Accessibility engine:** labels read from Settings / SecurityCenter resources in every locale (ported from SD Maid
  SE); HyperOS "Close app" fallback; Android 15 icon+label buttons; cover overlay; speed and finish options; notification
  shade dismissed on retry. `isEnabledButNotRunning()` exists (`FrostAccessibilityService.kt:117`). With Shizuku or
  root it can already enable Accessibility and grant Usage access and restricted settings
  (`FrostServiceImpl.kt:174–190`, `Connectors.kt:120`).
- **Surfaces:** Boost (RAM before/after, skips busy foreground-service apps), Frost list, exceptions, frozen-apps drawer
  with re-freeze on leave, QS tiles (Boost, Freeze list, Auto toggle, Cache), Glance widget, launcher shortcuts
  (Boost, Freeze list, drawer, group, per-app "unfreeze & open"), notification actions, new-install prompt, opt-in
  automation intents (`BOOST`, `FREEZE_LIST`, `UNFREEZE_ALL`, `LAUNCH`, `FREEZE_GROUP`, `ADD_TO_LIST`, `FREEZE_ONE`).
- **Automation:** auto-freeze on screen-off (with delay), after X minutes in the background, skip while charging, run
  queued work on unlock. Schedules use a time plus weekdays (`Schedule` in `data/.../Stores.kt:131`), with no
  interval or event triggers.
- **Cache:** scan, Cache list, strict safeguards, a test run on one app, tile, schedule.
- **Other:** groups, history, stats, JSON backup, app lock (biometric), self-update, OEM setup (pop-ups, autostart,
  battery, lock in recents), Diagnostics/crash log, log export, theme studio, fa/en RTL.

**Absent (searched in code):** `GLOBAL_ACTION_LOCK_SCREEN`; `WRITE_SECURE_SETTINGS` self-grant or self-heal without
Shizuku; a "close current app" action; call or navigation guards (`AudioManager` mode); unused-app suggestions;
inspection of boot / push / widget receivers; restart-offender stats; the `com.miui.powerkeeper` deep link;
`ApplicationExitInfo`; Dual apps (user 999) support; interval or event triggers (Battery Saver, charger, VPN);
uninstall / Play Store links in the detail sheet; detection of other force-stop services; notification-based skipping.

---

## 2. Projects studied (47)

Licence column: what the repo's LICENSE file or store page says. "unverified" = not opened; treat as all rights
reserved until checked. **Only GPL-3.0-compatible sources (GPL-3.0, LGPL-3.0, Apache-2.0, MIT, BSD) may be adapted,
with attribution in `THIRD_PARTY_NOTICES.md`.**

### 2a. Open source

| # | Project | Link | Licence | Backends | Notable features (relevant to gaps) |
|---|---|---|---|---|---|
| 1 | Hail | https://github.com/aistra0528/Hail | GPL-3.0 | Shizuku, Sui, root, DO, Dhizuku, Island, privileged app | **Lock & Freeze**, **Deferred task**, freeze non-whitelisted, **skip notifying app**, skip foreground app, skip while charging, clipboard export/import, extract APK, uninstall, T9/fuzzy search, grayscale icons, icon packs, tag shortcuts, Xposed launch hook. Issues: Dual apps invisible (#457, #462), user 10 (#460), auto-freeze stops after first run (#452, #338), Private Space (#319) |
| 2 | SD Maid SE | https://github.com/d4rken-org/sdmaid-se | GPL-3.0 | Root, Shizuku/ADB, Accessibility | Per-ROM force-stop specs (already ported); **automatic ACS restart via `WRITE_SECURE_SETTINGS`** (docs/setup); **Shizuku grants that permission automatically** (PR #983); **on-demand ACS** so banking apps stop complaining (Discussion #2636); fallback to a privileged shell when app writes are blocked (PR #2440); AppCleaner "force-stop before clearing cache"; Advanced Protection detection |
| 3 | App Manager | https://github.com/MuntashirAkon/AppManager | GPL-3.0-or-later | Root, **built-in wireless ADB** | Freeze method stored per app; freeze/unfreeze shortcuts with "freeze when locked"; batch ops; profiles; debloater; ADB without Shizuku |
| 4 | KillMyApps | https://github.com/dedeadend/KillMyApps | GPL-3.0 | Root, Shizuku, Shizuku+ | Soft/Deep/Killer levels; include/exclude mode; hides critical apps; daily-time auto kill; **9 widget variants**; **Kill+Sleep** shortcut |
| 5 | Stop | https://github.com/burakgon/stop | GPL-3.0 | Shizuku daemon | **Per-app grace period** after leaving; swipe from Recents ends the grace; **re-kill within ~1 s** via `IUidObserver`; never acts while the app is in use (camera/file picker it opened, Android Auto, on top at lock); "Let ongoing tasks finish"; optional *Restricted* battery mode; 7-day activity overview; new-install prompt |
| 6 | Appzuku | https://github.com/northmendo/Appzuku | GPL-3.0 | Shizuku, root | **QS tile "kill the foreground app"**; periodic auto-kill; **Smart RAM threshold**; whitelist/blacklist; AppOps restriction with **repair and log**; **Kill history & Top offenders** (relaunchers, most RAM recovered). Succeeded by the paid "Process Warden" |
| 7 | shappky | https://github.com/YasserNull/shappky | GPL-3.0 | Shizuku, root | Base of Appzuku: running-app finder, one-tap kill |
| 8 | SuperFreezZ | https://gitlab.com/SuperFreezZ/SuperFreezZ | GPL-3.0-or-later | Accessibility (optional) | **Freeze only apps unused for N days**; whitelist or blacklist mode; freeze on screen-off; honest UX copy. Winding down (README) |
| 9 | Zenify | https://github.com/zamansheikh/Zenify | **no licence file** (reference only) | Shizuku, Accessibility | Greenify-style live state labels (in use / FG / working / cached / hibernated); README warns to disable other force-stop Accessibility services (**conflicts**) |
| 10 | App Control (shizuku-app-control) | https://github.com/R-Dilipkumar/shizuku-app-control | MIT | Shizuku | Tested on **HyperOS 3**; per-app real RAM (`dumpsys meminfo -S`); "Close all" via `am kill` that **reports which apps restarted**; **Keep closed until I open it** (restrict, then restore); **Game mode** + 2 tiles; notes on Xiaomi autostart |
| 11 | Thanox | https://github.com/Tornaco/Thanox | Apache-2.0 (LICENSE file) | Xposed, Shizuku (reduced) | Smart freeze, background-start blocking, clean on task removed or screen-off, operation logs |
| 12 | Canta | https://github.com/samolego/Canta | LGPL-3.0 | Shizuku | Uninstall/reinstall for the user; consumes the UAD list; presets |
| 13 | UAD-ng | https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation | GPL-3.0 | Desktop ADB | `resources/assets/uad_lists.json`: **5,399 packages** with a removal rating (Recommended 3018 / Advanced 1160 / Expert 923 / Unsafe 298), description and dependencies; 231 `com.miui`/`com.xiaomi` entries (local count) |
| 14 | Blocker | https://github.com/lihenggui/blocker | Apache-2.0 | Root, Shizuku | Component-level disable, IFW, typed hidden-API stubs |
| 15 | Shelter | https://github.com/PeterCxy/Shelter | GPL-3.0 | Work profile | Freeze on screen-off, unfreeze-and-launch shortcuts |
| 16 | Island / Insular | https://github.com/oasisfeng/island · https://gitlab.com/secure-system/Insular | Apache-2.0 | Profile/Device Owner | Freeze/suspend delegation API |
| 17 | FreezeYou | https://github.com/Playhi/FreezeYou | Apache-2.0 | Root, DO, Shizuku | **Freeze once quit** (foreground change via Accessibility), triggers, scheduled tasks |
| 18 | Inure | https://github.com/Hamza417/Inure | GPL-3.0 | Root, Shizuku | Full app manager, batch, tags, debloat |
| 19 | Dhizuku / Dhizuku-API | https://github.com/iamr0s/Dhizuku | GPL-3.0 / MIT | DO sharing | Already used by FrostPro |
| 20 | Volt | https://github.com/lebiggg/volt | GPL-3.0 | Shizuku | Hibernation levels, "nocivity" score |
| 21 | EnforceDoze | https://github.com/Akylas/EnforceDoze | GPL-3.0 | Root / ADB `DUMP` | Force deep Doze on screen-off |
| 22 | NoMoreBackground | https://github.com/adil192/no_more_background | GPL-3.0-or-later | Shizuku / desktop ADB | Bulk "Allow background usage" and "Background data" toggles. Its README documents the **manual Settings path** (App battery usage → off), which is what an Accessibility restrict level would automate |
| 23 | OnStop2FinishAndRemoveTask | https://github.com/takusan23/OnStop2FinishAndRemoveTask | Apache-2.0 | Shizuku | Removes the previous app's task the moment you switch apps |
| 24 | Force Stop Helper | https://codeberg.org/raiiware/ForceStopHelper | GPL-3.0-only | none | Running list + one-tap App info, pin apps |
| 25 | Drowser | https://gitlab.com/juanitobananas/drowser | unverified (F-Droid) | Root | Kill on screen-off; **tried and reverted an embedded wireless-ADB (kadb) force-stop** (commit log) |
| 26 | stop-apps-public | https://github.com/gogibeta/stop-apps-public | MIT (provenance tainted, see engine-research-2) | Accessibility | Turbo mode, watchdog; ideas only |
| 27 | cleanify | https://github.com/balumn/cleanify | MIT | Accessibility | Strict FLAG_STOPPED polling (counter-example on HyperOS) |
| 28 | KillApps (FOSS) | https://github.com/celeron633/KillApps | Apache-2.0 | Accessibility | Disabled button = done |
| 29 | Freezer | https://github.com/Samantha-fd/Freezer | MIT | Shizuku | Suspend with fallback |
| 30 | apps_manager_java | https://github.com/goddie9x/apps_manager_java | MIT | Root + Accessibility | Notification silencing, standby bucket |
| 31 | hyperos-accessibility-guard (NoScroll Guard) | https://github.com/ollo433/hyperos-accessibility-guard | MIT | ADB-granted dev perms | **Root-caused HyperOS 3 Accessibility deaths**; 4 failure modes ("stuck crashed" while settings look fine); **rebind cycle**; `ContentObserver` + screen-on + 15-min checks; reads `dumpsys activity exit-info` |
| 32 | hyperos-accessibility-fix | https://github.com/chkndrp/hyperos-accessibility-fix | unverified | KernelSU module | Documents that **AOSP strips an app's Accessibility grant when the app is force-stopped**; issue #1: spaces in `enabled_accessibility_services` break the list |
| 33 | PowerButtonTile | https://github.com/rascarlo/PowerButtonTile | GPL-3.0 | Accessibility | Sleep / screenshot / power dialog tiles via global actions |
| 34 | Service-Keeper | https://github.com/sklndev/Service-Keeper | unverified | Shizuku | Re-enables killed accessibility services / notification listeners |
| 35 | anubis | https://github.com/sogonov/anubis | unverified | Shizuku | **Freeze/unfreeze groups by VPN state** (local-only vs VPN-only apps) |
| 36 | ShizuGuard | https://github.com/yuhanbae/ShizuGuard | unverified | Shizuku | Clamps `RUN_IN_BACKGROUND`, `RUN_ANY_IN_BACKGROUND` and `WAKE_LOCK` |
| 37 | Forcify | https://github.com/BlazeFTL/Forcify | no licence (reference only) | Root + Accessibility | Wake-path appops (WAKE_LOCK, START_FOREGROUND, exact alarms, boot) |
| 38 | Unlock | https://github.com/teoplaydor/Unlock | unverified | Shizuku, DO | "Performance doctor": thermal, CPU caps, boot starters |
| 39 | codecodegogogo/Freeze | https://github.com/codecodegogogo/Freeze | unverified | Hail-like | Chinese Hail-style matrix |
| 40 | Andromon (Freezer part) | https://github.com/Deshan555/Andromon-android | unverified (ports SuperFreezZ GPL code) | none | Per-app modes Always / When unused / Never; "unused" = < 2 s on screen in 7 days |
| 41 | TrimGuard | https://dev.to/carlo_albertoaltafini_01/trimguard-4hp0 | unverified | Shizuku | One-tap `pm trim-caches` for all apps |

### 2b. Closed source (public descriptions and changelogs only)

| # | App | Source read | Notable features |
|---|---|---|---|
| 42 | KillApps (com.tafayor.killall) | https://play.google.com/store/apps/details?id=com.tafayor.killall | Accessibility force-stop, RAM monitor, widget, auto close. Reviews: "everything ends up in closing failure" after updates |
| 43 | Hibernator (com.tafayor.hibernator) | https://play.google.com/store/apps/details?id=com.tafayor.hibernator | Close on screen-off, **wait-screen overlay**, **turns the screen off after hibernation** (WRITE_SETTINGS), **Turbo mode** (one review: caused app-load issues on Android 14) |
| 44 | Baxa (com.tafayor.baxa) | https://play.google.com/store/apps/details?id=com.tafayor.baxa | Custom app lists, exception list, RAM monitor, **battery info** (level, temperature, voltage, health), quick shortcuts |
| 45 | Greenify | https://play.google.com/store/apps/details?id=com.oasisfeng.greenify | Non-root auto-hibernation (dims the screen and turns it off after work; device admin), account **sync control**, "Aggressive Doze" (removed), **disables its Accessibility service after hibernation when WRITE_SECURE_SETTINGS is granted via ADB** (changelog), Android 14+ Accessibility fix |
| 46 | Brevent | https://play.google.com/store/apps/details?id=me.piebridge.brevent | Standby on Back, force-stop when swiped from Recents or standby times out, **"allow sync"** (keeps apps with notifications), ADB server |
| 47 | Ice Box | https://play.google.com/store/apps/details?id=com.catchingnow.icebox + https://icebox.catchingnow.com/guide/devices/ | **Freeze All + Lock Screen** shortcut, double-tap shortcut to freeze, notification shortcut, fingerprint lock. Xiaomi guide: turn off MIUI optimization; **Device Owner can break Dual apps** |

Also read: Autostarts (https://play.google.com/store/apps/details?id=com.elsdoerfer.android.autostarts: shows receivers
for 190+ events, read-only without root) and Battery Guru (https://play.google.com/store/apps/details?id=com.paget96.batteryguru:
**morning overnight-drain report**, abnormal-drain alerts, wakelocks via ADB perms).

**Not studied (honest gaps):** Naptime and Servicely (franco.dev) Play pages return 404 and I found no current
listing. Watchdog, Aurora, Lawnchair hidden apps and Tasker plugins were not researched in depth: they are not
app-freezer engines. The Tasker point is covered by gap P2-7.

---

## 3. Prioritized gaps

Legend: **A11y** = Accessibility only on HyperOS A14 (the user's phone). ✓ feasible · ◐ partial / with caveats · ✗ no.
Effort: S ≤ 1 h · M = half a day · L = several days.

### ★ Tonight set

#### T1. Accessibility self-heal (+ optional "on-demand" mode later)
- **What:** FrostPro holds `android.permission.WRITE_SECURE_SETTINGS`, granted once. When the service is off, or is
  "stuck crashed" (enabled in settings but not bound), FrostPro re-adds its own component to
  `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`, sets `ACCESSIBILITY_ENABLED=1`, and waits for `onServiceConnected`.
- **Who has it:** SD Maid SE ("ACS: Automatic service restart"; Shizuku auto-grant in PR #983; shell fallback in
  PR #2440); Greenify (changelog); KeyMapper; hyperos-accessibility-guard (MIT); Service-Keeper.
- **Value:** Very high. HyperOS issues in SD Maid (#936, #2603, #2892), Hail and PokeClaw (#42) are all "Accessibility
  keeps turning off". AOSP also strips the grant when the app is force-stopped (hyperos-accessibility-fix README), so
  HyperOS's cleaner killing FrostPro silently breaks every automation.
- **Feasibility:** A11y ✓ (needs **one** ADB grant: PC, a second phone running https://d4rken.github.io/web-adb/, or
  LADB-style wireless debugging) · Shizuku ✓ (grant it from `FrostServiceImpl` with
  `pm grant com.milad.frostpro android.permission.WRITE_SECURE_SETTINGS`; it persists after Shizuku dies at reboot)
  · Root ✓ · DO/Dhizuku: n/a.
- **Effort:** S for the grant + repair + UI; M with the ContentObserver and the stuck-crashed logic.
- **Code refs:** SD Maid SE `app-common-automation/.../AutomationManager.kt`, `AcsActivator.kt` (GPL-3.0, adaptable
  with attribution); hyperos-accessibility-guard (MIT) for the detection design; FrostPro's own `Connectors.kt:120`
  list-merge code (reuse it locally without a shell).
- **Implementation notes:**
  - `checkSelfPermission(WRITE_SECURE_SETTINGS) == GRANTED` → enable automatic repair. The permission has the
    `development` flag, so `pm grant` works over ADB.
  - **Xiaomi:** `pm grant` / `settings put` from ADB need Developer options → **"USB debugging (Security settings)"**
    (requires a Mi account). Say so in the copy-command dialog.
  - Repair only **our own entry**. Read the colon-separated list, trim whitespace, never write spaces
    (hyperos-accessibility-fix #1), and never delete other services. The guard's "delete all" cycle is too
    destructive for a general app. Stuck-crashed variant: remove our entry → 1.5–2 s → re-add → `awaitConnected()`.
    Detect stuck-crashed as `isEnabledButNotRunning()` lasting > ~5 s after app start or unlock.
  - Triggers: app open; `USER_PRESENT` (AutomationService already listens); right before any Accessibility job in
    Backends; `BOOT_COMPLETED`; a `ContentObserver` on both secure settings.
  - Limits: when FrostPro **itself** is force-stopped, nothing runs until the next launch or boot. Keep the OEM
    steps (autostart, no restrictions, lock in recents). Android 17 **Advanced Protection** blocks it regardless
    (SD Maid docs).
  - Follow-up (M, P1): **on-demand mode** ("turn Accessibility on only while working"). Enable before a run, disable
    after. This answers banking apps that refuse to run while a third-party Accessibility service is on (SD Maid #2072,
    #2636; HSBC/Wise/GXBank FAQs; a Persian root-hiding guide lists Accessibility as a bank-app check). Trade-off: no
    foreground tracking, so re-freeze on leave, IdleMemo wake-ups and background-minutes need the service on. Make
    it opt-in with that warning.

#### T2. Freeze & lock / Boost & lock
- **What:** Run the Frost list (or Boost), then lock the screen. Exposed as a QS tile, a launcher shortcut, a widget
  button and a "Lock the phone when done" switch for manual runs.
- **Who:** Hail "Lock & Freeze"; Ice Box "Freeze All + Lock Screen"; KillMyApps "Kill+Sleep"; Greenify and Hibernator
  turn the screen off after hibernating.
- **Value:** High. Accessibility can't press buttons behind the keyguard, so "auto-freeze on screen-off" queues until
  unlock. Tapping "Freeze & lock" *instead of* the power button gives the user what they actually want.
- **Feasibility:** A11y ✓ (API 28+; `performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)` keeps fingerprint/face unlock,
  unlike `DevicePolicyManager.lockNow()`) · Shizuku/Root ✓ (`input keyevent 223` or the same a11y call) · DO ✓
  (`lockNow`, forces a strong unlock).
- **Effort:** S.
- **Code refs:** AOSP constant; PowerButtonTile (GPL-3.0) for the tile pattern.
- **Notes:** minSdk 26 → hide the option on API 26–27 unless FrostAdminReceiver is active. Lock only after the report
  is final and the a11y "finish" step (Back/Home) is done. A new `Source.TILE` run with `lockAfter=true` flows through
  WorkService.

#### T3. Close the app on screen
- **What:** A tile and shortcut that force-stop the app that was in front (the one under the shade).
- **Who:** Appzuku ("kill current foreground app" tile); Ice Box double-tap freeze.
- **Value:** Medium–high; a fast fix for a misbehaving app.
- **Feasibility:** A11y ✓ · Shizuku/Root ✓ (instant) · DO ◐ (suspend).
- **Effort:** S.
- **Notes:** Use the last non-SystemUI / non-launcher / non-IME / non-FrostPro package that FrostPro's
  `TYPE_WINDOW_STATE_CHANGED` tracking saw *before* the shade opened. Without Accessibility, fall back to
  `UsageFacts.lastResumed`. Flow: `GLOBAL_ACTION_HOME` → `engine.freeze(pkg, FORCE_STOP)`. SafetyGuard still applies;
  toast "Protected" for the launcher or dialer.

#### T4. Boost & open
- **What:** A pinned shortcut per app (games): Boost (excluding the target), then launch it.
- **Who:** App Control "Game mode" (Shizuku, automatic while the game is in front); KillMyApps markets kills for
  gaming; Baxa quick shortcuts.
- **Value:** Medium–high for gamers; a natural use of Boost.
- **Feasibility:** A11y ✓ (run *before* launching; never over a running game) · Shizuku/Root ✓ (could do it
  automatically when the game comes to the front).
- **Effort:** S.
- **Notes:** Extend the existing `LAUNCH` intent with `extra boost=true`. Use the overlay cover with progress; cap
  targets at apps used in the last few hours (the `boostRecentHours` setting); then
  `getLaunchIntentForPackage(target)`.

#### T5. Call / VoIP guard
- **What:** Never start Accessibility automation (manual runs excepted) while
  `AudioManager.mode ∈ {MODE_IN_CALL, MODE_IN_COMMUNICATION, MODE_RINGTONE}`. Keep the work queued and run it when
  the mode returns to normal. The "run on unlock" path needs this most.
- **Who:** Stop ("never in your way": in use, Android Auto, on top at lock). Brevent and Hail skip foreground and
  notifying apps.
- **Value:** High UX/safety value; Settings opening over the call screen can misfire taps.
- **Feasibility:** A11y ✓ (no permission needed for `getMode()`) · Shizuku/Root: not needed (no UI).
- **Effort:** S.
- **Notes:** API 31+ `AudioManager.addOnModeChangedListener`; on older versions poll every 30 s from AutomationService's
  existing 60 s tick. Optionally also defer while a navigation app has a foreground service (UsageFacts already knows
  the FGS set).

#### T6. "Rarely used" suggestions
- **What:** A card listing "N apps you haven't opened in 7 days", opening the existing picker preselected
  (Frost list), with a choice of 3, 7, 14 or 30 days.
- **Who:** SuperFreezZ ("freeze only apps not used for a week"), Andromon port (< 2 s on screen in 7 days), Greenify
  app analyzer, Stop's new-app decisions.
- **Value:** High for onboarding; the user doesn't know what to freeze.
- **Feasibility:** ✓ on all backends (Usage access only).
- **Effort:** S.
- **Code refs:** SuperFreezZ rule (GPL-3.0-or-later): read and re-implement; it is simple.
- **Notes:** `queryUsageStats(INTERVAL_BEST, now−30d)` → `lastTimeUsed` / `totalTimeInForeground`. Exclude apps
  installed within the window (`firstInstallTime`), protected apps, exceptions and apps already listed. Flag push apps
  (T7). Some OEMs keep usage history for only a few days, so show "based on N days of history".

#### T7. Wake-up insight chips
- **What:** In AppDetailSheet (and as tiny icons in the picker), show what can wake an app: **push** (FCM receiver
  `com.google.android.c2dm.intent.RECEIVE`), **boot** receiver, **widget** provider, **exact alarms**
  (`SCHEDULE_EXACT_ALARM`/`USE_EXACT_ALARM` requested), **sync adapter**, **JobService**, foreground-service types,
  and declared Accessibility / notification listener / IME services. When adding a push app to the Frost list, warn:
  "won't get notifications while frozen; alarms and widgets stop too (Android 15+)".
- **Who:** Autostarts (190+ events, read-only without root), Greenify's FAQ on messaging apps, Stop's FAQ, Thanox
  start rules.
- **Value:** Medium–high; explains drain and prevents "my WhatsApp stopped notifying" complaints.
- **Feasibility:** ✓ on all backends (public PackageManager; FrostPro has `QUERY_ALL_PACKAGES`).
- **Effort:** S (chips) / M (picker icons + caching).
- **Notes:** `queryBroadcastReceivers(Intent(action).setPackage(pkg), MATCH_DISABLED_COMPONENTS)` for boot and push;
  `AppWidgetManager.getInstalledProvidersForPackage(pkg, null)`; `getPackageInfo(GET_SERVICES|GET_PERMISSIONS)` and
  check `BIND_JOB_SERVICE` / `BIND_ACCESSIBILITY_SERVICE` / `BIND_NOTIFICATION_LISTENER_SERVICE`;
  `ContentResolver.getSyncAdapterTypes()`. Cache by `(pkg, longVersionCode)`. Compute off the main thread.

#### T8. "Came back on its own" detector + Top offenders
- **What:** After FrostPro force-stops an app, notice when it is running again (`FLAG_STOPPED` cleared) although the
  user did not open it (no `ACTIVITY_RESUMED` since). Count per app and show "Top offenders" in Stats, with a tip
  (Frost list / restrict / battery helper).
- **Who:** Appzuku ("which ones relaunch"), App Control ("says honestly which ones Android or the app started
  again"), Stop's activity log.
- **Value:** Medium–high; proves the real problem apps and makes Stats meaningful.
- **Feasibility:** ✓ A11y (flag + Usage access) · Shizuku ✓ (exact process list; could re-kill like Stop).
- **Effort:** S–M.
- **Notes:** Store `stoppedAt` per Done(force_stop) target in a small store. Check on AutomationService's tick, on
  app open and before Boost. Use UsageFacts.lastEvents; an FGS start (event 19) gives the "why". HyperOS caveat:
  system kills leave `FLAG_STOPPED` clear, but after **our** force-stop the flag is set, so a flip back is
  meaningful. Don't count apps whose own widget or notification the user tapped: ACTIVITY_RESUMED covers those.

#### T9. Restriction helper (HyperOS battery page + "unused apps")
- **What:** A "Battery restriction…" row in AppDetailSheet. On Xiaomi it opens the per-app **Battery saver** page
  (No restrictions / Battery saver / Restrict background activity). Elsewhere it opens App info. The OEM setup gains
  a row turning off **"Pause app activity if unused"** for FrostPro itself.
- **Who:** Stop (optional Restricted battery mode, Shizuku), NoMoreBackground (bulk, Shizuku), dontkillmyapp-style
  helpers; the Xiaomi intent is used widely (StackOverflow, FCMGuard-HyperOS, Briar).
- **Value:** High for Accessibility-only users. It is the only **persistent** background restriction they can get,
  and it survives reboots. The full Accessibility automation of it is P1-1.
- **Feasibility:** A11y ✓ (just an intent; the user taps) · Shizuku/Root: FrostPro's Restrict level already sets
  appops and the bucket.
- **Effort:** S.
- **Notes:**
  - Xiaomi: `Intent("miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY")`, then the explicit component
    `com.miui.powerkeeper/com.miui.powerkeeper.ui.HiddenAppsConfigActivity`, with extras `package_name`,
    `package_label` and `FLAG_ACTIVITY_NEW_TASK`; wrap in try/catch and fall back to
    `ACTION_APPLICATION_DETAILS_SETTINGS`. Some Android 13 MIUI builds threw `ActivityNotFound`, which is why the
    fallback is required.
  - Own app: `IntentCompat.createManageUnusedAppRestrictionsIntent(ctx, packageName)` started **for result**; status
    via `PackageManagerCompat.getUnusedAppRestrictionsStatus()`. If the system hibernates FrostPro after months
    unused, it loses Usage access and Accessibility.
  - Pitfall: on HyperOS, "Restrict background activity" for a messenger kills its push. Reuse the T7 warning.

#### T10. Diagnostics: conflicting services + own exit reasons
- **What:** (a) Warn when another force-stop/cleaner Accessibility service is enabled. Packages: Greenify
  `com.oasisfeng.greenify`, KillApps `com.tafayor.killall`, Hibernator `com.tafayor.hibernator`, Baxa
  `com.tafayor.baxa`, SD Maid SE `eu.darken.sdmse`, SD Maid legacy `eu.thedarken.sdm`, SuperFreezZ
  `superfreeze.tool.android`; plus any other enabled service that also targets Settings windows. (b) Show FrostPro's
  last 10 **process exit reasons** in Diagnostics and in the log export.
- **Who:** Zenify README (disable Greenify while using it); hyperos-accessibility-guard (exit-info is "the single most
  useful command").
- **Value:** Medium–high for support. Answers "why did automation stop?" with data: `REASON_USER_REQUESTED` = force
  stop (HyperOS cleaner) versus `REASON_LOW_MEMORY` versus a crash.
- **Feasibility:** ✓ everywhere. `ActivityManager.getHistoricalProcessExitReasons(packageName, 0, 10)` is public API
  30+ for your **own** package; on API 26–29 show nothing.
- **Effort:** S.
- **Notes:** `AccessibilityManager.getEnabledAccessibilityServiceList(FEEDBACK_ALL_MASK)`. For a force-stop exit,
  show "FrostPro was force-stopped (likely the system cleaner); Android turned its Accessibility off" with links to
  OEM setup and T1.

#### T11 (optional). Overnight report
- **What:** At `SCREEN_OFF`, store battery % (`BatteryManager.BATTERY_PROPERTY_CAPACITY`) and the time. At unlock
  after ≥ 1 h off, compute the drop and %/h. Add the number of apps frozen at screen-off and T8 restarts. Show it in
  History and optionally as a quiet notification.
- **Who:** Battery Guru (morning report, abnormal drain alert).
- **Value:** Medium; shows whether freezing helped.
- **Feasibility:** ✓ everywhere. **Effort:** S–M.
- **Notes:** Skip nights spent charging. Show a 7-night trend.

#### T12 (optional, text). Xiaomi Device Owner warnings
- **What:** In the Device Owner setup, warn that `dpm set-device-owner` fails with "already several users" while
  Dual apps or Second space (user 999) exists (Hail #380 shows the same error on ColorOS), and that after DO setup
  Xiaomi's Dual apps may stop working (Ice Box Xiaomi guide). ADB commands need "USB debugging (Security settings)".
- **Effort:** S (strings, fa + en).

### P1 — next release (high value, bigger)

| # | Feature | Who has it | Value | A11y (HyperOS) | Shizuku / Root | DO/Dhizuku | Effort |
|---|---|---|---|---|---|---|---|
| P1-1 | **Accessibility "Restrict background" level**: automate the per-app battery page (HyperOS: tap "Restrict background activity"; AOSP 14: App battery usage → Restricted / 15+: "Allow background usage" off). Undo = No restrictions / Optimized | No a11y app does it; NoMoreBackground documents the manual path; Stop/Appzuku do it with Shizuku | **Very high**: gives Accessibility users a persistent second level | ◐ feasible but needs per-ROM labels; read them from `com.miui.powerkeeper` / Settings resources the way LabelSource does (string keys **not verified**: find them on-device). Verify by re-opening the page. Pitfall: a radio list, not a button; Xiaomi may show a confirm dialog | ✓ already (appops + bucket) | ✗ | L |
| P1-2 | **Dual apps (user 999)** listing and stopping | Requested in Hail #457, #462 and Discussions | High on Xiaomi (WhatsApp/Telegram clones) | ◐ listing: try `LauncherApps.getProfiles()` + `getActivityList(null, user)`; the launcher shows clones badged, so user 999 is likely in the profile group (**verify**). Stopping: try `com.miui.securitycenter/com.miui.appmanager.ApplicationsDetailsActivity` with `package_name` + `miui.intent.extra.USER_ID=999` (the extra name appears in customiuizer notes; **unverified**) | ✓ `am force-stop --user 999 <pkg>` / `forceStopPackage(pkg, 999)`; `pm list packages --user 999` | ✗ | M |
| P1-3 | **On-demand Accessibility** (see T1) | SD Maid, Greenify | High (banking apps) | ✓ with WRITE_SECURE_SETTINGS | ✓ | — | M |
| P1-4 | **Per-app grace period** / "stop right after I leave" (0, 30 s, 1, 5, 15 min, 1 h); swipe from Recents ends the grace | Stop, FreezeYou "freeze once quit", OnStop2Finish | High | ✓ (foreground tracking exists; still queues while locked) | ✓ | ◐ | M |
| P1-5 | **Event triggers**: Battery Saver on (`ACTION_POWER_SAVE_MODE_CHANGED`), charger unplugged, battery below X %, **VPN connected/disconnected** (`ConnectivityManager` callback with `TRANSPORT_VPN`), Wi-Fi network | anubis (VPN groups), Greenify "Doze on the go" idea, Tasker | Medium–high (VPN triggers are very relevant for users in Iran) | ✓ (register in AutomationService; Accessibility still needs the screen unlocked) | ✓ | ✓ | M |
| P1-6 | **Interval schedules + RAM threshold** ("every 2 h between 08–23", "Boost when free RAM < 15 %, only at unlock") | Appzuku, KillMyApps | Medium | ◐ (interval fine; RAM-triggered Accessibility runs only at unlock or with T2) | ✓ | — | M |
| P1-7 | **Deferred one-offs**: "Unfreeze for 1 h, then refreeze", "Boost in 30 min" | Hail "Deferred task" | Medium | ✓ | ✓ | ✓ | S–M |
| P1-8 | **Safety ratings for system apps** from UAD-ng `uad_lists.json` (GPL-3.0 → compatible) | Canta, UAD-ng | Medium–high when users freeze system apps (Hail warns about bootloops) | ✓ (data only) | ✓ | ✓ | M (trim the 1.6 MB JSON to pkg → rating + short description, maybe OEM-filtered) |
| P1-9 | **Force stop + clear cache in one App info visit** | SD Maid AppCleaner "force-stop before clearing cache" | Medium (half the screen time) | ◐ combine the two a11y flows; keep the cache safeguards | ✓ trivial | — | M |
| P1-10 | **Detail-sheet actions**: Uninstall (`ACTION_DELETE`, needs `REQUEST_DELETE_PACKAGES`), Open in store (`market://details?id=`), share/extract APK | Hail, Ice Box, SD Maid AppControl | Medium | ✓ | ✓ | ✓ | S |

### P2 — later / power users

| # | Feature | Who | Notes | Effort |
|---|---|---|---|---|
| P2-1 | **Keep closed** (re-kill within ~1 s) | Stop (`IUidObserver`), App Control | Shizuku/root only: register a uid observer in FrostServiceImpl. For Accessibility the closest thing is T8 + the Restrict level | L |
| P2-2 | **Soft level "close paused apps"** (`am kill`, not force-stop) | App Control, KillMyApps Soft | Shizuku/root; keeps alarms and push working | S |
| P2-3 | Extra **wake-path appops** (`WAKE_LOCK` ignore, `START_FOREGROUND`, boot) as an "aggressive restrict" option | ShizuGuard, Forcify (concept only, no code) | Shizuku/root; must be undone exactly; risky for messengers | S–M |
| P2-4 | **Force deep Doze on screen-off** (`dumpsys deviceidle force-idle deep`) | EnforceDoze, Naptime, Greenify (removed) | Shizuku/root (or ADB-granted `DUMP`); Android may unforce on motion | S–M |
| P2-5 | **`pm trim-caches`** one-shot "free all caches" | TrimGuard, SD Maid "clean all" via ADB | Shizuku/root; complements per-app cache clearing | S |
| P2-6 | **Built-in wireless ADB backend** (no Shizuku app) | App Manager; Drowser tried kadb and reverted | Shizuku-level power from FrostPro itself; pairing UX, Android 11+, Wi-Fi only, keys storage; check kadb / libadb-android licences first | L |
| P2-7 | **Tasker/Locale plugin** (actions + "is frozen" condition) | — (Hail and FrostPro have intents) | Broadcast-intent API exists; the plugin adds UI discoverability | M |
| P2-8 | **More widgets**: 1×1 Boost, Freeze list, group, "Freeze & lock" | KillMyApps (9 variants), Ice Box | Glance | M |
| P2-9 | **Skip apps with notifications** ("allow sync") via NotificationListenerService | Hail "skip notifying app", Brevent "allow sync" | Sensitive permission; a separate opt-in; useful for Boost | M |
| P2-10 | Live state labels (In use / Working / Cached / Stopped) | Zenify, Greenify | Mostly from FLAG_STOPPED + FGS events; exact only with Shizuku | S |
| P2-11 | Battery info card (level, temperature, voltage, health) | Baxa, Battery Guru | `ACTION_BATTERY_CHANGED` sticky intent | S |
| P2-12 | Clipboard export/import of lists and groups | Hail | Text/JSON; complements backup | S |
| P2-13 | Grayscale frozen icons / icon packs in the drawer | Hail | Cosmetic | S/M |
| P2-14 | Work profile / Private Space support | Hail #319, #460 | Needs install inside the profile or Dhizuku there | L |

### Explicitly not recommended
- **Greenify-style "wake the screen to hibernate after screen-off"**: needs the keyguard dismissed, which fails with
  a PIN/biometric lock and is risky. T2 is the honest replacement.
- **Digital Wellbeing / Screen-time "0-minute app timer" as a pseudo-suspend via Accessibility**: a known Reddit
  trick. The system then suspends the app, but undoing it needs Wellbeing UI automation, and HyperOS uses its own
  Screen time app. Too brittle; not researched further.
- Copying code from unlicensed repos (Zenify, Forcify) or decompiled sources (stop-apps-public provenance).

---

## 4. Bugs and weaknesses other apps' trackers reveal (check FrostPro against them)

| # | Issue seen elsewhere | Source | FrostPro status / action |
|---|---|---|---|
| W1 | **Force-stopping an app strips its Accessibility grant** (AOSP `AccessibilityManagerService`); the HyperOS cleaner force-stopping FrostPro disables its own service | hyperos-accessibility-fix README; r/androiddev thread (2026-12) | SafetyGuard protects *other* enabled services ✓. For FrostPro itself: T1 + T10 + OEM steps |
| W2 | **"Stuck crashed" service**: settings say enabled, the service isn't bound, and the toggle may not recover it | hyperos-accessibility-guard; SD Maid #2892, #2603 (HyperOS 3) | `isEnabledButNotRunning()` exists ✓ → add the T1 remove/re-add repair |
| W3 | HyperOS 3 relabels Force stop to **"Close app"**; Traditional-Chinese MIUI uses 結束執行 | SD Maid PR #2552, #1371 | Ported in 1.1.0 ✓. Make sure LabelSource also loads zh-TW from SecurityCenter |
| W4 | **SecurityCenter updates from the app store change the UI** (cache dialog not clickable, needs a gesture) | SD Maid #1648, #1669, #1538 | Gesture fallback exists ✓. `LabelSource` caches labels **per process by locale only** (`LabelSource.kt:123–130`) → also invalidate when `com.miui.securitycenter` / `com.android.settings` is updated (`ACTION_PACKAGE_REPLACED`) |
| W5 | System apps with a **disabled "Clear data" button on HyperOS** made each app wait ~30 s until timeout | SD Maid PR #2308 | Check FrostPro's `sheetFlow`/`storageFlow`: a disabled opener should skip at once, not wait for the deadline |
| W6 | ColorOS force-stop got stuck (confirm button) | SD Maid PR #2930 | ColorOS "confirm = force-stop label" rule ported ✓; recheck against PR #2930 |
| W7 | **Auto-freeze after lock stops after the first run** because the auto-freeze FGS disappeared | Hail #452 (One UI), #338 (HyperOS) | FrostPro hosts the screen-off receiver in `AutomationService` (FGS, START_STICKY). Make sure it never stops while a trigger is on, even with nothing left to freeze. Also register `SCREEN_OFF`/`USER_PRESENT` inside the Accessibility service as a backup: HyperOS kills FGSs more often than bound a11y services |
| W8 | **Dual apps invisible** to freezers | Hail #457, #462 | FrostPro lists only user 0 → P1-2 |
| W9 | **Device Owner setup fails** with "several users" (Dual apps / Second space) and DO breaks Xiaomi Dual apps | Hail #380; Ice Box Xiaomi notes | T12 text |
| W10 | **Banking apps refuse to run** while a third-party Accessibility service is on | SD Maid #2072, #2636; bank FAQs | P1-3 on-demand mode; mention it in the Accessibility disclosure/help |
| W11 | "Everything ends up in *closing failure*" after updates | KillApps Play reviews | FrostPro's greyed-button = done rule ✓, resource labels ✓; W4 cache invalidation closes the last gap |
| W12 | **Turbo/fast mode caused app-load issues** on Android 14 | Hibernator review | Keep the "fast" speed conservative; never skip the confirm-dialog check in fast mode |
| W13 | **Shizuku binding hangs forever on HyperOS 3** | SD Maid #2603 | Make sure every Shizuku bind/transaction in `Connectors.kt` has a timeout and falls back to Accessibility |
| W14 | Android 15+: force-stop also drops **pending intents**; widgets grey out; alarms are lost | Stop README; FrostPro `android15_note` | Covered by a note ✓; T7 warnings make it per-app |
| W15 | **VPN**: force-stopping the VPN app drops the tunnel; always-on VPN restarts it; profile-based isolation doesn't hide VPN from apps | FrostPro 1.2.0 notes; anubis README | Amber note ✓; Boost deliberately includes VPN apps unless excepted, so add a one-time hint "Add your VPN to exceptions?" on the first Boost while a VPN is up |
| W16 | **Android 13+ restricted settings** for sideloaded apps; Android 17 **Advanced Protection** blocks non-a11y tools | SD Maid docs | Handled in setup ✓ |
| W17 | Xiaomi needs **"Display pop-up windows while running in background"** for a11y apps to open screens | Several HyperOS guides | OemSetup ✓ |
| W18 | **"Pause app activity if unused"** revokes permissions of rarely-opened helper apps | Android docs; Wingyy/Gardion guides | T9 adds it to OEM setup |
| W19 | Spaces or garbage in `enabled_accessibility_services` corrupt the list when apps rewrite it | hyperos-accessibility-fix #1 | Shizuku/root writers in `Connectors.kt`/`FrostServiceImpl.kt` should trim and filter empty entries (and T1 too) |

---

## 5. API / intent cheat-sheet (verified sources)

| Purpose | Call | Source |
|---|---|---|
| Lock screen (API 28+) | `performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)` (= 8) | https://developer.android.com/reference/android/accessibilityservice/AccessibilityService |
| Self-enable a11y | `Settings.Secure.putString(cr, ENABLED_ACCESSIBILITY_SERVICES, list)` + `putInt(ACCESSIBILITY_ENABLED, 1)` with `WRITE_SECURE_SETTINGS` granted via `adb shell pm grant com.milad.frostpro android.permission.WRITE_SECURE_SETTINGS` | https://sdmse.darken.eu/setup ; https://github.com/ollo433/hyperos-accessibility-guard |
| Web ADB (no PC) | https://d4rken.github.io/web-adb/ | SD Maid setup docs |
| HyperOS per-app battery page | action `miui.intent.action.HIDDEN_APPS_CONFIG_ACTIVITY` / component `com.miui.powerkeeper/.ui.HiddenAppsConfigActivity`, extras `package_name`, `package_label` | https://stackoverflow.com/questions/55322529 ; https://github.com/reedgaooo/fcmguard-hyperos/blob/main/app/src/main/java/com/reed/fcmguard/HyperOsSettings.java |
| MIUI app details | `com.miui.securitycenter/com.miui.appmanager.ApplicationsDetailsActivity`, extras `package_name`, `package_label` (+ `miui.intent.extra.USER_ID`, unverified) | https://cloud.tencent.com/developer/ask/sof/114379802 ; customiuizer-a13 notes |
| Unused-app restrictions | `IntentCompat.createManageUnusedAppRestrictionsIntent(ctx, pkg)` (for result); `Intent.ACTION_AUTO_REVOKE_PERMISSIONS` | https://developer.android.com/reference/androidx/core/content/IntentCompat |
| Own exit reasons (API 30+) | `ActivityManager.getHistoricalProcessExitReasons(packageName, 0, 10)` | Android SDK |
| Dual apps (privileged) | `am force-stop --user 999 <pkg>`; `pm list packages --user 999` | https://xdaforums.com/t/how-to-run-cloned-dual-apps-via-adb.4048275 |
| Free all caches (privileged) | `pm trim-caches <bytes>` | TrimGuard article |
| Call guard | `AudioManager.getMode()`; `addOnModeChangedListener` (31+) | Android SDK |

---

## 6. Assumptions, gaps and judgment calls

- Effort estimates assume FrostPro's current architecture (WorkService queue, Backends, AutomationService, Glance,
  Compose sheets) and the existing en/fa string workflow. Each tonight item also needs fa + en strings and, ideally,
  a screenshot test.
- **Unverified on a device:** the powerkeeper radio-button labels (P1-1), the `miui.intent.extra.USER_ID` extra and
  LauncherApps visibility of user 999 (P1-2), and whether `pm grant` works on the user's phone without "USB debugging
  (Security settings)" (T1). Test these with the user's HyperOS log before promising them.
- Licences marked "unverified" were not opened; don't adapt code from those repos until checked.
- Another agent was modifying files in this repo during the research (`app/build.gradle.kts`, `FrostUi.kt`,
  `settings.gradle.kts`, a new `e2e/` folder; uncommitted). This report did not touch them and was written against the
  committed 1.2.0 code (HEAD `5218d0a`).

---

### خلاصهٔ فارسی (مجموعهٔ پیشنهادی امشب)

۱) **خودترمیمی دسترس‌پذیری** با یک بار اعطای `WRITE_SECURE_SETTINGS` (از شیزوکو یا یک فرمان adb/وب‌ادب) و تعمیر خودکار
سرویس «کرش‌شده»؛ ۲) **فریز و قفل / بوست و قفل** با `GLOBAL_ACTION_LOCK_SCREEN`؛ ۳) کاشی **بستن برنامهٔ روی صفحه**؛
۴) میان‌بر **بوست و باز کردن** (حالت بازی)؛ ۵) **عدم اجرای خودکار هنگام تماس**؛ ۶) **پیشنهاد برنامه‌های کم‌استفاده**؛
۷) **نشان‌های بیدارشدن** (پوش، بوت، ویجت، آلارم) و هشدار هنگام افزودن پیام‌رسان‌ها؛ ۸) **تشخیص برنامه‌هایی که خودشان
برمی‌گردند** و فهرست متخلف‌ها؛ ۹) **میان‌بر صفحهٔ صرفه‌جویی باتری هایپراواس** برای هر برنامه و خاموش کردن «توقف فعالیت
در صورت عدم استفاده» برای خود FrostPro؛ ۱۰) **تشخیص سرویس‌های مزاحم و دلیل بسته‌شدن FrostPro** در عیب‌یابی؛
(اختیاری) ۱۱) گزارش مصرف شبانه و ۱۲) هشدارهای مالک دستگاه در شیائومی.
