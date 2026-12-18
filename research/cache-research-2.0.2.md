# HyperOS "Clear data" sheet → "Clear cache?" dialog — how accessibility cleaners do it (2026-12-19)

Question for 2.0.2: how do other accessibility cache cleaners handle the HyperOS (OS1/OS2, Android 14+) flow
App info → **Clear data** → bottom sheet (*Clear all data* / *Clear cache* / *Cancel*) → dialog **"Clear cache?"**
(*Cancel* / *OK*), and what do they wait for, what do they click, with which timings?

## SD Maid SE (GPL-3.0, d4rken-org) — the reference implementation
Source: `app-tool-appcleaner/src/main/java/eu/darken/sdmse/appcleaner/core/automation/specs/hyperos/HyperOsSpecs.kt`
(main @ `ce74793`, 2026-08-06), stepper `app-common-automation/.../automation/core/common/stepper/{Stepper,StepperExtensions}.kt`.
https://github.com/d4rken-org/sdmaid-se/blob/main/app-tool-appcleaner/src/main/java/eu/darken/sdmse/appcleaner/core/automation/specs/hyperos/HyperOsSpecs.kt

1. **Sheet detection.** Window root must belong to `com.miui.securitycenter` and contain a node whose id contains
   `id/alertTitle`, `id/action_sheet_root_view` or `id/action_sheet_content` (`ALERT_WINDOW_IDS`).
2. **Settle wait** (comment: "make sure the BottomSheetDialog animation is settled"): on every accessibility event, find
   the single node whose text matches a *Clear cache* label, take its screen bounds, `distinctUntilChanged()`, then
   `debounce(500 ms)` (**100 ms when animations are disabled**), cap **3 s**. Not found within 3 s → "App has no cache,
   skipping" (treated as success).
3. **Row press.** Comment in the source: *"First it was a clickable TextView, then an unclickable RadioButton, now it is
   usually an unclickable TextView, wtf Xiaomi."* → if the row node is **not clickable: a tap gesture at the centre of
   its bounds** (`clickGesture`, stroke length `ViewConfiguration.getTapTimeout()` ≈ 100 ms, refused when the bounds
   are empty or the point is outside the window root); if clickable: `clickNormal` (ACTION_CLICK on the node / its
   clickable parent). **No reaction check after the press** — the plan just moves to the next step.
4. **Confirm step** ("Clear cache? → Cancel / Ok"): window check = root pkg is `com.miui.securitycenter` **and** a node
   with one of the `ALERT_WINDOW_IDS` whose text matches the dialog titles (also with "?" removed / added) or *ends with*
   a clear-cache label (+ "?"). The comment says why the match is restricted to alert ids: *"Otherwise it could detect the
   clear cache button as match"* — the same title/row confusion that broke FrostPro 2.0.1, solved there by only looking
   at title-id nodes.
5. **OK press:** the node that `isClickyButton()` **and whose id is exactly `android:id/button1`** (`button2` in dry-run)
   → `clickNormal` (ACTION_CLICK). No position logic, no text matching for the button.
6. **Timing / retries** (`Stepper.process`): each step retried in attempts of ≤ 15 s (`ATTEMPT_TIMEOUT`), 300 ms between
   failed attempts, the node action itself polled every 100 ms until it succeeds; from the 2nd retry it dismisses the
   notification shade (API 31+) / sends `ACTION_CLOSE_SYSTEM_DIALOGS`. Screen off → abort.
7. MIUI (pre-HyperOS, `specs/miui/MIUISpecs.kt`) uses the same pattern: clear-data button → sheet → cache row → button1.

## Other accessibility cleaners
- Closed-source Play-store "1-tap cache cleaner" apps cannot be inspected; no other maintained open-source accessibility
  cleaner with a HyperOS 2 spec was found in this short pass. SD Maid SE is the maintained reference (not verified:
  how other apps time the dialog).

## What FrostPro 2.0.2 takes from this (with attribution in `SheetSession.kt`)
| Point | SD Maid SE | FrostPro 2.0.2 |
|---|---|---|
| sheet settle | bounds unchanged, 500 ms debounce, 3 s cap | bounds unchanged 400 ms, cap 2.5 s (unchanged from 2.0.1) |
| row press | gesture at centre if unclickable, else ACTION_CLICK | ACTION_CLICK if clickable → safe clickable ancestor → gesture at centre (centre must lie outside every data-labelled node) |
| reaction check | none | yes, but a **cache-titled dialog counts as the reaction** (2.0.1 bug: it counted as the sheet) |
| title vs row | only nodes with alert ids are title candidates | a node with `id/alertTitle` is never a sheet row, and a text ending in "?" / «؟» is never a press target |
| confirm | `android:id/button1`, ACTION_CLICK | framework/MIUIX `button1` id, or the dialog's own `…:id/button1` **only inside a cache-titled dialog and only with an exact confirm word**, or an exact confirm word; ACTION_CLICK; only when visible (not `[h]` / sliding) and bounds unchanged 200 ms |
| data dialogs | n/a (never reached) | a stable (≥ 250 ms) data/"all" dialog that can confirm is cancelled at once; the fading sheet is not one |

Sources opened: HyperOsSpecs.kt, MIUISpecs.kt, Stepper.kt, StepperExtensions.kt (raw.githubusercontent.com, main).
