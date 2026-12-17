# Screen fixtures for the clear-cache screen readers (`CacheScreens`)

Window dumps in **uiautomator XML** (`adb shell uiautomator dump` / `UiDevice.dumpWindowHierarchy`). Every direct
`<node>` child of `<hierarchy>` is one window; its window id is its index unless the node has a `window-id` attribute.
Attributes read: `text`, `content-desc`, `resource-id`, `class`, `package`, `clickable`, `enabled`, `scrollable`,
`visible-to-user` (default true), `bounds`.

| file | source |
|---|---|
| `hyperos2_clear_data_dialog.xml` | **Recorded**: node crawl of HyperOS 2.0.1 (Xiaomi 12, Android 15, `com.miui.securitycenter`) posted in SD Maid SE issue #1648 (https://github.com/d4rken-org/sdmaid-se/issues/1648). Bounds added (the crawl has none). |
| `hyperos2_app_info.xml` | Reconstructed from SD Maid SE's HyperOS spec (bottom bar: Force stop / Uninstall / Clear data in `com.miui.securitycenter`) and the user's HyperOS 2 phone (Android 14, redwood). Not a device recording. |
| `hyperos2_clear_cache_confirm.xml` | Reconstructed: MIUI strings `app_manager_dlg_clear_cache_title` = "Clear cache?", `app_manager_dlg_ok` / `app_manager_dlg_cancel` (Xiaomi.eu XML compare), MIUIX AlertDialog ids from the #1648 crawl. |
| `hyperos2_delete_all_data_confirm.xml` | Reconstructed: `app_manager_clear_data_dlg_title` "Delete all data?" + `app_manager_clear_data_dlg_message` (mentions cache too). |
| `hyperos2_only_all_data_dialog.xml` | #1648 dialog without the "Clear cache" row (an app without cache). |
| `hyperos2_dialog_in_app_window.xml` | Variant: the same MIUIX dialog drawn inside App info's own window. |
| `aosp34_*.xml` | AOSP Settings, Android 14 emulator (google_apis). Recorded by `RecordScreensTest` in the E2E workflow when available, otherwise reconstructed from AOSP layouts. |
| `hyperos2_fa_*.xml` | 1.3.1, **reconstructed** Persian variants of the HyperOS 2 fixtures (system locale fa, as on the user's redwood): half-space (ZWNJ) and Arabic ك / ي spellings, «حافظهٔ» with hamza, the menu label only in `content-desc` (`_desc`), a sheet with «مدیریت فضا» instead of the cache row, and an «اطلاعات» (data) wording. Not device recordings. |
