package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheSafety.DialogAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.2: the user's HyperOS OS2.0 log of 2026-12-19 01:28 (Xiaomi 22101320G, Android 14, en-US, 2.0.1 debug): FrostPro's
 * gesture on the "Clear cache" row worked — every dump shows the "Clear cache?" dialog (`#alertTitle "Clear cache?"`,
 * `#button1 "OK"`, `#button2 "Cancel"`) — yet 2.0.1 reported "sheet row did not react", pressed Cancel and pressed the row
 * again on its retry; once the sliding dialog was reported as a data dialog. Cause: [Labels.norm] drops the "?", so the
 * title "Clear cache?" matched the row label "Clear cache" and the dialog was taken for the sheet.
 *
 * These tests replay the screens through [SheetSession] with a fake clock and count the presses.
 */
class Fixes202Test {
    private val l = CacheLabels.builtin()
    private fun ws(f: String) = XmlScreens.load(f)

    private val sheet = "hyperos2_v202_sheet.xml"
    private val sliding = "hyperos2_v202_sheet_sliding.xml"
    private val fading = "hyperos2_v202_sheet_fading.xml"
    private val dlgSliding = "hyperos2_v202_cache_dialog_sliding.xml"
    private val dlgApp = "hyperos2_v202_cache_dialog_app_ids.xml"
    private val dlgAndroid = "hyperos2_v202_cache_dialog_android_ids.xml"
    private val appInfo = "hyperos2_app_info.xml"
    private val opener = 1

    // ---- the screens one by one ------------------------------------------------------------------------------

    @Test fun aQuestionIsNeverAClearCacheTarget() {
        for (t in listOf("Clear cache?", "Clear cache ?", "پاک‌سازی حافظه پنهان؟", "清除缓存？", "Clear cache?\u200F"))
            assertFalse(t, CacheSafety.isClearCacheTarget(t, l))
        assertTrue(CacheSafety.isClearCacheTarget("Clear cache", l))
        assertTrue(CacheSafety.isCacheTitle("Clear cache?", l))
    }

    @Test fun theCacheDialogFromTheLogIsNotTheSheet() {
        for (f in listOf(dlgApp, dlgAndroid, dlgSliding, "hyperos2_real_en_confirm.xml")) {
            val w = ws(f)
            val s = CacheScreens.sheet(w, opener, l)
            assertFalse("$f: the title 'Clear cache?' is not a sheet row ($s)", s is CacheScreens.SheetScan.Pick)
            val d = CacheScreens.dialogs(w, l).single { it.title != null && it.title.startsWith("Clear cache") }
            assertTrue("$f: cache dialog", d.isCacheConfirm)
            assertFalse("$f: never a data dialog", d.isDataConfirm)
            assertFalse(f, d.cacheRow)
            assertEquals(f, DialogAction.CONFIRM, d.action)
            assertEquals(f, "OK", d.positive!!.node.text.toString())
        }
        // ids as on the phone (MIUIX built into the Security app) or the framework's: OK either way, by id / exact word
        assertTrue(CacheScreens.dialog(ws(dlgApp), l)!!.positive!!.node.viewId!!.endsWith(":id/button1"))
        assertEquals("android:id/button1", CacheScreens.dialog(ws(dlgAndroid), l)!!.positive!!.node.viewId)
    }

    @Test fun theSlidingDialogIsWaitedForNotPressed() {
        val d = CacheScreens.dialog(ws(dlgSliding), l)!!
        assertTrue(d.isCacheConfirm)
        assertFalse("buttons still sliding in [h]", d.positiveVisible)
        assertTrue(CacheScreens.dialog(ws(dlgApp), l)!!.positiveVisible)
    }

    @Test fun theFadingSheetIsNotADataDialog() {
        val d = CacheScreens.dialog(ws(fading), l)!!
        assertEquals(DialogAction.CANCEL, d.action) // its "Clear data" title is never confirmed…
        assertFalse("…but it cannot confirm anything, so it is not a data confirmation", d.isDataConfirm)
        // a real "Delete all data?" dialog is one
        assertTrue(CacheScreens.dialog(ws("hyperos2_real_en_delete_all_data.xml"), l)!!.isDataConfirm)
        assertTrue(CacheScreens.dialog(ws("hyperos2_real_fa_delete_all_data_rtl.xml"), l)!!.isDataConfirm)
    }

    @Test fun theSheetRowIsUnclickableSoTheGestureAimsAtItsOwnCentre() {
        val p = CacheScreens.sheet(ws(sheet), opener, l) as CacheScreens.SheetScan.Pick
        assertEquals("Clear cache", p.row.text.toString())
        assertFalse(p.row.clickable)
        assertEquals(540 to 1890, CacheScreens.safeTapPoint(p.row.box, p.dangers))
    }

    // ---- the whole flow, replayed ----------------------------------------------------------------------------

    private class Run(val rowPresses: List<Pair<SheetSession.Method, Long>>, val okPresses: List<String>, val result: SheetSession.Result?, val trace: String)

    /**
     * Drives a [SheetSession] every 50 ms. [screen] gives the screen at time t, knowing when the row / OK were pressed.
     * [rowOutcome] says what a row press did: (sent, cancelled by a touch).
     */
    private fun replay(
        screen: (t: Long, rowAt: Long?, okAt: Long?) -> List<UiWindow>,
        rowOutcome: (SheetSession.Method, Int) -> Pair<Boolean, Boolean> = { _, _ -> true to false },
        confirmWait: Long = 1_700,
    ): Run {
        val s = SheetSession(l, opener, confirmWait, 0)
        val rows = ArrayList<Pair<SheetSession.Method, Long>>()
        val oks = ArrayList<String>()
        var rowAt: Long? = null
        var okAt: Long? = null
        var t = 0L
        while (t < 30_000) {
            when (val st = s.next(screen(t, rowAt, okAt), t)) {
                SheetSession.Step.Wait -> {}
                is SheetSession.Step.PressRow -> {
                    assertTrue("only the exact cache row is ever pressed: ${st.row.text}", CacheSafety.isClearCacheTarget(st.row.text, l))
                    val (sent, touch) = rowOutcome(st.method, rows.size)
                    rows += st.method to t
                    if (sent) rowAt = t
                    s.rowPressed(st.method, sent, touch, t)
                }
                is SheetSession.Step.PressOk -> {
                    assertTrue("OK is visible when pressed", st.button.visible)
                    oks += st.button.text.toString()
                    okAt = t
                    s.okPressed(true, t)
                }
                is SheetSession.Step.Finish -> return Run(rows, oks, st.result, s.trace.toString())
            }
            t += 50
        }
        return Run(rows, oks, null, s.trace.toString())
    }

    /** The screens of the log: sheet slides in, settles; after the press it fades, the dialog slides in and settles. */
    private fun hyperOs(t: Long, rowAt: Long?, okAt: Long?, dialog: String = dlgApp): List<UiWindow> = when {
        okAt != null -> if (t - okAt < 150) ws(dialog) else ws(appInfo)
        rowAt != null -> when (t - rowAt) {
            in 0..99 -> ws(sheet)
            in 100..199 -> ws(fading)
            in 200..549 -> ws(dlgSliding)
            else -> ws(dialog)
        }
        t < 150 -> emptyList()
        t < 300 -> ws(sliding)
        else -> ws(sheet)
    }

    @Test fun exactlyOneRowPressAndOneOkPerApp() {
        for (d in listOf(dlgApp, dlgAndroid)) {
            val r = replay({ t, row, ok -> hyperOs(t, row, ok, d) })
            assertEquals("$d: ${r.trace}", SheetSession.Result.CONFIRMED, r.result)
            assertEquals("$d: exactly one press on the row: ${r.trace}", 1, r.rowPresses.size)
            assertEquals("$d: the unclickable row is tapped by gesture", SheetSession.Method.GESTURE, r.rowPresses.single().first)
            assertEquals("$d: exactly one OK: ${r.trace}", listOf("OK"), r.okPresses)
            // pressed only after the sheet stopped moving (shown at 150 ms, settled at 300 ms + 400 ms)
            assertTrue(r.trace, r.rowPresses.single().second >= 300 + SheetSession.SETTLE_MS)
        }
    }

    @Test fun okIsPressedOnlyAfterTheDialogSettled() {
        var okAtSeen = -1L
        var rowAtSeen = -1L
        replay({ t, row, ok -> if (row != null) rowAtSeen = row; if (ok != null) okAtSeen = ok; hyperOs(t, row, ok) })
        // the dialog is settled from rowAt + 550; OK needs it unchanged for OK_SETTLE_MS
        assertTrue("OK at ${okAtSeen - rowAtSeen} ms after the row", okAtSeen - rowAtSeen >= 550 + SheetSession.OK_SETTLE_MS)
    }

    @Test fun aDialogThatStaysSlidingIsNeverPressed() {
        val r = replay({ t, row, ok -> if (row != null && t - row > 150) ws(dlgSliding) else hyperOs(t, row, ok) })
        assertEquals(1, r.rowPresses.size)
        assertTrue(r.okPresses.isEmpty())
        assertEquals(r.trace, SheetSession.Result.DIALOG_UNKNOWN, r.result)
        assertFalse("never a data stop: ${r.trace}", r.trace.contains("data dialog"))
    }

    @Test fun theDialogInTheSameWindowAsTheSheetIsRecognised() {
        // the log's dialog came in window 632-style ids: the sheet's own window; nothing else on screen
        val r = replay({ t, row, ok -> hyperOs(t, row, ok) })
        assertTrue(r.trace, r.trace.contains("cache dialog"))
        assertFalse(r.trace, r.trace.contains("no reaction"))
    }

    @Test fun deleteAllDataAfterThePressIsOnlyEverCancelled() {
        for (f in listOf("hyperos2_real_en_delete_all_data.xml", "hyperos2_real_fa_delete_all_data_rtl.xml")) {
            val r = replay({ t, row, ok -> if (row != null && t - row >= 200) ws(f) else hyperOs(t, row, ok) })
            assertEquals("$f: ${r.trace}", SheetSession.Result.SAFETY_ABORT, r.result)
            assertTrue(f, r.okPresses.isEmpty())
            assertEquals(f, 1, r.rowPresses.size)
        }
    }

    @Test fun theFadingSheetAloneIsNoSafetyStop() {
        // sheet → fading frames for a while → cache dialog: confirmed, never aborted
        val r = replay({ t, row, ok ->
            when {
                ok != null -> if (t - ok < 150) ws(dlgApp) else ws(appInfo)
                row != null && t - row < 900 -> ws(fading)
                row != null -> ws(dlgApp)
                else -> ws(sheet)
            }
        })
        assertEquals(r.trace, SheetSession.Result.CONFIRMED, r.result)
        assertEquals(1, r.rowPresses.size)
    }

    @Test fun aRowThatDidNotReactIsPressedAgainOnlyWhileTheSheetStaysUnchanged() {
        // clickable row (HyperOS 2 early builds, 2.0.1 log): ACTION_CLICK "works" but nothing happens; then the gesture works
        val clickable = XmlScreens.load("hyperos2_real_en_sheet.xml")
        var last: SheetSession.Method? = null
        val r = replay({ t, row, ok ->
            when {
                ok != null -> if (t - ok < 150) ws(dlgApp) else ws(appInfo)
                last == SheetSession.Method.GESTURE && row != null && t - row > 300 -> ws(dlgApp)
                else -> clickable
            }
        }, rowOutcome = { m, _ -> last = m; true to false })
        assertEquals(r.trace, listOf(SheetSession.Method.CLICK_ROW, SheetSession.Method.GESTURE), r.rowPresses.map { it.first })
        val (click, gesture) = r.rowPresses.first() to r.rowPresses.last()
        assertTrue("the gesture only after the whole reaction wait: ${r.trace}", gesture.second - click.second >= 1_200)
        assertEquals(r.trace, SheetSession.Result.CONFIRMED, r.result)
        assertEquals(listOf("OK"), r.okPresses)
    }

    @Test fun noSecondPressOnceAnyDialogAppeared() {
        // after the press the sheet stays but a cache dialog shows up too (two windows): never a second row press
        val both = ws(sheet) + ws(dlgApp).map { UiWindow(it.root, it.pkg) }
        val r = replay({ t, row, ok -> when { ok != null -> ws(appInfo); row != null -> both; else -> ws(sheet) } })
        assertEquals(r.trace, 1, r.rowPresses.size)
        assertEquals(listOf("OK"), r.okPresses)
    }

    @Test fun aGestureCancelledByAFingerIsRetriedOnlyIfNothingHappened() {
        // first gesture cancelled by a touch, nothing changed → same gesture again; second works
        val r = replay({ t, row, ok -> hyperOs(t, row, ok) }, rowOutcome = { _, n -> if (n == 0) false to true else true to false })
        assertEquals(r.trace, listOf(SheetSession.Method.GESTURE, SheetSession.Method.GESTURE), r.rowPresses.map { it.first })
        assertEquals(SheetSession.Result.CONFIRMED, r.result)
    }

    @Test fun persianRtlCacheDialogIsConfirmedByIdOrWord() {
        for (f in listOf("hyperos2_real_fa_confirm_rtl.xml", "hyperos2_real_fa_confirm_rtl_miuix.xml", "hyperos2_real_fa_confirm_rtl_noid.xml")) {
            val r = replay({ t, row, ok -> when { ok != null -> ws(appInfo); row != null && t - row > 200 -> ws(f); else -> ws("hyperos2_real_fa_sheet.xml") } })
            assertEquals("$f: ${r.trace}", SheetSession.Result.CONFIRMED, r.result)
            assertEquals(f, 1, r.okPresses.size)
            val w = Labels.norm(r.okPresses.single())
            assertTrue("$f: $w", w == Labels.norm("تأیید") || w == Labels.norm("باشه"))
        }
    }
}
