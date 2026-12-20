## فارسی

**FrostPro 2.0.3** — پاک‌سازی کش سریع‌تر و گزارش درست‌تر

- **مرورگرها (Chrome Beta، Iron و…) در هایپراواس:** گاهی فراست‌پرو پیش از آنکه نوار پایین «اطلاعات برنامه» بیاید، ردیف «فضای ذخیره‌سازی» را می‌زد؛ صفحهٔ ذخیره‌سازی هایپراواس دکمهٔ «پاک کردن حافظهٔ پنهان» ندارد و نتیجه «گزینه پیدا نشد» بود. حالا منتظر منوی «پاک کردن داده‌ها» می‌ماند، و اگر در صفحهٔ ذخیره‌سازی باشد از همان منو به «پاک کردن حافظهٔ پنهان» می‌رود.
- **«حجم کش تغییری نکرد» دیگر زود اعلام نمی‌شود:** اندروید حجم کش را گاهی با تأخیر زیاد (بیش از ۱۰ ثانیه) به‌روز می‌کند. حالا اندازه‌ها بعد از کل اجرا با هم دوباره خوانده می‌شوند (تا ۱۰ ثانیه) و ۲۰ و ۶۰ ثانیه بعد هم دوباره بررسی می‌شوند؛ اگر دیرتر کم شد، «پاک شد (اندروید حجم را دیرتر به‌روز کرد)» ثبت می‌شود.
- **برنامه‌هایی که کششان پاک نمی‌شود (مثل DualSpace):** اگر «پاک کردن حافظهٔ پنهان» تأیید شد ولی اندروید هنوز همان حجم را نشان می‌دهد، زبانهٔ کش این را صریح می‌گوید و دکمهٔ «برداشتن تیک آن‌ها» دارد؛ در تنظیمات هم می‌توانید برداشتن خودکار تیک را روشن کنید.
- **زبانهٔ کش بعد از اجرا به‌روز می‌شود:** حجم هر برنامه دوباره از اندروید خوانده می‌شود و زیر هر برنامه نتیجه‌اش نوشته می‌شود (پاک شد / ماند و چرا).
- **سریع‌تر:** منتظر ماندن‌های ثابت کوتاه‌تر و رویدادمحور شد، روش زدنی که روی گوشی شما کار کرد برای برنامه‌های بعدی به خاطر سپرده می‌شود، تأیید به محض آرام گرفتن پنجره زده می‌شود، بررسی حجم به بعد از اجرا منتقل شد و برنامه‌های با کش کمتر از ۲۵۶ کیلوبایت رد می‌شوند. زمان هر مرحله در گزارش (ارسال لاگ) ثبت می‌شود.
- **برنامهٔ در حال اجرا اول بسته می‌شود:** اگر دکمهٔ «توقف اجباری» فعال باشد، پیش از پاک کردن کش زده می‌شود تا برنامه فوراً کش را دوباره نسازد.
- همهٔ قواعد ایمنی مثل قبل: «پاک کردن همه داده‌ها» هرگز زده نمی‌شود، هیچ دکمه‌ای با جایش زده نمی‌شود و هر پنجرهٔ حذف داده فوراً لغو می‌شود.

## English

**FrostPro 2.0.3** — faster clear cache, honest results

- **Browsers (Chrome Beta, Iron, …) on HyperOS:** FrostPro sometimes pressed App info's "Storage" row before the bottom bar appeared; HyperOS's storage page has no Clear-cache button, so the app ended as "option not found". FrostPro now waits for the "Clear data" menu, and on the storage page it uses that page's own "Clear data" menu to reach "Clear cache".
- **No more premature "cache size did not change":** Android can update its cache sizes more than 10 s late. Sizes are now re-read together after the whole run (up to 10 s) and again 20 s and 60 s later; a late drop is recorded as "Cleared (Android updated the size later)".
- **Apps whose cache Android doesn't clear (e.g. DualSpace):** when Clear cache was confirmed but Android still reports the same size, the Cache tab says so plainly and offers "Untick them"; Settings can untick such apps automatically.
- **The Cache tab refreshes after a run:** every app's size is read again from Android and each app shows its result (cleared / kept, and why).
- **Faster:** shorter, event-driven waits, the press that worked on your phone is reused for the next apps, OK is pressed as soon as the dialog settles, the size check runs after the batch, and caches under 256 KB are skipped. Per-step timings are in the log export.
- **Running apps are force-stopped first** (only when their Force-stop button is enabled), so they can't rebuild their cache right away.
- All safety rules unchanged: "Clear all data" is never pressed, nothing is pressed by position, and any data dialog is cancelled at once.

Certificate SHA-256 (both APKs): `ee812bcf77f244613ef706a249304efe33fb2336aaeaa502b964bcaae700cfd7`. Checksums: `SHA256SUMS.txt`.
