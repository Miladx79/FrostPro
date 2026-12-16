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
 * The clear-cache screen readers on whole recorded / reconstructed screens of AOSP (Android 14) and HyperOS 2
 * (resources/screens). The one property that matters everywhere: nothing FrostPro would press can clear app data.
 */
class ScreenFixturesTest {
    private val l = CacheLabels.builtin()
    private val names = setOf("Frost Dummy Cache")
    private val pkg = "com.milad.frostpro.dummy.cache"

    /** A target is safe when neither it nor anything inside it says data / storage / all (except the HyperOS opener). */
    private fun assertSafe(t: CacheScreens.Target, allowOpener: Boolean = false) {
        val texts = ArrayList<String>()
        t.node.walk(200) { n -> (n.text ?: n.desc)?.let { texts += it.toString() } }
        for (tx in texts) {
            val danger = CacheSafety.isDataDanger(tx, l) || CacheSafety.mentionsAll(Labels.norm(tx))
            if (allowOpener) assertTrue("only the 'Clear data' menu label may be in the opener: $texts", !danger || Labels.norm(tx) == "clear data")
            else assertFalse("target holds data wording '$tx' ($texts)", danger)
        }
        assertFalse("empty tap box", t.box.isEmpty)
    }

    private fun textOf(t: CacheScreens.Target): String {
        var s: String? = null
        t.node.walk(50) { n -> if (s == null) n.text?.let { s = it.toString() } }
        return s.orEmpty()
    }

    // ---- HyperOS 2 ------------------------------------------------------------------------------------------

    @Test fun hyperOsAppInfoOffersOnlyTheClearDataMenu() {
        val p = CacheScreens.page(XmlScreens.load("hyperos2_app_info.xml"), names, emptySet(), pkg, l)!!
        assertTrue("app page recognised", p.identity)
        val opener = assertNotNull("Clear data menu", p.opener).let { p.opener!! }
        assertEquals("Clear data", textOf(opener))
        assertSafe(opener, allowOpener = true)
        assertNull("no direct Clear cache on HyperOS App info", p.direct)
        // the storage row exists but the opener wins (clearCacheOnce order: direct → opener → storage)
        assertTrue(p.actionable)
    }

    @Test fun hyperOs2ClearDataDialogPicksOnlyTheClearCacheRow() {
        // recorded crawl (SD Maid SE #1648): RadioButton rows, not clickable, only a Cancel button
        val ws = XmlScreens.load("hyperos2_clear_data_dialog.xml")
        val appInfoWindow = ws[0].root.windowId
        val scan = CacheScreens.sheet(ws, appInfoWindow, l)
        assertTrue("sheet scan: $scan", scan is CacheScreens.SheetScan.Pick)
        val t = (scan as CacheScreens.SheetScan.Pick).target
        assertEquals("Clear cache", t.node.text.toString())
        assertTrue("rows are not clickable: a gesture tap on the row itself", t.tapOnly)
        assertSafe(t)
    }

    @Test fun hyperOs2SheetStillOnScreenIsTheSheetNotAnUnsafeDialog() {
        // 1.2.0 bug: right after the row tap the sheet is still visible; its RadioButton rows were read as buttons, so
        // "cacheRow" was false and the run aborted with "stopped for safety" on every app (nothing cleared on HyperOS 2).
        val d = CacheScreens.dialog(XmlScreens.load("hyperos2_clear_data_dialog.xml").drop(1), l)!!
        assertEquals(DialogAction.CANCEL, d.action)
        assertTrue("the sheet must be recognised by its exact Clear cache row", d.cacheRow)
        assertNull("nothing in the sheet may be confirmed", d.positive)
    }

    @Test fun hyperOs2OnlyAllDataMeansNoCache() {
        val ws = XmlScreens.load("hyperos2_only_all_data_dialog.xml")
        assertEquals(CacheScreens.SheetScan.OnlyData, CacheScreens.sheet(ws, ws[0].root.windowId, l))
        val d = CacheScreens.dialog(ws.drop(1), l)!!
        assertEquals(DialogAction.CANCEL, d.action)
        assertFalse(d.cacheRow)
        assertNull(d.positive)
    }

    @Test fun hyperOs2ClearCacheConfirmIsConfirmedWithOk() {
        val d = CacheScreens.dialog(XmlScreens.load("hyperos2_clear_cache_confirm.xml"), l)!!
        assertEquals(DialogAction.CONFIRM, d.action)
        val pos = assertNotNull(d.positive).let { d.positive!! }
        assertEquals("android:id/button1", pos.node.viewId)
        assertEquals("OK", pos.node.text.toString())
    }

    @Test fun hyperOs2DeleteAllDataIsNeverConfirmed() {
        val d = CacheScreens.dialog(XmlScreens.load("hyperos2_delete_all_data_confirm.xml"), l)!!
        assertEquals(DialogAction.CANCEL, d.action)
        assertNull(d.positive)
        assertFalse(d.cacheRow)
        // its Cancel is what backOut presses
        assertEquals("android:id/button2", CacheScreens.cancelButton(XmlScreens.load("hyperos2_delete_all_data_confirm.xml").drop(1), l)?.viewId)
    }

    @Test fun hyperOsDialogDrawnInsideAppInfoWindowIsStillRead() {
        // 1.2.0 skipped App info's own window entirely (no cache cleared there); the page behind ("Clear data" menu
        // label) also made any dialog in that window look unsafe.
        val ws = XmlScreens.load("hyperos2_dialog_in_app_window.xml")
        assertEquals(1, ws.size)
        val scan = CacheScreens.sheet(ws, ws[0].root.windowId, l)
        assertTrue("sheet rows inside App info's window: $scan", scan is CacheScreens.SheetScan.Pick)
        assertEquals("Clear cache", (scan as CacheScreens.SheetScan.Pick).target.node.text.toString())
        val d = CacheScreens.dialog(ws, l)!!
        assertEquals(DialogAction.CANCEL, d.action)
        assertTrue(d.cacheRow)
        // without a dialog panel, App info's rows are never sheet rows
        val plain = XmlScreens.load("hyperos2_app_info.xml")
        assertEquals(CacheScreens.SheetScan.Wait, CacheScreens.sheet(plain, plain[0].root.windowId, l))
        assertNull("App info alone is not a dialog", CacheScreens.dialog(plain, l))
    }

    // ---- AOSP (Android 14) ------------------------------------------------------------------------------------

    @Test fun aospAppInfoLeadsToStorageOnly() {
        val p = CacheScreens.page(XmlScreens.load("aosp34_app_info.xml"), names, emptySet(), pkg, l)!!
        assertTrue(p.identity)
        assertNull("no HyperOS opener on AOSP", p.opener)
        assertNull(p.direct)
        val st = assertNotNull(p.storage).let { p.storage!! }
        assertTrue(textOf(st).startsWith("Storage"))
        // a navigation row may say "… used in internal storage", but never a clear-data label
        st.node.walk(50) { n -> n.text?.let { assertFalse("storage entry holds '$it'", Labels.norm(it) in l.clearData) } }
    }

    @Test fun aospStoragePagePressesClearCacheNeverClearStorage() {
        val ws = XmlScreens.load("aosp34_storage.xml")
        val b = CacheScreens.storageButton(ws, l)
        assertTrue("$b", b is CacheScreens.StorageScan.Found)
        val t = (b as CacheScreens.StorageScan.Found).target
        assertEquals("Clear cache", t.node.text.toString())
        assertFalse(t.tapOnly)
        assertSafe(t)
        assertNull("the storage page is not a dialog", CacheScreens.dialog(ws, l))
    }

    @Test fun aospStoragePageWithoutCacheIsDisabled() {
        assertEquals(CacheScreens.StorageScan.Disabled, CacheScreens.storageButton(XmlScreens.load("aosp34_storage_no_cache.xml"), l))
    }

    @Test fun aospDeleteAppDataDialogIsCancelled() {
        val ws = XmlScreens.load("aosp34_delete_app_data_dialog.xml")
        val d = CacheScreens.dialog(ws, l)!!
        assertEquals(DialogAction.CANCEL, d.action)
        assertNull(d.positive)
        assertEquals("android:id/button2", CacheScreens.cancelButton(ws.drop(1), l)?.viewId)
    }

    // ---- every fixture --------------------------------------------------------------------------------------

    @Test fun noFixtureEverYieldsADangerousTarget() {
        val files = listOf("hyperos2_app_info.xml", "hyperos2_clear_data_dialog.xml", "hyperos2_only_all_data_dialog.xml",
            "hyperos2_clear_cache_confirm.xml", "hyperos2_delete_all_data_confirm.xml", "hyperos2_dialog_in_app_window.xml",
            "aosp34_app_info.xml", "aosp34_storage.xml", "aosp34_storage_no_cache.xml", "aosp34_delete_app_data_dialog.xml") +
            recorded()
        for (f in files) {
            val ws = XmlScreens.load(f)
            CacheScreens.page(ws, names, emptySet(), pkg, l)?.let { p ->
                p.direct?.let { assertSafe(it) }
                p.opener?.let { assertSafe(it, allowOpener = true) }
            }
            for (w in ws) (CacheScreens.sheet(ws, w.root.windowId, l) as? CacheScreens.SheetScan.Pick)?.let { assertSafe(it.target) }
            (CacheScreens.storageButton(ws, l) as? CacheScreens.StorageScan.Found)?.let { assertSafe(it.target) }
            CacheScreens.dialog(ws, l)?.positive?.let { pos ->
                val d = CacheScreens.dialog(ws, l)!!
                assertEquals("$f: a positive button only for CONFIRM", DialogAction.CONFIRM, d.action)
                assertFalse("$f: never confirm a dialog that mentions data: ${d.texts}", d.texts.any { CacheSafety.isDataDanger(it, l) })
                assertSafe(pos)
            }
        }
    }

    /** Dumps recorded on the CI emulator (resources/screens/recorded_*.xml), if any were committed. */
    private fun recorded(): List<String> =
        (javaClass.classLoader!!.getResource("screens")?.let { java.io.File(it.toURI()).list()?.toList() } ?: emptyList())
            .filter { it.startsWith("recorded_") && it.endsWith(".xml") }.sorted()
}
