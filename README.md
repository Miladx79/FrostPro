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
- **2.0.1**: Clear cache on HyperOS presses the sheet's *Clear cache* row reliably (waits for the sheet to settle, checks
  that each press worked and only then tries the next way) and confirms only a dialog titled *Clear cache?* by its OK
  button's id or word — never by position, so Persian (right-to-left, OK and Cancel swapped) works the same. While
  FrostPro taps, the covering screen lets through only that one point, so a finger can never reach the page below.

### Screenshots

<img src="docs/screenshots/en_home_light.png" width="200" alt="Home"> <img src="docs/screenshots/en_home_dark.png" width="200" alt="Home dark"> <img src="docs/screenshots/en_cache_light.png" width="200" alt="Cache"> <img src="docs/screenshots/en_settings_light.png" width="200" alt="Settings">

<img src="docs/screenshots/en_ob_welcome_light.png" width="200" alt="Setup: welcome"> <img src="docs/screenshots/en_ob_rs_xiaomi_light.png" width="200" alt="Setup: accessibility in two steps"> <img src="docs/screenshots/en_ob_usage_light.png" width="200" alt="Setup: usage access"> <img src="docs/screenshots/en_appearance_dark.png" width="200" alt="Appearance">

### Setup (one minute)

The first start is a short wizard, one permission per page; it ticks each one by itself when you come back:

1. **Accessibility** (required) — presses Force stop / Clear cache for you. On Android 13+ this page has two steps:
   **① Allow restricted settings** (an app installed from a file cannot be switched on before it — FrostPro's App info →
   **⋮ (three dots, top right)** → *Allow restricted settings*, on HyperOS / MIUI and stock Android alike; the step ticks
   itself when Android reports it allowed) and **② Turn on Accessibility**.
2. **Usage access** (recommended) — shows which apps really ran, keeps music / navigation running, shows cache sizes.
3. **Notifications** (Android 13+, optional) — progress with Cancel.
4. **Xiaomi / HyperOS only** — allow *Display pop-up windows while running in the background*, else App info cannot be
   opened. Autostart and battery *No restrictions* help too.

A missing permission later shows as one small banner with a **Fix** button. *"Android stopped FrostPro's service"*:
HyperOS / MIUI stop the accessibility service when FrostPro is swiped away from Recents — turn FrostPro off and on
again in Accessibility, and lock FrostPro in Recents so it does not happen again.

While FrostPro works, a blue screen covers App info: touches are ignored (they never reach the buttons below and never
stop the run). To stop, **hold Cancel for one second** or tap Cancel in the notification.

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

Both release files — `FrostPro-vX.Y.Z.apk` and, from 2.0.2 on, `FrostPro-vX.Y.Z-debug.apk` (extra logging) — are signed
with the same permanent key (certificate SHA-256 `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7`),
so either one installs over the other without uninstalling. Only the 2.0.1 (and older) *debug* APK carried a
throw-away key: if that is installed, uninstall it once before installing 2.0.2.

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
- **۲.۰.۱**: پاک کردن کش در هایپراواس ردیف «پاک‌سازی حافظه پنهان» را مطمئن می‌زند (صبر می‌کند تا برگه ثابت شود، بعد از هر بار زدن
  بررسی می‌کند اثر کرده یا نه و فقط بعد راه بعدی را امتحان می‌کند) و فقط پنجره‌ای با عنوان «حافظه پنهان پاک شود؟» را با شناسه یا
  متن دکمهٔ «تأیید» تأیید می‌کند — هرگز با جای دکمه؛ پس فارسی (راست‌به‌چپ، جای تأیید و لغو برعکس) هم درست کار می‌کند. هنگام زدن،
  صفحهٔ پوشاننده فقط همان یک نقطه را رد می‌کند و انگشت شما هرگز به صفحهٔ زیر نمی‌رسد.

### تصویرها

<img src="docs/screenshots/fa_home_light.png" width="200" alt="خانه"> <img src="docs/screenshots/fa_home_dark.png" width="200" alt="خانه تیره"> <img src="docs/screenshots/fa_cache_light.png" width="200" alt="کش"> <img src="docs/screenshots/fa_settings_light.png" width="200" alt="تنظیمات">

<img src="docs/screenshots/fa_ob_welcome_light.png" width="200" alt="راه‌اندازی"> <img src="docs/screenshots/fa_ob_rs_xiaomi_light.png" width="200" alt="دسترس‌پذیری در دو گام"> <img src="docs/screenshots/fa_ob_xiaomi_light.png" width="200" alt="شیائومی"> <img src="docs/screenshots/fa_appearance_light.png" width="200" alt="ظاهر">

### راه‌اندازی (یک دقیقه)

اولین اجرا یک راهنمای کوتاه است، هر صفحه یک دسترسی؛ وقتی برگردید خودش تیک می‌زند و جلو می‌رود:

۱. **دسترس‌پذیری** (ضروری). در اندروید ۱۳ به بالا این صفحه دو گام دارد: **① اجازه دادن به تنظیمات محدودشده** (برنامه‌ای که از
   فایل نصب شده تا این کار انجام نشود روشن نمی‌شود — «اطلاعات برنامه» فراست‌پرو ← **⋮ (سه نقطه در گوشهٔ بالای صفحه)** ←
   «اجازه دادن به تنظیمات محدودشده»، در هایپراواس / میوآی و اندروید معمولی یکسان؛ وقتی اندروید مجاز بودنش را گزارش کند خودش
   تیک می‌خورد) و **② روشن کردن دسترس‌پذیری**.
۲. **دسترسی استفاده** (پیشنهادی): برنامه‌هایی که واقعاً اجرا شده‌اند، باز ماندن موسیقی و حجم کش.
۳. **اعلان** (اندروید ۱۳ به بالا، اختیاری): پیشرفت با دکمهٔ لغو.
۴. **فقط شیائومی / هایپراواس**: «نمایش پنجره‌های بازشو هنگام اجرا در پس‌زمینه» را مجاز کنید.

اگر بعداً دسترسی‌ای قطع شود، فقط یک نوار کوچک با دکمهٔ «درست کردن» نمایش داده می‌شود. «اندروید سرویس فراست‌پرو را متوقف
کرده»: هایپراواس / میوآی وقتی فراست‌پرو از برنامه‌های اخیر کنار زده شود سرویس را متوقف می‌کنند — در دسترس‌پذیری فراست‌پرو را
خاموش و دوباره روشن کنید و آن را در برنامه‌های اخیر قفل کنید.

وقتی فراست‌پرو کار می‌کند، یک صفحهٔ آبی روی «اطلاعات برنامه» است: لمس‌ها نادیده گرفته می‌شوند (نه به دکمه‌های زیر می‌رسند و نه
کار را متوقف می‌کنند). برای توقف، **دکمهٔ لغو را یک ثانیه نگه دارید** یا «لغو» را در اعلان بزنید.

### دانلود

فایل APK را از [Releases](https://github.com/Miladx79/FrostPro/releases) بگیرید. نسخهٔ ۲ روی ۱.x نصب می‌شود (همان
کلید امضا)؛ «استثناها»ی قبلی همان فهرست «هرگز بسته نشود» می‌شوند و فهرست فریز قدیمی حذف می‌شود.

هر دو فایل هر نسخه — `FrostPro-vX.Y.Z.apk` و از ۲.۰.۲ به بعد `FrostPro-vX.Y.Z-debug.apk` (با گزارش بیشتر) — با یک کلید ثابت
امضا شده‌اند (SHA-256 گواهی `ee812bcf…00cfd7`)، پس هر کدام بدون حذف روی دیگری نصب می‌شود. فقط APK «debug» نسخهٔ ۲.۰.۱ و
قبل‌تر کلید موقت داشت: اگر آن نصب است، یک بار حذفش کنید و بعد ۲.۰.۲ را نصب کنید.

### مجوز

GPL-3.0-or-later. مراحل دسترس‌پذیری از [SD Maid SE](https://github.com/d4rken-org/sdmaid-se) (GPL-3.0) برگرفته شده است.

</div>
