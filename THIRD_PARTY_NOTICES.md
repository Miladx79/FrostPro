# Third-party notices

FrostPro is © 2026 Miladx79 and is licensed under the **GNU General Public License v3.0 or later** ([LICENSE](LICENSE)).

## Adapted source code

| Source | Licence | What FrostPro adapts | Where in FrostPro |
|---|---|---|---|
| [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) © darken (d4rken-org) and contributors | GPL-3.0 | `app-tool-appcontrol/.../automation/specs/{aosp,miui,hyperos,coloros}/*Specs.kt`, `*Labels.kt`: resource keys `force_stop`, `menu_item_force_stop` (SecurityCenter), `oplus_force_stop`, `force_stop_dlg_title`, `okay`/`dlg_ok`, `cancel`/`dlg_cancel`, the HyperOS 3 fallbacks "Close app" / «Закрыть», and the rule "a disabled Force-stop button = already stopped". `app-common-automation/.../stepper/Stepper.kt`, `StepperExtensions.kt`, `specs/SpecGeneratorExtensions.kt`: step machine (launch → window check → node action with recovery → confirm), busy "…" node wait, dismissing the notification shade on a retry, launcher-activity label in the identity check, refusing gesture taps outside the window. | `engine/.../a11y/FrostAccessibilityService.kt` (`stopOnce`, `press`, `insideWindow`, `scan`), `engine/.../a11y/StopVerdict.kt`, `engine/.../a11y/LabelSource.kt`, `engine/.../AppInspector.kt` (`labelVariants`) |
| [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (1.2.0, AppCleaner) | GPL-3.0 | `app-tool-appcleaner/.../automation/specs/hyperos/HyperOsSpecs.kt`, `HyperOsLabels.kt`, `aosp/AOSPSpecs.kt`, `AOSPLabels14Plus.kt`, `AOSPLabels29Plus.kt`: the clear-cache flows (HyperOS / MIUI Security app: "Clear data" menu → sheet → "Clear cache" → confirm `android:id/button1` in a dialog recognised by `alertTitle` / `action_sheet_*` ids; HyperOS 2 vs 3 "Clear all data" behaviour; AOSP: "Storage & cache" → "Clear cache"), the resource keys `clear_cache_btn_text`, `storage_settings_for_app`, `storage_use`, `app_manager_clear_cache`, `app_manager_dlg_clear_cache_title`, `app_manager_menu_clear_data`, `app_manager_clear_all_data`, `app_manager_manage_space`, and part of the built-in multilingual label lists. FrostPro's safety classifier and its tests are its own. | `engine/.../cache/CacheSafety.kt`, `engine/.../a11y/FrostAccessibilityService.kt` (`clearCaches`, `sheetFlow`, `storageFlow`, `confirmCache`), `engine/.../a11y/LabelSource.kt` (`cache`) |
| [App Manager](https://github.com/MuntashirAkon/AppManager) © Muntashir Al-Islam | GPL-3.0-or-later | Idea of excluding resource overlays / static shared libraries (`ApplicationInfoCompat`); re-implemented with public APIs. | `engine/.../TargetFilter.kt` |
| [AOSP Settings](https://android.googlesource.com/platform/packages/apps/Settings/) `AppButtonsPreferenceController` © The Android Open Source Project | Apache-2.0 | Documented behaviour only: the Force-stop button is enabled iff `FLAG_STOPPED` is clear (or a restart-query receiver answers). | Rationale in `StopVerdict.kt` |
| [Material Color Utilities](https://github.com/material-foundation/material-color-utilities) © Google LLC | Apache-2.0 | HCT / CAM16 / TonalPalette (headers kept). | `core-ui/.../ui/color` |

Projects studied for 1.1.0 but **not** copied: Hail (GPL-3.0), KillMyApps (GPL-3.0), stop-apps-public (MIT, but derived from a decompiled closed app, so nothing was taken), cleanify (MIT), KillApps FOSS by celeron633 (Apache-2.0), Stop by burakgon (GPL-3.0), Thanox (Apache-2.0), Blocker (Apache-2.0), FreezeYou (Apache-2.0), Inure (GPL-3.0), Freezer by Samantha-fd (MIT), Volt (GPL-3.0), Forcify (no licence). See `research/engine-research-2.md` in the project notes.

## Libraries

| Library | Licence |
|---|---|
| Shizuku-API (`dev.rikka.shizuku:api`, `provider`) © RikkaApps | MIT |
| Dhizuku-API © iamr0s | MIT |
| libsu © John Wu | Apache-2.0 |
| AndroidHiddenApiBypass © LSPosed | Apache-2.0 |
| Haze © Chris Banes | Apache-2.0 |
| AndroidX, Jetpack Compose, Material 3, Glance, WorkManager © Google LLC; Kotlin, kotlinx.coroutines © JetBrains | Apache-2.0 |
| Material Symbols © Google LLC | Apache-2.0 |
| Vazirmatn font © Saber Rastikerdar and contributors | SIL OFL 1.1 (`Vazirmatn-OFL.txt`) |

MIT and Apache-2.0 components keep their own notices. They are compatible with GPL-3.0.
