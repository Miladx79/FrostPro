# FrostPro emulator E2E report (1.3.0, 2026-12-17)

Repo https://github.com/Miladx79/FrostPro · workflow `.github/workflows/e2e.yml` · runner script `e2e/run-e2e.sh` ·
tests `app/src/androidTest/java/com/milad/frostpro/e2e/` · dummy apps `e2e/dummy` (one tiny Java app built as 44
packages: `svc`, `cache`, `vpn`, `idle`, `bulk01…bulk40`).

## How it runs
- GitHub-hosted ubuntu runners with KVM, `reactivecircus/android-emulator-runner`, Google APIs x86_64 images, Pixel 6
  profile, **API 30 (Android 11), 34 (Android 14), 35 (Android 15)** in a matrix. Emulators only run on CI (the arm64
  sandbox has no KVM).
- The tests run inside FrostPro's own process (instrumentation); FrostPro's **real accessibility service** binds into it
  (`settings put secure enabled_accessibility_services`), UiAutomation uses `FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES`
  so it does not switch FrostPro's service off. Verification is independent of FrostPro: PackageManager `FLAG_STOPPED`,
  `dumpsys package` (`stopped=` / `suspended=`), `pidof`, `run-as du` for cache bytes, `run-as cat` for data sentinels.
- Artifacts per API: `summary.md`, per-class instrumentation output, logcat, screen recordings (`rec_*.mp4`), real
  screenshots + window dumps of every FrostPro screen (fa/en, light/dark), recorded AOSP App-info/storage screens,
  ANR / crash dropbox.
- Shizuku (RikkaApps release APK) is installed and started over adb (`libshizuku.so`) for the privileged class, which
  runs last.

## Scenarios (26 tests in 7 classes)
| Class | Tests |
|---|---|
| EngineE2ETest (7) | setup is real; force-stop one app; **Boost stops running dummies and leaves the foreground-service app alone**; Freeze list force-stops; idle apps "already stopped" / skipped as not running / killed app; VPN app stopped and VPN goes down; cancel stops the batch |
| CacheE2ETest (4) | first Accessibility clean is a **one-app test run**; after approval the rest is cleaned; **Cache list limits the automatic clean**; running app keeps its data — every step asserts the cache shrank **and `files/sentinel.txt`, `shared_prefs/sentinel.xml`, `databases/sentinel.db` survive** |
| UiE2ETest (5) | **every screen opens in fa and en, light and dark, without a crash** (window dumps + screenshots); Boost from Home; cache test-run dialog then continue; Quick Settings Boost tile; log export file |
| BulkE2ETest (1) | Boost of ~42 running apps started from the UI: no ANR / crash, main thread never blocked > 4 s, every app verified stopped |
| RecordScreensTest (1) | records AOSP App info / Storage / clear-data dialog screens as fixtures |
| Features130E2ETest (4, new in 1.3) | **Freeze & lock** stops the Freeze list then locks the screen; **Close app tile** stops the app under the shade (not FrostPro); **self-heal**: `pm grant WRITE_SECURE_SETTINGS`, service switched off → FrostPro switches it back on by itself (other services' entries kept); **Repair now** with automatic repair off (stays off until forced) |
| ShizukuE2ETest (4) | suspend + unfreeze; disable + unfreeze; clear cache keeps data; Boost uses the exact running list |

Not automated: **call guard** (no way to put the emulator in a call from inside the device without
`MODIFY_AUDIO_SETTINGS`/telephony console; skipped as allowed), root (no rooted image), Device Owner / Dhizuku,
HyperOS screens (covered by recorded-fixture JVM tests only).

## Bugs the emulator runs found (all fixed)
| # | Bug | Where | Fix |
|---|---|---|---|
| 1 | **Every Accessibility clear cache crashed**: the `(?U)` regex flag is rejected by Android's ICU engine (`CacheSafety` init) | all APIs | flag removed, guard test (`0ca07a5`) |
| 2 | **HyperOS 2 clear cache aborted every app**: the "Clear data" sheet's RadioButton rows were not recognised as the sheet | HyperOS fixtures | `CacheScreens.sheet` (`2fa1717`) |
| 3 | Dialogs drawn **inside App info's own window** were not read | AOSP 14/15 | dialog containers scanned (`2fa1717`) |
| 4 | **Shizuku (adb) clear cache silently ignored on Android 14+** (INTERNAL_DELETE_CACHE_FILES): every app waited 15 s then failed | API 34/35 | fail fast, Accessibility/root for the cache (`3cb3229`) |
| 5 | Same on **Android 11**: the shell's cache clear was accepted but freed nothing | API 30 | a Shizuku-adb clean that frees nothing is remembered per OS build and the clean is redone with Accessibility in the same run (`2413d9d`) |
| 6 | **Android 14 SPA App info scrolled past its header** (a scroll made before the page finished loading) → "force-stop button not found" | API 34 | after 3 scrolls down, scroll back up (`2413d9d`) |
| 7 | Boost treated **any app that merely declares a VpnService** as a VPN app, so its foreground service never made it "busy" (music / navigation in a security suite or ad blocker would be stopped) | all | VPN rule only while a VPN is connected (`aac18d2`) |
| 8 | Merge: the 1.3 greyed-"Clear data" skip had to be ported into the extracted `CacheScreens` reader | — | `cdfefe2` |

Test-side fixes (not app bugs): usage-event lag (waits), `am start -W` hanging forever on Android 11 for an activity
that finishes at once (whole API 30 run stalled → no `-W`, per-class `timeout`), a stale task re-created with old extras
(`--activity-clear-task`), a just-added QS tile clicked before System UI built it (click repeated), every dummy declaring
the VpnService (now only the `vpn` flavour), Android 11 greying Force stop for a killed app (the honest "was not
running" is accepted), `boostPlan()` called outside a coroutine.

## Results (final, `2ba9b38` on release-1.3 → v1.3.0)
E2E run **49957756640 ✅** (https://github.com/Miladx79/FrostPro/actions/runs/49957756640), Build 49957772338 ✅,
Screenshots 49957775127 ✅.

| API | Engine (7) | Cache (4) | UI (5) | Bulk (1) | Record (1) | Features 1.3 (4) | Shizuku (4) | Total |
|---|---|---|---|---|---|---|---|---|
| 30 (Android 11) | 7 ✅ | 4 ✅ | 5 ✅ | 1 ✅ | 1 ✅ | 4 ✅ | 4 ✅ | **26/26** |
| 34 (Android 14) | 7 ✅ | 4 ✅ | 5 ✅ | 1 ✅ | 1 ✅ | 4 ✅ | 4 ✅ | **26/26** |
| 35 (Android 15) | 7 ✅ | 4 ✅ | 5 ✅ | 1 ✅ | 1 ✅ | 4 ✅ | 4 ✅ | **26/26** |

78/78 emulator tests, nothing skipped or marked flaky. The critical scenario (Accessibility clear cache never touching
`files/`, `shared_prefs/`, `databases/` sentinels) passed in all four Cache tests, UiE2ETest.u03 and ShizukuE2ETest.t03
on every API. Engine unit tests: 92/92 (Build job). Not automated: call guard, root, Device Owner / Dhizuku, real
HyperOS screens (recorded fixtures only).

## Observations (not failures)
- Without Shizuku/root, Boost's own target list comes from Usage access ("not stopped and used recently"); right after
  42 apps were launched in a burst it found 17–26 of them (usage stats lag on Android 14+). The bulk test therefore
  measures the run itself (every started app, as confirmed in the dialog). With Shizuku the exact running list is used
  and was complete.
- Bulk Boost of 42 apps through Accessibility: ~217 s on API 34, max main-thread gap 1.5 s, no ANR.
- Self-heal re-enabled the service ~3 s after it was switched off (the ContentObserver debounce).

## Final-round log (worker 3, 2026-12-17)
- Run 49951181650 on `29c1e66`: API 35 25/26 (UiE2ETest.u03 FAIL "test run cleaned the wrong app"); API 30 25/26
  (EngineE2ETest.t02 FAIL: the dummy's foreground-service usage event arrived *after* the plan, between `diag` and the
  assert). Both test-side races, not app bugs:
  - u03: `launch(finish=true)` waited for the pid + 700 ms, but a 9 MB fill + fsync took ~5 s on API 35 (logcat: the
    small app never reached "ready" before the clean started). Fix: the dummy writes a per-launch nonce to
    `files/ready.txt` after setup; `E2E.launch` waits for it (≤45 s).
  - t02: wait (≤12 s) for the FGS usage event before planning, plan again if it lands after; the requirement asserted
    is "the FGS app is not a Boost target and is not stopped" (listed as busy once its launch event is also reported).
- Run 49954329993 on `69ddcdf`: API 30 25/26 — u03 and t02 now pass; BulkE2ETest FAIL "main thread blocked for
  5162 ms". Logcat: `Long monitor contention with owner UiAutomation (13045) at AccessibilityCache.onAccessibilityEvent
  … for 4.986s` on FrostPro's main thread, i.e. the test's own UiAutomation (same process, shared AccessibilityCache
  lock) held the lock. Harness artifact, impossible in the shipped app (no UiAutomation). The rest of the run had
  Davey/skipped-frame noise of ~1 s on the slow API 30 emulator. Fix (test): such UiAutomation lock waits, read from
  ART's contention log, are subtracted from the measured gap; the 4 s limit is unchanged.
- Run 49957756640 on `2ba9b38`: **26/26 on API 30, 34 and 35**. API 30 bulk: 42 apps in 129 s, raw max main-thread gap
  5131 ms of which 5000 ms was the UiAutomation lock wait (again at the very end of the run, when FrostPro's window came
  back: the 5 s is the accessibility interaction timeout of UiAutomation's in-process query of FrostPro's own window
  while the main thread waits for the cache lock — impossible without in-process UiAutomation); FrostPro's own
  blocking < 4 s.
- Also on `69ddcdf`: API 34 26/26 and API 35 26/26.
