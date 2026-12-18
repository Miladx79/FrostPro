## فارسی

**FrostPro 2.0.2** — رفع پاک‌سازی کش در هایپراواس و صفحهٔ پوششی ضدلمس

- **پاک‌سازی کش در هایپراواس ۲:** فراست‌پرو گزینهٔ «پاک‌سازی حافظه پنهان» را درست می‌زد، اما پنجرهٔ بعدی «حافظه پنهان پاک شود؟» را با خود منو اشتباه می‌گرفت؛ برای همین «لغو» می‌زد و هر برنامه را دو بار امتحان می‌کرد. حالا برای هر برنامه دقیقاً یک بار گزینه زده می‌شود و یک بار «تأیید» — فقط با شناسه یا کلمهٔ دقیق دکمه، هیچ‌وقت با جای دکمه. «پاک‌سازی همه داده‌ها» هرگز زده نمی‌شود و هر پنجرهٔ حذف داده فوراً لغو می‌شود.
- **دست زدن به صفحه کار را خراب نمی‌کند:** صفحهٔ آبی همهٔ لمس‌ها را می‌گیرد؛ لمس نه به دکمه‌های زیر می‌رسد و نه کار را متوقف می‌کند. برای توقف، **دکمهٔ لغو را یک ثانیه نگه دارید** یا «لغو» را در اعلان بزنید.
- **هر دو فایل با یک کلید امضا شده‌اند:** `FrostPro-v2.0.2.apk` و `FrostPro-v2.0.2-debug.apk` هر دو با کلید همیشگی (`ee812bcf…`) امضا شده‌اند و روی هم نصب می‌شوند. اگر APK «debug» نسخهٔ ۲.۰.۱ را نصب کرده‌اید، فقط همین یک بار حذفش کنید.
- **راهنمای «اجازه دادن به تنظیمات محدودشده»:** در هایپراواس هم این گزینه در منوی ⋮ بالای «اطلاعات برنامه» است؛ تصویر و متن درست شد.
- **«سرویس فراست‌پرو اجرا نمی‌شود»:** وقتی فراست‌پرو از برنامه‌های اخیر کنار زده شود، هایپراواس سرویس را متوقف می‌کند. حالا در خانه و زبانهٔ کش راهنمای روشن می‌آید (خاموش و روشن کردن در دسترس‌پذیری، قفل کردن در برنامه‌های اخیر).

## English

**FrostPro 2.0.2** — HyperOS clear cache fixed, touch-proof covering screen

- **Clear cache on HyperOS 2:** FrostPro pressed "Clear cache" correctly, but took the following "Clear cache?" dialog for the sheet itself, pressed Cancel and tried every app twice. Now each app gets exactly one press on the row and one OK — found by the button's id or exact word, never by its position. "Clear all data" is never pressed; any data dialog is cancelled at once.
- **Touching the screen no longer breaks a run:** the blue screen swallows every touch; nothing reaches the buttons below and nothing stops the run. To stop, **hold Cancel for one second** or tap Cancel in the notification.
- **Both downloads share one key:** `FrostPro-v2.0.2.apk` and `FrostPro-v2.0.2-debug.apk` are signed with the permanent key (`ee812bcf…`) and install over each other. If you installed the 2.0.1 *debug* APK, uninstall it this one time.
- **"Allow restricted settings" guide:** on HyperOS too it is in App info's ⋮ menu at the top right; picture and text fixed.
- **"FrostPro's service is not running":** HyperOS stops it when FrostPro is swiped away from Recents. Home and the Cache tab now show a clear fix (turn FrostPro off and on in Accessibility; lock FrostPro in Recents).

Certificate SHA-256 (both APKs): `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7`. Checksums: `SHA256SUMS.txt`.
