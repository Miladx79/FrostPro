package com.milad.frostpro.engine

import com.milad.frostpro.engine.cache.CacheItem
import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CachePaths
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheSafety.Dialog
import com.milad.frostpro.engine.cache.CacheSelection
import com.milad.frostpro.engine.cache.CacheText
import com.milad.frostpro.engine.cache.CacheVerify
import com.milad.frostpro.engine.cache.SizeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** 1.2.0: clear-cache selection, the never-clear-data safeguards, size formatting, verification, VPN verdicts. */
class Cache120Test {
    private val l = CacheLabels.builtin()
    private val sc = "com.miui.securitycenter"

    // ---- safeguard: never anything that clears app data -------------------------------------------------------

    @Test fun dataLabelsAreNeverClearCacheTargets() {
        val never = listOf(
            "Clear data", "Clear all data", "Clear storage", "CLEAR STORAGE", "Delete app data?", "Manage storage", "Clear user data",
            "پاک کردن داده‌ها", "پاک کردن داده\u200Cها", "پاک کردن فضای ذخیره‌سازی", "پاک کردن همه داده‌ها", "مسح البيانات",
            "Очистить", "Очистить данные", "Очистить хранилище", "Verileri temizle", "Daten löschen", "Speicher leeren",
            "清除数据", "データを削除", "데이터 지우기", "Xóa dữ liệu", "Uninstall", "Force stop", "",
            // a label that mentions both is still refused (a data word anywhere wins)
            "Clear cache and data", "پاک کردن کش و داده‌ها",
        )
        for (t in never) assertFalse("must never be a cache target: $t", CacheSafety.isClearCacheTarget(t, l))
    }

    @Test fun clearCacheLabelsAreTargets() {
        val ok = listOf(
            "Clear cache", "CLEAR CACHE", "پاک کردن حافظهٔ پنهان", "پاک‌سازی حافظه پنهان", "پاک\u200Cسازی حافظه پنهان",
            "Очистить кэш", "Önbelleği temizle", "Cache leeren", "清除缓存", "キャッシュを削除", "캐시 지우기", "Xóa bộ nhớ đệm",
            "مسح ذاكرة التخزين المؤقت",
        )
        for (t in ok) assertTrue("should be a cache target: $t", CacheSafety.isClearCacheTarget(t, l))
    }

    @Test fun aCacheSizeRowIsNotAButton() {
        // AOSP storage page rows / HyperOS breakdown: "Cache", "Cache 12 MB" must never be taken for the clear button
        for (t in listOf("Cache", "Cache 12 MB", "حافظهٔ پنهان", "حافظه پنهان", "Кэш", "缓存"))
            assertFalse("not a button: $t", CacheSafety.isClearCacheTarget(t, l))
        // 1.2.0 safety: no fuzzy matching any more — only an exact clear-cache label is ever pressed
        assertFalse(CacheSafety.isClearCacheTarget("Delete cache", l))
        assertFalse(CacheSafety.isClearCacheTarget("حذف کش", l))
        assertFalse(CacheSafety.isClearCacheTarget("Clear all cache", l))
    }

    // ---- 1.2.0 safety re-audit: HyperOS sheet + data / all dialogs ---------------------------------------------

    @Test fun hyperOsSheetWithAllDataAndCachePicksTheCacheRow() {
        val rows = listOf("Clear all data" to true, "Clear cache" to true, "Cancel" to true)
        assertEquals(CacheSafety.Sheet.Pick(1), CacheSafety.sheet(rows, l))
        // order does not matter, and Persian works too
        assertEquals(CacheSafety.Sheet.Pick(0), CacheSafety.sheet(listOf("Clear cache" to true, "Clear all data" to true), l))
        assertEquals(CacheSafety.Sheet.Pick(2), CacheSafety.sheet(listOf("پاک کردن داده‌ها" to true, "پاک کردن همه داده‌ها" to true, "پاک کردن حافظهٔ پنهان" to true), l))
    }

    @Test fun hyperOsSheetWithOnlyAllDataAborts() {
        assertEquals(CacheSafety.Sheet.OnlyData, CacheSafety.sheet(listOf("Clear all data" to true, "Cancel" to true), l))
        assertEquals(CacheSafety.Sheet.OnlyData, CacheSafety.sheet(listOf("پاک کردن همه داده‌ها" to true), l))
        // a disabled "Clear cache" row is never pressed either
        assertEquals(CacheSafety.Sheet.OnlyData, CacheSafety.sheet(listOf("Clear all data" to true, "Clear cache" to false), l))
        // a row that mixes cache and data is not a distinct cache row
        assertEquals(CacheSafety.Sheet.OnlyData, CacheSafety.sheet(listOf("Clear cache and data" to true), l))
        // nothing recognisable: keep waiting (Back at the deadline), never press
        // 1.3.1: a "Manage space" row is recognised (the app is skipped; nothing is pressed either way)
        assertEquals(CacheSafety.Sheet.ManageSpace, CacheSafety.sheet(listOf("Cancel" to true, "Manage space" to true), l))
        assertEquals(CacheSafety.Sheet.Wait, CacheSafety.sheet(emptyList(), l))
    }

    @Test fun clearAllAppDataDialogIsCancelled() {
        assertEquals(Dialog.UNSAFE, CacheSafety.dialog(listOf("Clear all app data?"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("Clear all app data?"), listOf("OK"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("Delete app data?", "This app's data will be deleted."), listOf("Delete"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("همه داده‌های برنامه پاک شود؟"), listOf("تأیید"), l))
        // a dialog that names the cache but also data / storage / "all" is cancelled too (strict since 1.2.0)
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("Clear cache?", "All files of this app will be deleted"), listOf("OK"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("Clear cache?", "Storage will be freed"), listOf("OK"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("Clear cache?"), listOf("Clear all data"), l))
        // the plain cache dialog is confirmed; an unknown one waits (cancelled at the deadline)
        assertEquals(CacheSafety.DialogAction.CONFIRM, CacheSafety.dialogAction(listOf("Clear cache?"), listOf("OK"), l))
        assertEquals(CacheSafety.DialogAction.CONFIRM, CacheSafety.dialogAction(listOf("حافظهٔ پنهان پاک شود؟"), listOf("تأیید"), l))
        assertEquals(CacheSafety.DialogAction.WAIT, CacheSafety.dialogAction(listOf("Are you sure?"), listOf("OK"), l))
    }

    @Test fun allWordsAreWholeWords() {
        assertTrue(CacheSafety.mentionsAll("clear all data"))
        assertTrue(CacheSafety.mentionsAll("پاک کردن همه داده‌ها"))
        assertTrue(CacheSafety.mentionsAll("удалить все данные"))
        assertFalse(CacheSafety.mentionsAll("clear cache"))
        assertFalse(CacheSafety.mentionsAll("install small"))
        assertFalse(CacheSafety.mentionsAll("всего"))
    }

    @Test fun dataWordsAreDangerous() {
        assertTrue(CacheSafety.isDataDanger("Clear storage", l))
        assertTrue(CacheSafety.isDataDanger("پاک کردن داده‌ها", l))
        assertTrue(CacheSafety.isDataDanger("Очистить", l)) // HyperOS ru "Clear data" is just "Clear"
        assertFalse(CacheSafety.isDataDanger("Clear cache", l))
        assertFalse(CacheSafety.isDataDanger("پاک کردن حافظهٔ پنهان", l))
    }

    @Test fun sheetOpenerOnlyInTheSecurityApp() {
        assertTrue(CacheSafety.isSheetOpener("Clear data", sc, l))
        assertTrue(CacheSafety.isSheetOpener("پاک کردن داده‌ها", sc, l))
        // HyperOS 2 words the menu "Clear all data"; it only opens the sheet / a dialog that is never confirmed
        assertTrue(CacheSafety.isSheetOpener("Clear all data", sc, l))
        assertFalse(CacheSafety.isSheetOpener("Clear data", "com.android.settings", l))
        assertFalse(CacheSafety.isSheetOpener("Clear storage", "com.android.settings", l))
        assertFalse(CacheSafety.isSheetOpener("Clear cache", sc, l))
        assertFalse(CacheSafety.isSheetOpener("Uninstall", sc, l))
    }

    @Test fun storageEntryIsNavigationOnly() {
        assertTrue(CacheSafety.isStorageEntry("Storage & cache", l))
        assertTrue(CacheSafety.isStorageEntry("فضای ذخیره‌سازی و حافظهٔ پنهان", l))
        assertFalse(CacheSafety.isStorageEntry("Clear storage", l))
        assertFalse(CacheSafety.isStorageEntry("Clear data", l))
    }

    @Test fun onlyCacheDialogsAreConfirmed() {
        assertEquals(Dialog.SAFE, CacheSafety.dialog(listOf("Clear cache?"), l))
        assertEquals(Dialog.SAFE, CacheSafety.dialog(listOf("حافظه پنهان پاک شود؟"), l))
        assertEquals(Dialog.SAFE, CacheSafety.dialog(listOf("Очистить кэш?"), l)) // starts with the ru "Clear data" word
        assertEquals(Dialog.SAFE, CacheSafety.dialog(listOf("Clear cache?", "The app's cached files will be deleted."), l))
        // AOSP "Clear storage" confirmation
        assertEquals(Dialog.UNSAFE, CacheSafety.dialog(listOf("Delete app data?",
            "All of this app's data will be deleted permanently. This includes all files, settings, accounts, databases, etc."), l))
        assertEquals(Dialog.UNSAFE, CacheSafety.dialog(listOf("داده‌های برنامه حذف شود؟"), l))
        // the HyperOS sheet itself (Clear all data / Clear cache): never confirm there
        assertEquals(Dialog.UNSAFE, CacheSafety.dialog(listOf("Clear all data", "Clear cache"), l))
        // a cache title next to a data line is still refused
        assertEquals(Dialog.UNSAFE, CacheSafety.dialog(listOf("Clear cache?", "Clear data"), l))
        assertEquals(Dialog.UNKNOWN, CacheSafety.dialog(listOf("Are you sure?"), l))
        assertEquals(Dialog.UNKNOWN, CacheSafety.dialog(emptyList(), l))
    }

    @Test fun confirmButtonsNeverDataOrCancel() {
        assertTrue(CacheSafety.isConfirmButton("OK", l))
        assertTrue(CacheSafety.isConfirmButton("تأیید", l))
        assertTrue(CacheSafety.isConfirmButton("Clear cache", l))
        assertFalse(CacheSafety.isConfirmButton("Cancel", l))
        assertFalse(CacheSafety.isConfirmButton("لغو", l))
        assertFalse(CacheSafety.isConfirmButton("Delete", l))
        assertFalse(CacheSafety.isConfirmButton("Clear data", l))
    }

    // ---- root fallback paths ----------------------------------------------------------------------------------

    @Test fun rootPathsAreOnlyThatAppsCacheDirs() {
        val d = CachePaths.dirs("org.telegram.messenger", 0)
        assertTrue(d.isNotEmpty())
        assertTrue(d.all { it.endsWith("/cache") || it.endsWith("/code_cache") })
        assertTrue(d.all { it.contains("/org.telegram.messenger/") })
        assertTrue(CachePaths.isAllowed("/data/data/org.telegram.messenger/cache", "org.telegram.messenger", 0))
        assertFalse(CachePaths.isAllowed("/data/data/org.telegram.messenger", "org.telegram.messenger", 0))
        assertFalse(CachePaths.isAllowed("/data/data/org.telegram.messenger/cache/../databases", "org.telegram.messenger", 0))
        assertFalse(CachePaths.isAllowed("/data/data/com.other/cache", "org.telegram.messenger", 0))
        assertTrue(CachePaths.dirs("../etc", 0).isEmpty())
        assertTrue(CachePaths.dirs("com.x; rm -rf /", 0).isEmpty())
        assertTrue(CachePaths.dirs("com.x", -1).isEmpty())
        assertTrue(CachePaths.shellCommands("com.whatsapp", 10).all { it[0] == "find" && "-L" !in it && it.contains("-delete") })
    }

    // ---- selection ----------------------------------------------------------------------------------------------

    private val items = listOf(
        CacheItem("com.big", "Big", 900_000_000, false),
        CacheItem("com.mid", "Mid", 40_000_000, false),
        CacheItem("com.tiny", "Tiny", 200_000, false),
        CacheItem("com.sys", "System", 70_000_000, true),
        CacheItem("com.excluded", "Excluded", 500_000_000, false),
        CacheItem("com.unknown", "Unknown", -1, false),
        CacheItem("com.milad.frostpro", "FrostPro", 5_000_000, false),
    )
    private val policy = CacheSelection.Policy(self = "com.milad.frostpro", exclusions = setOf("com.excluded"), minBytes = 1_000_000)

    @Test fun autoSelectionSkipsSelfExcludedSystemTinyAndUnknown() {
        assertEquals(listOf("com.big", "com.mid"), CacheSelection.autoTargets(items, policy))
        assertEquals(listOf("com.big", "com.sys", "com.mid"), CacheSelection.autoTargets(items, policy.copy(includeSystem = true)))
        assertEquals(940_000_000L, CacheSelection.reclaimable(items, policy))
    }

    @Test fun cacheListReplacesTheAutomaticRules() {
        // the list wins: excluded / system / small apps are taken when listed; apps not on the list never
        val p = policy.copy(list = setOf("com.excluded", "com.sys", "com.mid", "com.milad.frostpro", "com.notinstalled"))
        val t = CacheSelection.autoTargets(items, p)
        assertFalse("com.big" in t)
        assertFalse("com.milad.frostpro" in t)
        assertFalse("com.notinstalled" in t)
        assertTrue(t.containsAll(listOf("com.sys", "com.mid")))
        assertEquals(t.sortedByDescending { pk -> items.first { it.pkg == pk }.cacheBytes }, t)
        assertEquals(t.toSet().let { s -> items.filter { it.pkg in s }.sumOf { it.cacheBytes.coerceAtLeast(0) } }, CacheSelection.reclaimable(items, p))
        // an empty list keeps the automatic rules
        assertEquals(CacheSelection.autoTargets(items, policy), CacheSelection.autoTargets(items, policy.copy(list = emptySet())))
    }

    @Test fun visibleListFiltersSearchesAndSorts() {
        val user = CacheSelection.visible(items, "com.milad.frostpro", CacheSelection.Filter.USER, "", CacheSelection.Sort.SIZE)
        assertEquals(listOf("com.big", "com.excluded", "com.mid", "com.tiny", "com.unknown"), user.map { it.pkg })
        assertEquals(listOf("com.sys"), CacheSelection.visible(items, "x", CacheSelection.Filter.SYSTEM, "", CacheSelection.Sort.SIZE).map { it.pkg })
        assertEquals(listOf("com.mid"), CacheSelection.visible(items, "x", CacheSelection.Filter.ALL, "mid", CacheSelection.Sort.NAME).map { it.pkg })
        val byName = CacheSelection.visible(items, "com.milad.frostpro", CacheSelection.Filter.ALL, "", CacheSelection.Sort.NAME).map { it.label }
        assertEquals(byName.sortedBy { it.lowercase() }, byName)
    }

    @Test fun selectedBytesAndRunOrder() {
        assertEquals(940_000_000L, CacheSelection.selectedBytes(items, setOf("com.big", "com.mid", "com.unknown")))
        assertEquals(listOf("com.big", "com.mid", "com.unknown"),
            CacheSelection.runOrder(listOf("com.unknown", "com.mid", "com.big"), items.associate { it.pkg to it.cacheBytes }))
    }

    @Test fun bulkActionsWorkOnTheVisibleList() {
        val visible = listOf("com.big", "com.mid")
        assertEquals(setOf("com.big", "com.mid", "com.sys"), PickerSelection.selectAll(setOf("com.sys"), visible))
        assertEquals(setOf("com.sys"), PickerSelection.deselectAll(setOf("com.sys", "com.big"), visible))
        assertEquals(setOf("com.sys", "com.mid"), PickerSelection.invert(setOf("com.sys", "com.big"), visible))
    }

    // ---- size formatting ----------------------------------------------------------------------------------------

    private val en = SizeFormat.Units("KB", "MB", "GB")
    private val fa = SizeFormat.Units("کیلوبایت", "مگابایت", "گیگابایت")

    @Test fun sizesInEnglish() {
        assertEquals("0\u00A0MB", SizeFormat.format(0, Locale.US, en))
        assertEquals("1\u00A0KB", SizeFormat.format(12, Locale.US, en))
        assertEquals("640\u00A0KB", SizeFormat.format(640_000, Locale.US, en))
        assertEquals("2.5\u00A0MB", SizeFormat.format(2_500_000, Locale.US, en))
        assertEquals("48\u00A0MB", SizeFormat.format(48_400_000, Locale.US, en))
        assertEquals("1.2\u00A0GB", SizeFormat.format(1_234_000_000, Locale.US, en))
        assertEquals("1\u00A0GB", SizeFormat.format(960_000_000, Locale.US, en))
        assertEquals("0\u00A0MB", SizeFormat.format(-5, Locale.US, en))
    }

    @Test fun sizesInPersianUsePersianDigits() {
        val s = SizeFormat.format(1_234_000_000, Locale.forLanguageTag("fa"), fa)
        assertEquals("۱٫۲\u00A0گیگابایت", s)
        assertEquals("۴۸\u00A0مگابایت", SizeFormat.format(48_400_000, Locale.forLanguageTag("fa"), fa))
        assertFalse(s.any { it in '0'..'9' })
    }

    // ---- verification -------------------------------------------------------------------------------------------

    @Test fun verifyBySizeDrop() {
        assertEquals(CacheVerify.Verdict.Ok(50_000_000), CacheVerify.verdict(50_000_000, 0, final = false))
        assertEquals(CacheVerify.Verdict.Ok(49_000_000), CacheVerify.verdict(50_000_000, 1_000_000, final = false))
        assertEquals(CacheVerify.Verdict.NotYet, CacheVerify.verdict(50_000_000, 50_000_000, final = false))
        assertNull(CacheVerify.verdict(50_000_000, 50_000_000, final = true))
        assertEquals(CacheVerify.Verdict.Ok(300_000, CacheText.REBUILT), CacheVerify.verdict(5_000_000, 4_700_000, final = true))
        assertEquals(CacheVerify.Verdict.Ok(-1, CacheText.UNVERIFIED), CacheVerify.verdict(null, null, final = false))
        assertEquals(CacheVerify.Verdict.Ok(0, CacheText.NOTHING), CacheVerify.verdict(0, 0, final = false))
    }

    @Test fun freedHistoryMessageRoundTrips() {
        assertEquals(123_456L, CacheText.freedOf(CacheText.freed(123_456)))
        assertEquals(9L, CacheText.freedOf(CacheText.freed(9) + " · " + CacheText.REBUILT))
        assertNull(CacheText.freedOf("cache size did not change"))
    }

    // ---- VPN (1.1.0 log: 11 "VPN still connected" on apps that were not running) --------------------------------

    @Test fun vpnOfAnotherAppIsANoteNotAFailure() {
        // amnezia / hiddify / sagernet were not running (greyed button) while v2rayNG's VPN was up
        val v = VpnFacts.verdict(stopped = false, wasRunning = false, vpnStillUp = true, isAlwaysOn = null, retried = false)
        assertNull(v.failure)
        assertEquals(RunControl.VPN_OTHER_APP, v.note)
        assertFalse(v.retry)
        // really stopped (flag set) but a VPN is still up → someone else's
        assertEquals(RunControl.VPN_OTHER_APP, VpnFacts.verdict(true, true, true, null, false).note)
        // running, not reported stopped: one more try, then a warning (Always-on / restarted), not a red row
        assertTrue(VpnFacts.verdict(false, true, true, null, false).retry)
        val after = VpnFacts.verdict(false, true, true, null, true)
        assertNull(after.failure)
        assertEquals(RunControl.VPN_RECONNECTED, after.note)
        // the VPN dropped → this app's
        assertEquals(RunControl.VPN_DOWN, VpnFacts.verdict(false, true, false, null, false).note)
        // known Always-on VPN app → still a failure with the fix in the message
        assertEquals(RunControl.VPN_ALWAYS_ON, VpnFacts.verdict(false, true, true, true, false).failure)
    }
}
