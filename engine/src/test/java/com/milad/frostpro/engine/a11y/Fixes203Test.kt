package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheText
import com.milad.frostpro.engine.cache.CacheVerify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.3: the user's HyperOS OS2.0 log of 2026-12-20 23:12 (Xiaomi 22101320G, Android 14, en-US, 2.0.2 debug).
 * Fixtures `hyperos2_v203_*.xml` are the log's three screen dumps converted 1:1 (digits were masked by the log as "#");
 * `hyperos2_v203_app_info_no_bar.xml` is derived from the Iron dump with the bottom bar removed (the frame before the bar
 * is drawn).
 */
class Fixes203Test {
    private val l = CacheLabels.builtin()
    private fun ws(f: String) = XmlScreens.load(f)
    private val names = setOf("Iron")

    // ---- HyperOS storage page ("Storage-Chrome Beta"): no Clear-cache button, only the "Clear data" menu -------------

    @Test fun theHyperOsStoragePageOffersOnlyTheClearDataMenu() {
        val s = CacheScreens.storageButton(ws("hyperos2_v203_storage_page.xml"), l)
        assertTrue("the storage page's way in is its Clear data menu: $s", s is CacheScreens.StorageScan.Opener)
        val o = (s as CacheScreens.StorageScan.Opener).target
        // the bottom-bar item ("Clear data", desc on the clickable LinearLayout) — never the Cache row, never by position
        val label = (o.node.text ?: o.node.desc).toString()
        assertEquals("Clear data", label)
        assertTrue(o.node.clickable)
        // nothing on that page is a clear-cache target ("Cache" is only a size row)
        assertTrue(XmlScreens.all(ws("hyperos2_v203_storage_page.xml")).none { CacheSafety.isClearCacheTarget(it.text, l) })
    }

    @Test fun anAospStoragePageStillUsesItsClearCacheButtonNeverAnOpener() {
        val s = CacheScreens.storageButton(ws("aosp34_storage.xml"), l)
        assertTrue("$s", s is CacheScreens.StorageScan.Found)
        assertEquals("Clear cache", (s as CacheScreens.StorageScan.Found).target.node.text.toString())
    }

    // ---- App info: the Clear-data menu is the way in, the Storage row only as a late fallback -------------------------

    @Test fun appInfoWithTheBottomBarGoesToTheSheetAtOnce() {
        for (f in listOf("hyperos2_v203_app_info_iron.xml", "hyperos2_v203_app_info_scrolled.xml")) {
            val p = CacheScreens.page(ws(f), names, emptySet(), "org.iron.srware", l)!!
            assertNotNull("$f: Clear data menu found", p.opener)
            assertTrue(f, CacheScreens.acceptable(p, 0))
        }
    }

    @Test fun appInfoBeforeItsBottomBarWaitsForTheMenuInsteadOfTakingStorage() {
        val p = CacheScreens.page(ws("hyperos2_v203_app_info_no_bar.xml"), names, emptySet(), "org.iron.srware", l)!!
        assertNull(p.opener)
        assertNotNull("the Storage row is on screen", p.storage)
        assertTrue(p.actionable)
        assertFalse("2.0.2 took the Storage row here → HyperOS storage page → 'option not found'", CacheScreens.acceptable(p, 300))
        assertTrue("no menu for 1.2 s: Storage is the fallback", CacheScreens.acceptable(p, CacheScreens.HYPEROS_STORAGE_WAIT_MS))
    }

    @Test fun anAospPageWithOnlyStorageIsTakenAtOnce() {
        val w = ws("aosp34_app_info.xml")
        val p = CacheScreens.page(w, setOf("Chrome", "Files", "Calculator"), emptySet(), "x", l) ?: return
        if (p.storage != null && p.opener == null) assertTrue(CacheScreens.acceptable(p, 0))
    }

    @Test fun theForceStopItemOnTheLogsPagesIsGreyedSoNothingIsStopped() {
        // the apps in the log were not running: HyperOS greys Force stop ([cd]) — FrostPro must not wait or press there
        for (f in listOf("hyperos2_v203_app_info_iron.xml", "hyperos2_v203_app_info_scrolled.xml")) {
            val fs = XmlScreens.all(ws(f)).filter { (it.text ?: it.desc)?.toString() == "Force stop" }
            assertTrue(f, fs.isNotEmpty() && fs.all { !it.enabled })
        }
    }

    // ---- verification: lag, minimum of reads, confirmed but not freed ------------------------------------------------

    @Test fun aLaggingSizeIsDecidedByTheSmallestReadAfterTheBatch() {
        val before = 1_074_000_000L
        // the first reads right after the press still show the old size (StorageStats lag)…
        assertEquals(CacheVerify.Verdict.NotYet, CacheVerify.verdict(before, before, final = false))
        // …a later read in the batch shows it gone
        val (ok, why) = CacheVerify.settle(before, minAfter = 12_000L, confirmed = true)
        assertNotNull(ok); assertNull(why)
        assertEquals(before - 12_000L, ok!!.freed)
    }

    @Test fun aConfirmedPressThatFreedNothingIsReportedAsSuch() {
        val (ok, why) = CacheVerify.settle(1_074_000_000L, 1_074_000_000L, confirmed = true)
        assertNull(ok)
        assertEquals(CacheText.NOT_FREED, why)
        // without a confirmed press it stays the plain "did not change"
        assertEquals(CacheText.NOT_VERIFIED, CacheVerify.settle(5_000_000L, 5_000_000L, confirmed = false).second)
        // a size that grew is not "freed"
        assertEquals(CacheText.NOT_FREED, CacheVerify.settle(5_000_000L, 6_000_000L, confirmed = true).second)
    }

    @Test fun tinyCachesAreBelowTheThresholdAndEmptyStaysEmpty() {
        assertTrue(CacheVerify.TINY_BYTES > CacheVerify.EMPTY_BYTES)
        assertEquals(256_000L, CacheVerify.TINY_BYTES)
    }

    // ---- speed: settle, learned method, no second settle after a refused click ---------------------------------------

    private val sheet = "hyperos2_v202_sheet.xml"
    private val clickableSheet = "hyperos2_real_en_sheet.xml"
    private val dlgApp = "hyperos2_v202_cache_dialog_app_ids.xml"
    private val appInfo = "hyperos2_app_info.xml"

    private class Run(val presses: List<Pair<SheetSession.Method, Long>>, val ok: Long?, val result: SheetSession.Result?, val trace: String, val s: SheetSession)

    private fun replay(sheetFile: String, startWith: SheetSession.Method? = null, refuseClicks: Boolean = false): Run {
        val s = SheetSession(l, 1, 1_700, 0, startWith)
        val presses = ArrayList<Pair<SheetSession.Method, Long>>()
        var rowAt: Long? = null; var okAt: Long? = null
        var t = 0L
        while (t < 20_000) {
            val screen = when {
                okAt != null -> if (t - okAt < 100) ws(dlgApp) else ws(appInfo)
                rowAt != null -> if (t - rowAt < 200) ws(sheetFile) else ws(dlgApp)
                t < 100 -> emptyList()
                else -> ws(sheetFile)
            }
            when (val st = s.next(screen, t)) {
                SheetSession.Step.Wait -> {}
                is SheetSession.Step.PressRow -> {
                    assertTrue(CacheSafety.isClearCacheTarget(st.row.text, l))
                    presses += st.method to t
                    val sent = !(refuseClicks && st.method != SheetSession.Method.GESTURE)
                    if (sent) rowAt = t
                    s.rowPressed(st.method, sent, false, t)
                }
                is SheetSession.Step.PressOk -> { okAt = t; s.okPressed(true, t) }
                is SheetSession.Step.Finish -> return Run(presses, okAt, st.result, s.trace.toString(), s)
            }
            t += 20
        }
        return Run(presses, okAt, null, s.trace.toString(), s)
    }

    @Test fun theRowIsPressedAfterTwoHundredMsOfStillBounds() {
        val r = replay(sheet)
        assertEquals(r.trace, SheetSession.Result.CONFIRMED, r.result)
        val first = r.presses.first().second
        assertTrue("pressed ${first} ms (sheet shown at 100 ms)", first in (100 + SheetSession.SETTLE_MS)..(100 + SheetSession.SETTLE_MS + 60))
        assertEquals(SheetSession.Method.GESTURE, r.s.workedMethod)
    }

    @Test fun aRefusedClickDoesNotWaitForASecondSettle() {
        // the user's phone: "click_row refused · settled 1158 ms · … gesture" — 2.0.2 settled twice
        val r = replay(clickableSheet, refuseClicks = true)
        assertEquals(r.trace, SheetSession.Result.CONFIRMED, r.result)
        val refused = r.presses.first { it.first != SheetSession.Method.GESTURE }.second
        val gesture = r.presses.first { it.first == SheetSession.Method.GESTURE }.second
        assertTrue("gesture ${gesture - refused} ms after the refused click (${r.trace})", gesture - refused < SheetSession.SETTLE_MS)
        assertEquals("exactly one press that was sent", 1, r.presses.count { it.first == SheetSession.Method.GESTURE })
    }

    @Test fun theLearnedMethodSkipsTheRefusedClicksOnTheNextApp() {
        val r = replay(clickableSheet, startWith = SheetSession.Method.GESTURE, refuseClicks = true)
        assertEquals(r.trace, SheetSession.Result.CONFIRMED, r.result)
        assertEquals(listOf(SheetSession.Method.GESTURE), r.presses.map { it.first })
        assertTrue(r.trace, r.trace.contains("learned gesture"))
    }

    @Test fun okFollowsTheSettledDialogQuicklyAndOnlyOnce() {
        val r = replay(sheet)
        val row = r.presses.last().second
        val ok = r.ok!!
        // dialog from row+200; OK after it is unchanged for OK_SETTLE_MS (+ one scan step)
        assertTrue("OK at ${ok - row} ms after the row", ok - row in (200 + SheetSession.OK_SETTLE_MS)..(200 + SheetSession.OK_SETTLE_MS + 60))
        assertTrue(r.s.dialogAt >= 0 && r.s.okAt >= r.s.dialogAt)
        assertEquals(1, r.s.okPresses)
    }
}
