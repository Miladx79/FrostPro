<div align="center">

# ❄️ FrostPro

**Close every running app with one tap — no root, no setup maze.**

Material 3 · Jetpack Compose · English & فارسی · Android 8+

[English](#english) · [فارسی](#فارسی)

</div>

---

## English

FrostPro 2 does one thing well, like KillApps: you tap **Stop all** and it closes the apps running in the background,
one after another, by pressing **Force stop** in each app's App info page for you (through its accessibility service).
No root, no Shizuku, no PC.

- **One button.** Home shows the apps that are running; the big button closes all of them.
- **One list.** *Never close* — the apps you always want left alone (tap the shield next to an app, or pick them in
  Settings). Your keyboard, launcher, phone, Play services / Play Store, push services, Security center, the app on
  screen, music / navigation working in the background and FrostPro itself are always kept.
- **Keep my VPN running** (on by default): the app of a connected VPN is never closed.
- **Close system apps too** (off by default): also closes running pre-installed apps that have a launcher icon.
- **Clear cache**: second tab, with the cache size of every app. Only *Clear cache* is ever pressed — never *Clear data*
  or *Clear storage* — and the very first clean is a test on one app you can check.
- **Close apps after the screen turns off** (optional): Android does not allow it while locked, so it runs right after
  you unlock.
- One Quick Settings tile and one launcher shortcut: **Stop all**.
- **Faster in 2.0.0**: the Force-stop button is found with direct lookups instead of reading the whole page, Android 13+
  App info opens without Settings' extra deep-link step, and the next app opens while the last one's stop is still being
  confirmed (anything Android does not report stopped is checked again, so failures are still shown). On the CI
  emulators: Android 11 ≈ 1.8–2.4 s per app (was 2.5 s), Android 14 ≈ 3.1 s (was 6.1 s); real phones are faster.

### Screenshots

<img src="docs/screenshots/en_home_light.png" width="200" alt="Home"> <img src="docs/screenshots/en_home_dark.png" width="200" alt="Home dark"> <img src="docs/screenshots/en_cache_light.png" width="200" alt="Cache"> <img src="docs/screenshots/en_settings_light.png" width="200" alt="Settings">

<img src="docs/screenshots/en_ob_welcome_light.png" width="200" alt="Setup: welcome"> <img src="docs/screenshots/en_ob_a11y_light.png" width="200" alt="Setup: accessibility"> <img src="docs/screenshots/en_ob_usage_light.png" width="200" alt="Setup: usage access"> <img src="docs/screenshots/en_appearance_dark.png" width="200" alt="Appearance">

### Setup (one minute)

The first start is a short wizard, one permission per page; it ticks each one by itself when you come back:

1. **Accessibility** (required) — presses Force stop / Clear cache for you. If it is greyed out (Android 13+ for
   sideloaded apps): App info → ⋮ → *Allow restricted settings*.
2. **Usage access** (recommended) — shows which apps really ran, keeps music / navigation running, shows cache sizes.
3. **Notifications** (Android 13+, optional) — progress with Cancel.
4. **Xiaomi / HyperOS only** — allow *Display pop-up windows while running in the background*, else App info cannot be
   opened. Autostart and battery *No restrictions* help too.

A missing permission later shows as one small banner with a **Fix** button.

### Permissions

| Permission | Why |
|---|---|
| Accessibility service | Press Force stop / Clear cache in App info. Reads nothing you type, collects nothing. |
| Usage access (`PACKAGE_USAGE_STATS`) | Optional. Which apps ran, foreground services (music), cache sizes. |
| `QUERY_ALL_PACKAGES` | List the installed apps and open App info for each. |
| Notifications, foreground service | Progress and Cancel while a run is going. |
| `RECEIVE_BOOT_COMPLETED` | Only to keep "close after the screen turns off" working after a reboot. |
| Internet | Only Settings → About → Check for updates (GitHub). |

No root, Shizuku, Device Owner or `WRITE_SECURE_SETTINGS` — 2.0 removed them all.

### Download

Get the APK from [Releases](https://github.com/Miladx79/FrostPro/releases). 2.0 installs over 1.x (same signing key);
your *Exceptions* become the *Never close* list, the old Freeze list is dropped.

### Build

```
./gradlew :app:assembleDebug          # debug APK
./gradlew :engine:testDebugUnitTest   # engine unit tests
```
CI also renders the screenshots (Roborazzi) and runs emulator end-to-end tests on Android 11, 14 and 15
(`.github/workflows/e2e.yml`).

### Licence

GPL-3.0-or-later. The accessibility steps adapt code from [SD Maid SE](https://github.com/d4rken-org/sdmaid-se)
(GPL-3.0). See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). No code from closed-source apps.

---

<div dir="rtl">

## فارسی

فراست‌پرو ۲ یک کار را خوب انجام می‌دهد، مثل KillApps: «بستن همه» را می‌زنید و برنامه‌های در حال اجرا در پس‌زمینه یکی‌یکی
بسته می‌شوند؛ فراست‌پرو در صفحهٔ «اطلاعات برنامه»ٔ هرکدام «توقف اجباری» را برایتان می‌زند (با سرویس دسترس‌پذیری). بدون
روت، بدون شیزوکو، بدون کامپیوتر.

- **یک دکمه.** خانه برنامه‌های در حال اجرا را نشان می‌دهد؛ دکمهٔ بزرگ همه را می‌بندد.
- **یک فهرست.** «هرگز بسته نشود» — برنامه‌هایی که همیشه باید باز بمانند (سپر کنار برنامه را بزنید یا در تنظیمات انتخاب
  کنید). کیبورد، لانچر، تلفن، سرویس‌های Play و Play Store، سرویس اعلان‌ها، امنیت، برنامهٔ روی صفحه، موسیقی و مسیریابی در
  حال کار و خود فراست‌پرو همیشه باز می‌مانند.
- **VPN من وصل بماند** (پیش‌فرض روشن): برنامهٔ VPN وصل هرگز بسته نمی‌شود.
- **بستن برنامه‌های سیستمی هم** (پیش‌فرض خاموش): برنامه‌های پیش‌نصبِ در حال اجرا (گالری، مرورگر…) هم بسته می‌شوند.
- **پاک کردن کش**: زبانهٔ دوم، با حجم کش هر برنامه. فقط «پاک کردن کش» زده می‌شود — هرگز «پاک کردن داده‌ها» — و اولین
  پاک‌سازی آزمایشی و فقط روی یک برنامه است.
- **بستن خودکار بعد از خاموشی صفحه** (اختیاری): چون اندروید با قفل اجازه نمی‌دهد، بلافاصله بعد از باز کردن قفل انجام می‌شود.
- یک کاشی تنظیمات سریع و یک میان‌بر: «بستن همه».
- **سریع‌تر در ۲.۰.۰**: دکمهٔ «توقف اجباری» مستقیم پیدا می‌شود (بدون خواندن کل صفحه)، در اندروید ۱۳ به بالا «اطلاعات برنامه» بدون
  مرحلهٔ اضافهٔ تنظیمات باز می‌شود و برنامهٔ بعدی همان موقع باز می‌شود که توقف قبلی هنوز تأیید می‌شود (هر برنامه‌ای که اندروید
  متوقف گزارش نکند دوباره بررسی می‌شود، پس خطاها پنهان نمی‌مانند). روی شبیه‌سازهای CI: اندروید ۱۱ حدود ۱٫۸ تا ۲٫۴ ثانیه برای هر
  برنامه (قبلاً ۲٫۵)، اندروید ۱۴ حدود ۳٫۱ ثانیه (قبلاً ۶٫۱)؛ گوشی واقعی سریع‌تر است.

### تصویرها

<img src="docs/screenshots/fa_home_light.png" width="200" alt="خانه"> <img src="docs/screenshots/fa_home_dark.png" width="200" alt="خانه تیره"> <img src="docs/screenshots/fa_cache_light.png" width="200" alt="کش"> <img src="docs/screenshots/fa_settings_light.png" width="200" alt="تنظیمات">

<img src="docs/screenshots/fa_ob_welcome_light.png" width="200" alt="راه‌اندازی"> <img src="docs/screenshots/fa_ob_a11y_light.png" width="200" alt="دسترس‌پذیری"> <img src="docs/screenshots/fa_ob_xiaomi_light.png" width="200" alt="شیائومی"> <img src="docs/screenshots/fa_appearance_light.png" width="200" alt="ظاهر">

### راه‌اندازی (یک دقیقه)

اولین اجرا یک راهنمای کوتاه است، هر صفحه یک دسترسی؛ وقتی برگردید خودش تیک می‌زند و جلو می‌رود:

۱. **دسترس‌پذیری** (ضروری). اگر خاکستری بود: اطلاعات برنامه ← ⋮ ← «اجازهٔ تنظیمات محدودشده».
۲. **دسترسی استفاده** (پیشنهادی): برنامه‌هایی که واقعاً اجرا شده‌اند، باز ماندن موسیقی و حجم کش.
۳. **اعلان** (اندروید ۱۳ به بالا، اختیاری): پیشرفت با دکمهٔ لغو.
۴. **فقط شیائومی / هایپراواس**: «نمایش پنجره‌های بازشو هنگام اجرا در پس‌زمینه» را مجاز کنید.

اگر بعداً دسترسی‌ای قطع شود، فقط یک نوار کوچک با دکمهٔ «درست کردن» نمایش داده می‌شود.

### دانلود

فایل APK را از [Releases](https://github.com/Miladx79/FrostPro/releases) بگیرید. نسخهٔ ۲ روی ۱.x نصب می‌شود (همان
کلید امضا)؛ «استثناها»ی قبلی همان فهرست «هرگز بسته نشود» می‌شوند و فهرست فریز قدیمی حذف می‌شود.

### مجوز

GPL-3.0-or-later. مراحل دسترس‌پذیری از [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (GPL-3.0) برگرفته شده است.

</div>
