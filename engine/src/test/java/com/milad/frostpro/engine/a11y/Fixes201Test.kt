package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheSafety.DialogAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.1: the real HyperOS OS2.0 "Clear data" sheet (Clear all data / Clear cache / Cancel) and the "Clear cache?"
 * confirmation from the user's Xiaomi 22101320G (Android 14) dumps, in English and Persian, plus RTL dialogs where OK and
 * Cancel swap places on screen. Rules: only the row whose own text is exactly the cache label is ever pressed; a gesture
 * never targets bounds that overlap a data row; the confirm dialog is identified by its cache title and its positive
 * button by id / exact word — never by position.
 */
class Fixes201Test {
    private val l = CacheLabels.builtin()

    private fun pick(file: String): CacheScreens.SheetScan.Pick {
        val ws = XmlScreens.load(file)
        val appInfo = ws.last().root.windowId // windows are listed topmost first; App info is below the sheet
        val s = CacheScreens.sheet(ws, appInfo, l)
        assertTrue("$file: $s", s is CacheScreens.SheetScan.Pick)
        return s as CacheScreens.SheetScan.Pick
    }

    @Test fun englishSheetPicksOnlyTheExactClearCacheRow() {
        val p = pick("hyperos2_real_en_sheet.xml")
        assertEquals("Clear cache", p.row.text.toString())
        assertEquals(Box(33, 1813, 1047, 1967), p.row.box)
        // the legacy target is the row itself (clickable TextView in a ListView), never the list
        assertEquals("Clear cache", p.target.node.text.toString())
        assertFalse(p.target.tapOnly)
        // dangers: the sheet title "Clear data" and the "Clear all data" row
        assertTrue(p.dangers.contains(Box(33, 1659, 1047, 1813)))
        assertTrue(p.dangers.contains(Box(132, 1548, 948, 1615)))
        // the gesture point is the row's own centre, outside "Clear all data"
        val pt = CacheScreens.safeTapPoint(p.row.box, p.dangers)!!
        assertEquals(540 to 1890, pt)
        assertFalse(Box(33, 1659, 1047, 1813).contains(pt.first, pt.second))
        // no clickable ancestor without data wording (the list also holds "Clear all data")
        assertNull(p.ancestor)
    }

    @Test fun persianSheetPicksOnlyTheExactClearCacheRow() {
        for (f in listOf("hyperos2_real_fa_sheet.xml", "hyperos2_real_fa_sheet_variant.xml")) {
            val p = pick(f)
            val n = Labels.norm(p.row.text!!)
            assertTrue("$f: picked '${p.row.text}'", CacheSafety.isClearCacheTarget(p.row.text, l))
            assertFalse("$f: never a data row", CacheSafety.isDataDanger(p.row.text, l) || CacheSafety.mentionsAll(n))
            assertEquals(Box(33, 1813, 1047, 1967), p.row.box)
            assertEquals("$f", 540 to 1890, CacheScreens.safeTapPoint(p.row.box, p.dangers))
            assertTrue("$f: «همه داده‌ها» row is a danger box", p.dangers.contains(Box(33, 1659, 1047, 1813)))
        }
    }

    @Test fun persianNormalisationFoldsZwnjArabicLettersAndHamza() {
        for (t in listOf("پاک‌سازی حافظه پنهان", "پاکسازی حافظه پنهان", "پاک سازی حافظهٔ پنهان", "پاك‌سازي حافظه پنهان", "پاك‌كردن حافظهٔ پنهان", "پاک کردن حافظه‌ی پنهان"))
            assertTrue(t, CacheSafety.isClearCacheTarget(t, l))
        for (t in listOf("پاک‌سازی همه داده‌ها", "پاك كردن همهٔ داده‌ها", "پاک‌سازی داده‌ها", "پاک کردن داده‌ها", "همه داده‌ها حذف شوند؟"))
            assertFalse(t, CacheSafety.isClearCacheTarget(t, l))
    }

    @Test fun gestureIsRefusedWhenTheRowOverlapsADataRow() {
        val clearAll = Box(33, 1659, 1047, 1813)
        assertNull(CacheScreens.safeTapPoint(Box(33, 1700, 1047, 1900), listOf(clearAll))) // overlaps
        assertNull(CacheScreens.safeTapPoint(Box(33, 1600, 1047, 1900), listOf(clearAll))) // contains it
        assertNull(CacheScreens.safeTapPoint(Box.EMPTY, emptyList()))
        assertNull(CacheScreens.safeTapPoint(Box(10, 10, 12, 12), emptyList())) // too small to aim at
        // touching edges only (the real sheet: 1813 is both rows' edge) is fine
        assertEquals(540 to 1890, CacheScreens.safeTapPoint(Box(33, 1813, 1047, 1967), listOf(clearAll)))
    }

    @Test fun clickableAncestorWithDataWordingIsNeverUsed() {
        // a clickable list item that holds the cache label and a "Clear all data" text
        val p = pick("hyperos2_real_en_sheet.xml")
        val list = p.row.parent!!
        assertEquals("android.widget.ListView", list.className.toString())
        var hasData = false
        list.walk { c -> if (c.text?.let { CacheSafety.isDataDanger(it, l) } == true) hasData = true }
        assertTrue(hasData)
        assertNull(CacheScreens.safeAncestor(p.row, l))
    }

    @Test fun theSheetItselfIsNeverConfirmed() {
        for (f in listOf("hyperos2_real_en_sheet.xml", "hyperos2_real_fa_sheet.xml", "hyperos2_real_fa_sheet_variant.xml")) {
            val d = CacheScreens.dialog(XmlScreens.load(f), l)!!
            assertEquals(f, DialogAction.CANCEL, d.action)
            assertTrue("$f: recognised as the sheet (waited out, never pressed)", d.cacheRow)
            assertNull(d.positive)
            assertFalse(d.cacheTitle)
        }
    }

    @Test fun englishClearCacheConfirmIsPressedById() {
        val d = CacheScreens.dialog(XmlScreens.load("hyperos2_real_en_confirm.xml"), l)!!
        assertEquals(DialogAction.CONFIRM, d.action)
        assertTrue(d.cacheTitle)
        assertEquals("Clear cache?", d.title)
        assertEquals("android:id/button1", d.positive!!.node.viewId)
        assertEquals("OK", d.positive!!.node.text.toString())
    }

    @Test fun rtlPersianConfirmIsPressedByIdAndWordNotPosition() {
        // OK («تأیید» / «باشه») is on the LEFT and Cancel («لغو») on the RIGHT — the reverse of English.
        for (f in listOf("hyperos2_real_fa_confirm_rtl.xml", "hyperos2_real_fa_confirm_rtl_miuix.xml", "hyperos2_real_fa_confirm_rtl_noid.xml")) {
            val d = CacheScreens.dialog(XmlScreens.load(f), l)!!
            assertEquals(f, DialogAction.CONFIRM, d.action)
            assertTrue("$f: title «${d.title}» is cache wording", d.cacheTitle)
            val pos = assertNotNull(f, d.positive).let { d.positive!! }
            val word = Labels.norm(pos.node.text!!)
            assertTrue("$f: pressed '$word'", word == Labels.norm("تأیید") || word == Labels.norm("باشه"))
            assertFalse("$f: never Cancel", Labels.hasLabel(Labels.CANCEL, word))
            assertTrue("$f: the positive is the left button here", pos.box.left < 540)
            // the Cancel FrostPro would press to leave is the «لغو» one, by id or word, wherever it sits
            val cancel = CacheScreens.cancelButton(XmlScreens.load(f), l)!!
            assertEquals("لغو", cancel.text.toString())
            assertTrue(cancel.box.left > 540)
        }
    }

    @Test fun swappedPositionsDoNotChangeTheChoice() {
        // the same dialog in LTR and RTL picks the same *button* (by id / word), at opposite positions
        val en = CacheScreens.dialog(XmlScreens.load("hyperos2_real_en_confirm.xml"), l)!!.positive!!
        val fa = CacheScreens.dialog(XmlScreens.load("hyperos2_real_fa_confirm_rtl.xml"), l)!!.positive!!
        assertEquals(en.node.viewId, fa.node.viewId)
        assertTrue(en.box.left > 540 && fa.box.left < 540)
    }

    @Test fun deleteAllDataIsCancelledInEnglishAndRtlPersian() {
        for (f in listOf("hyperos2_real_en_delete_all_data.xml", "hyperos2_real_fa_delete_all_data_rtl.xml")) {
            val ws = XmlScreens.load(f)
            val d = CacheScreens.dialog(ws, l)!!
            assertEquals(f, DialogAction.CANCEL, d.action)
            assertNull(f, d.positive)
            assertFalse(d.cacheTitle)
            val cancel = CacheScreens.cancelButton(ws, l)!!
            assertTrue("$f: ${cancel.viewId}", CacheScreens.isNegativeId(cancel.viewId))
        }
    }

    @Test fun cacheTitlesAreExact() {
        for (t in listOf("Clear cache?", "حافظه پنهان پاک شود؟", "حافظهٔ پنهان پاک شود؟", "حافظه پنهان برنامه پاک‌سازی شود؟", "حافظه پنهان پاك شود؟"))
            assertTrue(t, CacheSafety.isCacheTitle(t, l))
        for (t in listOf("Delete all data?", "Clear data", "همه داده‌ها حذف شوند؟", "پاک‌سازی داده‌ها", "Clear all cache and data?", "Clear all cache?", ""))
            assertFalse(t, CacheSafety.isCacheTitle(t, l))
    }

    @Test fun buttonIdsAreMatchedWhateverThePrefix() {
        assertTrue(CacheScreens.isPositiveId("android:id/button1"))
        assertTrue(CacheScreens.isPositiveId("miuix:id/button1"))
        assertFalse(CacheScreens.isPositiveId("android:id/button2"))
        assertFalse(CacheScreens.isPositiveId("android:id/button11"))
        assertTrue(CacheScreens.isNegativeId("miuix:id/button2"))
        // an app's own button ids are not dialog buttons (AOSP storage page: button1 = Clear storage, button2 = Clear cache)
        assertFalse(CacheScreens.isPositiveId("com.android.settings:id/button1"))
        assertFalse(CacheScreens.isNegativeId("com.android.settings:id/button2"))
        assertFalse(CacheScreens.isNegativeId(null))
    }

    @Test fun newFixturesYieldNoDangerousTarget() {
        val files = listOf("hyperos2_real_en_sheet.xml", "hyperos2_real_fa_sheet.xml", "hyperos2_real_fa_sheet_variant.xml",
            "hyperos2_real_en_confirm.xml", "hyperos2_real_fa_confirm_rtl.xml", "hyperos2_real_fa_confirm_rtl_miuix.xml",
            "hyperos2_real_fa_confirm_rtl_noid.xml", "hyperos2_real_en_delete_all_data.xml", "hyperos2_real_fa_delete_all_data_rtl.xml")
        for (f in files) {
            val ws = XmlScreens.load(f)
            for (w in ws) (CacheScreens.sheet(ws, w.root.windowId, l) as? CacheScreens.SheetScan.Pick)?.let { p ->
                assertTrue(f, CacheSafety.isClearCacheTarget(p.row.text, l))
                p.target.node.walk(200) { n -> (n.text ?: n.desc)?.let { assertFalse("$f: $it", CacheSafety.isDataDanger(it, l)) } }
            }
            CacheScreens.dialog(ws, l)?.let { d ->
                if (d.positive != null) {
                    assertEquals(f, DialogAction.CONFIRM, d.action)
                    assertTrue(f, d.cacheTitle)
                    assertFalse(f, d.texts.any { CacheSafety.isDataDanger(it, l) })
                }
            }
        }
    }
}
