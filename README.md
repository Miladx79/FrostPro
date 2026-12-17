<div align="center">

# ❄️ FrostPro

**A beautiful, modern app freezer & force-stopper for Android — no root required.**

Material 3 Expressive · Jetpack Compose · English & فارسی · Android 8 → 17

[English](#english) · [فارسی](#فارسی)

</div>

---

## English

FrostPro stops the apps that drain your battery and memory, and keeps the apps you rarely use **frozen** until you
need them. It works on any phone: through **Accessibility** (no root, no PC), **Shizuku**, **root**, **Device Owner**
or **Dhizuku** — and it picks the best one automatically.

### Screenshots

<p align="center">
<img src="docs/screenshots/en_home_light.png" width="200" alt="en_home_light"> <img src="docs/screenshots/en_apps_light.png" width="200" alt="en_apps_light"> <img src="docs/screenshots/en_frozen_dark.png" width="200" alt="en_frozen_dark"> <img src="docs/screenshots/en_settings_appearance_dark.png" width="200" alt="en_settings_appearance_dark">
</p>
<p align="center">
<img src="docs/screenshots/en_home_dark_firouzeh.png" width="200" alt="en_home_dark_firouzeh"> <img src="docs/screenshots/en_backends_light.png" width="200" alt="en_backends_light"> <img src="docs/screenshots/en_setup_a11y_light.png" width="200" alt="en_setup_a11y_light"> <img src="docs/screenshots/en_onboarding_light.png" width="200" alt="en_onboarding_light">
<img src="docs/screenshots/en_cache_light.png" width="200" alt="en_cache_light"> <img src="docs/screenshots/en_cache_dark.png" width="200" alt="en_cache_dark"> <img src="docs/screenshots/en_cache_list_light.png" width="200" alt="en_cache_list_light"> <img src="docs/screenshots/en_cache_trial_light.png" width="200" alt="en_cache_trial_light">
</p>

<sub>Rendered from the real Compose UI by the <code>Screenshots</code> workflow (Robolectric + Roborazzi). Palettes shown: Yakh (default) and Firouzeh.</sub>

### Download

Grab `FrostPro-vX.Y.Z.apk` from the [Releases](https://github.com/Miladx79/FrostPro/releases) page (the `-debug` APK is for bug reports). Android 8.0+.

> **Since v1.0.2 the app id is `com.milad.frostpro`** (was `com.miladx79.frostpro`). Android treats it as a new app:
> uninstall the old FrostPro first, then install 1.0.2 and set up Accessibility / Shizuku again. Later versions update
> in place.

### Features

**Freezing**
- Four freeze levels: **Force stop** → **Restrict background** → **Suspend** → **Deep freeze** (disable or hide)
- Multi-backend engine with **automatic fallback** (deepest level first, then the next method / next level)
- Remembers **which backend and method froze each app** and always unfreezes the same way
- Every action is **verified** against Android's own flags (stopped / suspended / disabled / hidden)
- Per-app level override, per-group level, one-off "freeze with a level…"
- **Safety guard**: system core, privilege tools and today's defaults (launcher, keyboard, dialer, SMS, enabled
  accessibility services, device admins) are never frozen; WebView / Play services can only be force-stopped

**Clear cache (1.2.0)**
- Scans every app's cache (Usage access), shows the **reclaimable** total, sort by size / name, search, user / system
  filter, Select all / Deselect all / Invert, per-app **exclusions**, last-cleaned time and history
- **Shizuku / root**: instant, no screen (`IPackageManager.deleteApplicationCacheFilesAsUser`, root falls back to
  emptying only the app's `cache` / `code_cache` folders). **Accessibility**: App info → Storage → **Clear cache**
  (HyperOS: Clear data menu → **Clear cache** row → confirm). Never `pm clear`, never "Clear data / storage"
- **Cache list** («فهرست کش»): pick the apps once (picker with search, user / all filter, Select all / Deselect all /
  Invert and each app's cache size); Clean, the Quick Settings tile and schedules then clean only that list. One-off
  picks on the scan screen still work
- **Safeguards** (unit-tested): only a button / row whose text is *exactly* "Clear cache" in the phone's language is
  ever pressed; any dialog that mentions data, storage or "all" is cancelled and that app is skipped; HyperOS: if the
  "Clear data" menu shows no separate "Clear cache" row, FrostPro goes Back and presses nothing; two safety stops end
  the run; the **first Accessibility clean is a test run on one app** whose result you check before the rest; every
  app is verified by re-reading its cache size
- Home tile, Quick Settings tile, daily / weekly schedule (waits for unlock with Accessibility)

**New in 1.3.1 (from a real HyperOS 2 log)**
- **Keep my VPN running** (on by default): Boost never stops the app whose VPN is connected; Play Store, Play services,
  Xiaomi push and WebView are never Boost targets; one-tap "never touch your messengers" suggestion in Exceptions
- HyperOS clear cache: Persian labels in every spelling (half-space, «حافظهٔ», Arabic ي/ك), gesture taps no longer
  land on FrostPro's cover, "Manage space" apps skipped with a reason, the test run picks an ordinary app; a compact
  screen dump (digits masked) goes into the log when a step fails
- One notice instead of a note on every row when the chosen level needs Shizuku / root; Diagnostics explains
  "SwipeUpClean" (closed from Recents) with a lock-in-Recents / Autostart guide; interrupted runs are reported

**New in 1.3.0 (Accessibility-only friendly)**
- **Keep Accessibility on**: grant `WRITE_SECURE_SETTINGS` once (`adb shell pm grant com.milad.frostpro android.permission.WRITE_SECURE_SETTINGS`,
  or one tap with Shizuku) and FrostPro switches its own service back on when HyperOS turns it off, and repairs it when it is
  "stuck" (on in Settings but not running). Only FrostPro's own entry is ever touched. Xiaomi also needs
  "USB debugging (Security settings)" for the grant.
- **Freeze & lock / Boost & lock**: Quick Settings tiles, launcher shortcuts and a "lock when done" option
  (`GLOBAL_ACTION_LOCK_SCREEN`, fingerprint / face unlock keep working) — the honest replacement for "freeze on screen off".
- **Close app** tile (the app under the shade) and **Close last app** shortcut; **Boost & open** pinned shortcut for games.
- **Call guard**: never drives Settings during a phone or VoIP call; queued apps run when the call ends.
- **Rarely used apps**: apps not opened in 3 / 7 / 14 / 30 days, one tap onto the Freeze list.
- **Wake-up chips** (push, boot, widget, exact alarms, sync, jobs, foreground service) and a warning before freezing
  messengers; **"Came back on their own"** offenders in Statistics.
- **Battery restriction** shortcut (HyperOS per-app battery saver page) and a setup step for "Pause app activity if unused".
- **Diagnostics**: other force-stop accessibility services that are on, and why FrostPro's own process last ended.

**One-tap & surfaces**
- **Boost**: force-stop every running app (except exceptions) with **RAM before / after**
- **Frost list** (your auto-freeze list) and **exceptions** (never touched)
- **Frozen-apps drawer**: a mini launcher — tap to unfreeze & open, **re-frozen when you leave**
- Quick Settings tiles: **Boost**, **Freeze list**, **Auto-freeze toggle**
- Home-screen **widget** (Glance): frozen count, free RAM, Boost / Freeze buttons
- Launcher shortcuts (Boost, Freeze list, Frozen drawer, per-group) and pinned per-app **"unfreeze & open"** icons
- Notification actions (Boost / Freeze list), new-app prompt ("freeze it now?")
- Automation **API** for Tasker / MacroDroid (opt-in)

**Automation**
- Auto-freeze **when the screen turns off** (with delay, cancelled if you come back)
- Auto-freeze Frost-list apps **after X minutes in the background**
- **Schedules** (time + weekdays; freeze / unfreeze / boost; Frost list, running apps or a group)
- Skip while charging, skip the app on screen, finish queued accessibility work **on unlock**

**Organisation & data**
- Search, filters (user / system / running / frozen / Frost list / exceptions), sort (name, RAM, last used, install,
  update, size), list or grid, **multi-select batch** actions
- **Groups / tags** with colour, level and launcher shortcut
- **History log**, **statistics** (freezes, boosts, RAM freed, by method, top apps)
- **Backup & restore** of settings, lists, groups, schedules and frozen state (JSON)
- Self-update check from **GitHub Releases** (signature-verified before install)

**Design**
- Material 3 Expressive, springy motion, haptics, empty states, floating blurred pill navigation
- Theme studio: brand palette + 20 seed presets, **wallpaper colours**, light / dark / **pure black**, contrast
  levels (follows Android 14's contrast setting), animated theme changes, Vazirmatn or phone font, text size,
  corners & spacing
- Soft **snowfall backdrop**, adaptive vector icon with themed (monochrome) layer
- Full **English + Persian** with proper **RTL** (Persian is used automatically when the phone is in Persian)

### Freeze methods (backends)

| Method | Setup | Force stop | Restrict bg | Suspend | Disable | Hide |
|---|---|:-:|:-:|:-:|:-:|:-:|
| **Accessibility** | Turn on the service (Android 13+: "Allow restricted settings" first) | ✓ | | | | |
| **Shizuku** | Start Shizuku (wireless debugging, no PC on Android 11+) | ✓ | ✓ | ✓ | ✓ | root mode |
| **Root** | Magisk / KernelSU / APatch | ✓ | ✓ | ✓ | ✓ | ✓ |
| **Device Owner** | `adb shell dpm set-device-owner com.milad.frostpro/com.milad.frostpro.engine.owner.FrostAdminReceiver` | | | ✓ | | ✓ |
| **Dhizuku** | Install Dhizuku and allow FrostPro | | | ✓ | | ✓ |

- **Accessibility** opens each app's *App info* page and presses **Force stop → OK** for you. Button labels are read
  from the phone's own Settings app in every enabled language (plus a built-in multilingual list), so it works on
  AOSP, Pixel, Samsung One UI, Xiaomi MIUI/HyperOS, ColorOS/OxygenOS and others; Android 15+ "icon + label" buttons
  are handled; a cover screen hides the flashing pages; System UI, the launcher, the keyboard and FrostPro itself are
  never touched. The success of every stop is checked with Android's `FLAG_STOPPED`.
- **Shizuku and root share one implementation**: FrostPro runs its own small service in a privileged process (a
  Shizuku *UserService* or a libsu *RootService*) that calls Android's activity / package services directly, falling
  back to the equivalent `am` / `pm` / `cmd` verb. No deprecated `Shizuku.newProcess`, no shell per app.
- **Device Owner / Dhizuku** use `DevicePolicyManager.setPackagesSuspended / setApplicationHidden`.

### Build

Requirements: JDK 17, Android SDK with platform `android-37.2` and build-tools 36/37.

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug
./gradlew :app:assembleRelease      # app/build/outputs/apk/release
```

Stack: AGP 9.5.3 · Gradle 9.9.3 · Kotlin 2.4.21 · Compose BOM 2026.12.00 (Material 3 1.5 Expressive) · minSdk 26 ·
targetSdk 35. Modules: `:app` (UI, services, tiles, widget), `:engine` (freeze engine + backends), `:data` (settings
& stores), `:core-ui` (theme system & shared components).

**Release signing** (first match wins): env vars `FP_KEYSTORE_PATH`, `FP_KEYSTORE_PASSWORD`, `FP_KEY_ALIAS`,
`FP_KEY_PASSWORD` → `keystore/release.properties` (never committed) → falls back to the debug key with a warning.

**CI** (`.github/workflows/build.yml`) builds debug + release APKs on every push and attaches them to a GitHub Release
for tags `v*`. Add these repository secrets to sign releases: `FP_KEYSTORE_B64` (base64 of the .jks/.p12),
`FP_KEYSTORE_PASSWORD`, `FP_KEY_ALIAS`, `FP_KEY_PASSWORD`.

### Privacy

No analytics, no ads, no tracking. The only network request is the optional GitHub release check. The
Accessibility service is used only for the narrow purpose described above and in the in-app disclosure. The optional
`WRITE_SECURE_SETTINGS` grant (1.3.0) is used only to put FrostPro's own entry back into the enabled accessibility services.

### Licence

FrostPro is free software: you can redistribute it and/or modify it under the terms of the **GNU General Public
License, version 3 or (at your option) any later version** — see [LICENSE](LICENSE). Copyright © 2026 Miladx79.

Since 1.1.0 the accessibility force-stop engine adapts code and per-ROM data from
[SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (GPL-3.0, © darken / d4rken-org), which is why FrostPro is GPL.
Every adapted source and every library with its licence is listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
(and [NOTICE](NOTICE)). No code from closed-source apps (KillApps, Greenify, Ice Box…) is used.

---

<div dir="rtl">

## فارسی

**فراست‌پرو** یک فریزکننده و متوقف‌کنندهٔ برنامهٔ زیبا و مدرن برای اندروید است. برنامه‌هایی را که باتری و حافظه را
می‌بلعند متوقف می‌کند و برنامه‌هایی را که کم استفاده می‌کنید تا وقت نیاز **فریز** نگه می‌دارد. روی هر گوشی‌ای کار
می‌کند: با **دسترس‌پذیری** (بدون روت و بدون کامپیوتر)، **شیزوکو**، **روت**، **مالک دستگاه** یا **دیزوکو** — و بهترین
روش را خودش انتخاب می‌کند.

### تصاویر

<p align="center">
<img src="docs/screenshots/fa_home_light.png" width="200" alt="fa_home_light"> <img src="docs/screenshots/fa_apps_dark.png" width="200" alt="fa_apps_dark"> <img src="docs/screenshots/fa_settings_light.png" width="200" alt="fa_settings_light"> <img src="docs/screenshots/fa_onboarding_light.png" width="200" alt="fa_onboarding_light">
</p>
<p align="center">
<img src="docs/screenshots/fa_home_dark_firouzeh.png" width="200" alt="fa_home_dark_firouzeh"> <img src="docs/screenshots/fa_backends_light.png" width="200" alt="fa_backends_light"> <img src="docs/screenshots/fa_frozen_light.png" width="200" alt="fa_frozen_light"> <img src="docs/screenshots/fa_setup_a11y_light.png" width="200" alt="fa_setup_a11y_light">
<img src="docs/screenshots/fa_cache_light.png" width="200" alt="fa_cache_light"> <img src="docs/screenshots/fa_cache_dark.png" width="200" alt="fa_cache_dark"> <img src="docs/screenshots/fa_cache_list_dark.png" width="200" alt="fa_cache_list_dark"> <img src="docs/screenshots/fa_cache_trial_light.png" width="200" alt="fa_cache_trial_light">
</p>

### دانلود

فایل `FrostPro-vX.Y.Z.apk` را از صفحهٔ [Releases](https://github.com/Miladx79/FrostPro/releases) بگیرید (نسخهٔ `-debug` برای گزارش اشکال است). اندروید ۸ به بالا.

> **از نسخهٔ ۱٫۰٫۲ شناسهٔ برنامه `com.milad.frostpro` است** (قبلاً `com.miladx79.frostpro`). اندروید آن را برنامهٔ جدیدی
> می‌شناسد: اول FrostPro قدیمی را حذف کنید، بعد ۱٫۰٫۲ را نصب کنید و دسترس‌پذیری / Shizuku را دوباره راه بیندازید.
> نسخه‌های بعدی روی همین نصب به‌روز می‌شوند.

### امکانات

- چهار سطح فریز: **توقف اجباری** ← **محدودیت پس‌زمینه** ← **تعلیق** ← **فریز عمیق** (غیرفعال‌سازی یا پنهان‌سازی)
- موتور چندروشی با **جایگزینی خودکار** و ثبت روش و سطحی که هر برنامه با آن فریز شده (آزادسازی همیشه با همان روش)
- **بررسی نتیجه** با پرچم‌های خود اندروید، و **محافظ ایمنی** برای برنامه‌های سیستمی و پیش‌فرض
- **۱.۳.۱**: «وی‌پی‌انم روشن بماند» (بوست وی‌پی‌ان وصل را متوقف نمی‌کند)؛ پاک کردن حافظهٔ پنهان در هایپراواس با برچسب‌های فارسی در هر املا، رد کردن برنامه‌های «مدیریت فضا» و خلاصهٔ صفحه در گزارش هنگام خطا؛ یک اعلان به‌جای تکرار «نیاز به شیزوکو یا روت»؛ راهنمای قفل کردن فراست‌پرو در برنامه‌های اخیر (SwipeUpClean)؛ پیشنهاد افزودن پیام‌رسان‌ها به استثناها.
- **۱.۳.۰**: **روشن نگه داشتن دسترس‌پذیری** با یک بار اعطای `WRITE_SECURE_SETTINGS` (فرمان adb یا یک لمس با شیزوکو)؛
  **فریز و قفل / بوست و قفل** (کاشی، میان‌بر و گزینهٔ «قفل پس از پایان»)؛ کاشی **بستن برنامه** و میان‌بر **بستن برنامهٔ قبلی**؛
  میان‌بر **بوست و باز کردن** برای بازی‌ها؛ **هرگز هنگام تماس کار نمی‌کند**؛ پیشنهاد **برنامه‌های کم‌استفاده**؛ **نشان‌های بیدار شدن**
  (پوش، بوت، ابزارک، زنگ…) و هشدار برای پیام‌رسان‌ها؛ **«خودشان برگشتند»** در آمار؛ میان‌بر **محدودیت باتری** هایپراواس؛
  **عیب‌یابی** پاک‌کننده‌های مزاحم و دلیل بسته شدن FrostPro
- **بوست** با یک لمس همراه با نمایش رم قبل و بعد
- **پاک‌سازی کش** (۱.۲.۰): اسکن کش همهٔ برنامه‌ها و حجم قابل آزادسازی، مرتب‌سازی، جستجو، فیلتر، انتخاب همه/لغو/برعکس،
  مستثناها؛ با شیزوکو/روت فوری و بدون صفحه، با دسترس‌پذیری از مسیر «اطلاعات برنامه ← فضای ذخیره‌سازی ← پاک کردن حافظهٔ
  پنهان». هرگز «پاک کردن داده‌ها» زده نمی‌شود و هر برنامه با خواندن دوبارهٔ حجم کش بررسی می‌شود. کاشی خانه، کاشی
  تنظیمات سریع و زمان‌بندی روزانه/هفتگی
- **فهرست کش**: برنامه‌ها را یک بار انتخاب کنید (جستجو، فیلتر کاربر/همه، انتخاب همه/لغو/برعکس و حجم کش هر برنامه)؛
  دکمهٔ پاک‌سازی، کاشی تنظیمات سریع و زمان‌بندی فقط همین فهرست را پاک می‌کنند
- **سازوکارهای ایمنی کش**: فقط دکمه یا ردیفی زده می‌شود که متنش *دقیقاً* «پاک کردن حافظهٔ پنهان» باشد؛ هر پنجره‌ای که از
  داده، فضای ذخیره‌سازی یا «همه» حرف بزند لغو و آن برنامه رد می‌شود؛ در HyperOS اگر ردیف جداگانهٔ «پاک کردن حافظهٔ پنهان»
  نباشد، بدون زدن هیچ دکمه‌ای برمی‌گردد؛ دو توقف ایمنی = پایان اجرا؛ **اولین پاک‌سازی با دسترس‌پذیری فقط روی یک برنامه**
  انجام و نتیجه پیش از بقیه نشان داده می‌شود
- **فهرست فریز** (فریز خودکار) و **استثناها** (هرگز دست‌زده نمی‌شوند)
- **کشوی برنامه‌های فریزشده** مثل یک لانچر کوچک: لمس = آزادسازی و باز کردن، و فریز دوباره پس از خروج
- کاشی‌های تنظیمات سریع، **ویجت** صفحهٔ اصلی، میان‌برهای لانچر و آیکن «آزادسازی و باز کردن» برای هر برنامه
- فریز خودکار **با خاموش شدن صفحه** و **پس از چند دقیقه در پس‌زمینه**، **زمان‌بندی** روزانه/هفتگی
- جستجو، فیلتر، مرتب‌سازی، نمای فهرست یا شبکه، **انتخاب چندتایی**، **گروه‌ها** با رنگ، سطح و میان‌بر
- **تاریخچه**، **آمار**، **پشتیبان و بازیابی** (JSON)، بررسی به‌روزرسانی از گیت‌هاب
- راهنمای شروع برای هر روش (از جمله «اجازهٔ تنظیمات محدودشده» در اندروید ۱۳ به بالا) و توضیح شفاف دسترس‌پذیری
- طراحی Material 3 Expressive، پوسته‌ها و رنگ‌بندی‌ها، رنگ‌های والپیپر، مشکی خالص، کنتراست، فونت وزیرمتن،
  انیمیشن‌های فنری و پس‌زمینهٔ بارش برف
- **فارسی و انگلیسی کامل** با راست‌به‌چپ درست؛ اگر زبان گوشی فارسی باشد، برنامه فارسی باز می‌شود

### روش‌های فریز

| روش | راه‌اندازی | توقف اجباری | محدودیت پس‌زمینه | تعلیق | غیرفعال | پنهان |
|---|---|:-:|:-:|:-:|:-:|:-:|
| دسترس‌پذیری | روشن کردن سرویس | ✓ | | | | |
| شیزوکو | اجرای شیزوکو | ✓ | ✓ | ✓ | ✓ | حالت روت |
| روت | مجیسک / کرنل‌اس‌یو / ای‌پچ | ✓ | ✓ | ✓ | ✓ | ✓ |
| مالک دستگاه | یک فرمان adb | | | ✓ | | ✓ |
| دیزوکو | نصب دیزوکو و اجازه | | | ✓ | | ✓ |

### ساخت

</div>

```bash
echo "sdk.dir=$ANDROID_HOME" > local.properties
./gradlew :app:assembleDebug :app:assembleRelease
```

<div dir="rtl">

برای امضای نسخهٔ انتشار در گیت‌هاب اکشنز، این رازها را در مخزن تعریف کنید:
`FP_KEYSTORE_B64`، `FP_KEYSTORE_PASSWORD`، `FP_KEY_ALIAS`، `FP_KEY_PASSWORD`. بدون آن‌ها نسخهٔ انتشار با کلید
دیباگ امضا می‌شود.

### حریم خصوصی

بدون آنالیتیکس، تبلیغ یا ردیابی. تنها درخواست شبکه، بررسی اختیاری نسخهٔ جدید از گیت‌هاب است.

### مجوز

فراست‌پرو نرم‌افزار آزاد است و تحت **مجوز عمومی همگانی گنو (GPL) نسخهٔ ۳ یا (به انتخاب شما) هر نسخهٔ بعدی** منتشر می‌شود؛ متن کامل در [LICENSE](LICENSE). © ۲۰۲۶ Miladx79.

از نسخهٔ ۱.۱.۰ موتور توقف اجباری با دسترس‌پذیری، کد و داده‌های مخصوص هر رام را از [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (GPL-3.0) اقتباس کرده است؛ فهرست کامل منابع و کتابخانه‌ها با مجوزشان در [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) و [NOTICE](NOTICE). از هیچ برنامهٔ بسته‌ای (KillApps، Greenify، Ice Box…) کدی استفاده نشده است.

</div>
