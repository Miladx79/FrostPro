/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * The settle-then-press approach for the HyperOS "Clear data" sheet follows SD Maid SE — Copyright (C) darken
 * (d4rken-org) and contributors (https://github.com/d4rken-org/sdmaid-se, app-tool-appcleaner/.../specs/hyperos/
 * HyperOsSpecs.kt), licensed under the GNU General Public License v3.0.
 * GPL-3.0-or-later.
 */
package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety

/**
 * 2.0.2: the HyperOS clear-cache sheet as a pure state machine (no Android calls, unit-tested with the user's screen
 * dumps). The service ([FrostAccessibilityService]) scans the screen, calls [next] and does what it says; after a press
 * it reports back with [rowPressed] / [okPressed].
 *
 *     sheet (Clear all data / Clear cache / Cancel)  --settled-->  press the exact "Clear cache" row ONCE
 *        --> "Clear cache?" (title exactly cache wording, may be in the SAME window / panel)  --settled-->  OK once
 *
 * Why (real HyperOS OS2.0 log, 2026-12-19): the press on the row worked, but the "Clear cache?" dialog that followed
 * was taken for the sheet (its title "Clear cache?" normalises to the row's label "Clear cache"), so 2.0.1 said "the row
 * did not react", pressed Cancel and pressed the row again on the retry; once a frame of the sheet fading out
 * (title "Clear data", only Cancel) was taken for a data dialog. Rules here:
 *  - the row is pressed again **only** when the sheet is still on screen exactly as before for the whole reaction wait
 *    and no other dialog ever appeared ([dialogSeen]); a gesture cancelled by a finger of the user is retried that way;
 *  - a dialog whose title is exactly cache wording is a cache dialog, never a data dialog;
 *  - a data dialog is acted on only when it can confirm (has an OK / button1) and stayed the same for two scans
 *    ≥ [DATA_STABLE_MS] apart — and then it is only ever **cancelled**;
 *  - OK is pressed only when it is visible (not sliding in), enabled, found by id or exact word, and its bounds did not
 *    move for [OK_SETTLE_MS] — never by position.
 */
class SheetSession(
    private val l: CacheLabels,
    private val openerWindowId: Int,
    private val confirmWaitMs: Long,
    private val start: Long,
    /**
     * 2.0.3: the press that made the sheet react on the previous app of this run ([workedMethod]); the session starts
     * with it, so a phone whose row refuses ACTION_CLICK (the user's HyperOS: "click_row refused") does not pay a refused
     * click and a second settle on every app. The gesture is still sent only to [CacheScreens.safeTapPoint].
     */
    private val startWith: Method? = null,
) {
    enum class Method { CLICK_ROW, CLICK_ANCESTOR, GESTURE }

    sealed interface Step {
        data object Wait : Step
        /** Press the exact cache row with [method]; [point] = the gesture point (row centre, checked against data rows). */
        class PressRow(val method: Method, val row: UiNode, val ancestor: UiNode?, val point: Pair<Int, Int>?) : Step
        /** Press the "Clear cache?" dialog's positive button (by ACTION_CLICK on this node). */
        class PressOk(val button: UiNode) : Step
        class Finish(val result: Result, val backOut: Boolean) : Step
    }

    enum class Result {
        /** OK pressed on a cache-titled dialog. */
        CONFIRMED,
        /** The sheet closed and no confirmation came: nothing more pressed (the size check decides). */
        NO_DIALOG,
        ROW_DID_NOT_RESPOND,
        /** A real data / "all" confirmation appeared: cancelled. */
        SAFETY_ABORT,
        /** A dialog that is neither cache nor data (or a cache title with data wording): cancelled, never confirmed. */
        DIALOG_UNKNOWN,
    }

    private enum class Phase { SETTLE, REACT, CONFIRM, AFTER_OK, DONE }

    private var phase = Phase.SETTLE
    private var phaseAt = start
    val trace = StringBuilder("sheet")

    /** Row presses sent (ACTION_CLICK accepted or gesture dispatched). */
    var rowPresses = 0
        private set
    var okPresses = 0
        private set

    private var lastRowBox: Box? = null
    private var rowSameSince = 0L
    private var methodIndex = 0
    private var gestureRetries = 0
    private var reactUntil = 0L
    private var pressedSheetBox: Box? = null
    /** Any dialog other than the sheet seen since the first press: the row is never pressed again. */
    private var dialogSeen = false
    private var dataSig: String? = null
    private var dataSince = 0L
    private var okBox: Box? = null
    private var okSameSince = 0L
    private var okRetries = 0
    private var noSheetSince = 0L
    private var pendingMethod: Method? = null
    private var lastSent: Method? = null
    /** 2.0.3: the row press that was followed by the cache dialog (null = none yet). */
    var workedMethod: Method? = null
        private set
    /** 2.0.3: ms from the session start: row settled / row pressed / cache dialog seen / OK sent. */
    var settledAt = -1L; private set
    var pressedAt = -1L; private set
    var dialogAt = -1L; private set
    var okAt = -1L; private set

    private fun enter(p: Phase, now: Long) { phase = p; phaseAt = now }

    private fun finish(r: Result, back: Boolean): Step.Finish {
        phase = Phase.DONE
        trace.append(" · ").append(r.name.lowercase())
        return Step.Finish(r, back)
    }

    /** A real data confirmation that stayed the same for two scans [DATA_STABLE_MS] apart (else null). */
    private fun stableData(ds: List<CacheScreens.Dialog>, now: Long): CacheScreens.Dialog? {
        val d = ds.firstOrNull { it.isDataConfirm }
        if (d == null) { dataSig = null; return null }
        if (d.signature != dataSig) { dataSig = d.signature; dataSince = now; return null }
        return if (now - dataSince >= DATA_STABLE_MS) d else null
    }

    fun next(windows: List<UiWindow>, now: Long): Step {
        if (phase == Phase.DONE) return Step.Finish(Result.NO_DIALOG, false)
        val ds = CacheScreens.dialogs(windows, l)
        val cacheDialog = ds.firstOrNull { it.isCacheConfirm }
        stableData(ds, now)?.let { trace.append(" · data dialog '").append(it.title?.take(24) ?: "?").append('\''); return finish(Result.SAFETY_ABORT, true) }
        val anyOther = ds.any { !it.cacheRow && (it.isCacheConfirm || it.isDataConfirm || (it.title != null && !it.isDataTitleOnlySheet())) }

        when (phase) {
            Phase.SETTLE -> {
                if (cacheDialog != null) { trace.append(" · cache dialog up"); dialogSeen = true; markDialog(now); enter(Phase.CONFIRM, now); return next(windows, now) }
                val pick = CacheScreens.sheet(windows, openerWindowId, l) as? CacheScreens.SheetScan.Pick
                if (pick == null) {
                    if (rowPresses > 0 || dialogSeen) { enter(Phase.REACT, now); return Step.Wait }
                    if (noSheetSince == 0L) noSheetSince = now
                    return if (now - noSheetSince > NO_SHEET_MS) finish(Result.NO_DIALOG, false) else Step.Wait
                }
                noSheetSince = 0L
                val b = pick.row.box
                if (b != lastRowBox || !pick.row.visible) { lastRowBox = b; rowSameSince = now }
                val settled = now - rowSameSince >= SETTLE_MS || now - phaseAt >= SETTLE_CAP_MS
                if (!settled) return Step.Wait
                if (rowPresses == 0 && pendingMethod == null && settledAt < 0) { settledAt = now - start; trace.append(" · settled ").append(now - start).append(" ms") }
                val method = pendingMethod ?: nextMethod(pick) ?: return finish(Result.ROW_DID_NOT_RESPOND, true)
                pendingMethod = null
                val point = if (method == Method.GESTURE) CacheScreens.safeTapPoint(pick.row.box, pick.dangers) else null
                if (method == Method.GESTURE && point == null) {
                    trace.append(" · gesture refused (row overlaps a data row)")
                    methodIndex = Method.entries.size
                    return finish(Result.ROW_DID_NOT_RESPOND, true)
                }
                pressedSheetBox = pick.row.box
                if (pressedAt < 0) pressedAt = now - start
                return Step.PressRow(method, pick.row, if (method == Method.CLICK_ANCESTOR) pick.ancestor else null, point)
            }
            Phase.REACT -> {
                if (cacheDialog != null) {
                    trace.append(" → cache dialog ").append(now - start).append(" ms")
                    dialogSeen = true; workedMethod = lastSent; markDialog(now); enter(Phase.CONFIRM, now); return next(windows, now)
                }
                if (anyOther) dialogSeen = true
                val pick = CacheScreens.sheet(windows, openerWindowId, l) as? CacheScreens.SheetScan.Pick
                val sheetUnchanged = pick != null && pick.row.box == pressedSheetBox && !dialogSeen
                if (pick == null) {
                    // the sheet is gone: the "Clear cache?" dialog may still be on its way — wait for it, press nothing
                    return if (now - phaseAt > confirmWaitMs + 1_500) finish(if (dialogSeen) Result.DIALOG_UNKNOWN else Result.NO_DIALOG, dialogSeen) else Step.Wait
                }
                if (now < reactUntil) return Step.Wait
                if (!sheetUnchanged) {
                    // something changed but it is not (yet) a cache dialog: never press the row again, wait it out
                    return if (now - phaseAt > confirmWaitMs + 1_500) finish(Result.DIALOG_UNKNOWN, true) else Step.Wait
                }
                trace.append(" → no reaction")
                // the same sheet, untouched, for the whole wait: next way of pressing (fresh scan, settled again)
                lastRowBox = null
                enter(Phase.SETTLE, now)
                return Step.Wait
            }
            Phase.CONFIRM -> {
                if (now - phaseAt > confirmWaitMs + 3_000) return finish(if (cacheDialog == null) Result.NO_DIALOG else Result.DIALOG_UNKNOWN, cacheDialog != null)
                if (cacheDialog == null) {
                    val gone = ds.none { it.title != null && !it.isDataTitleOnlySheet() } && CacheScreens.sheet(windows, openerWindowId, l) !is CacheScreens.SheetScan.Pick
                    if (gone && noSheetSince == 0L) noSheetSince = now
                    if (!gone) noSheetSince = 0L
                    // the dialog went away on its own before OK: nothing more is pressed, the size check decides
                    return if (gone && now - noSheetSince > GONE_MS) finish(Result.NO_DIALOG, false) else Step.Wait
                }
                noSheetSince = 0L
                if (cacheDialog.action != CacheSafety.DialogAction.CONFIRM) return Step.Wait // cache title but data wording / no OK: never pressed
                val ok = cacheDialog.positive ?: return Step.Wait
                if (!cacheDialog.positiveVisible || !ok.node.enabled) { okBox = null; return Step.Wait } // still sliding in ([h])
                if (ok.box != okBox) { okBox = ok.box; okSameSince = now; return Step.Wait }
                if (now - okSameSince < OK_SETTLE_MS) return Step.Wait
                return Step.PressOk(ok.node)
            }
            Phase.AFTER_OK -> {
                if (cacheDialog == null || now - phaseAt > AFTER_OK_MS) return finish(Result.CONFIRMED, false)
                return Step.Wait
            }
            Phase.DONE -> return Step.Finish(Result.NO_DIALOG, false)
        }
    }

    /** A dialog whose only title is the sheet's own data title and that cannot confirm (the sheet fading out). */
    private fun CacheScreens.Dialog.isDataTitleOnlySheet() = !canConfirm && !cacheTitle

    private fun markDialog(now: Long) { if (dialogAt < 0) dialogAt = now - start }

    private fun nextMethod(pick: CacheScreens.SheetScan.Pick): Method? {
        // 2.0.3: start with the press that worked on the previous app (only skips presses, never adds one)
        if (startWith != null && methodIndex == 0 && rowPresses == 0) {
            val i = Method.entries.indexOf(startWith)
            if (i > 0) { trace.append(" · learned ").append(startWith.name.lowercase()); methodIndex = i }
        }
        while (methodIndex < Method.entries.size) {
            val m = Method.entries[methodIndex]
            val ok = when (m) {
                Method.CLICK_ROW -> pick.row.clickable
                Method.CLICK_ANCESTOR -> pick.ancestor != null
                Method.GESTURE -> true
            }
            if (ok) return m
            trace.append(" · ").append(m.name.lowercase()).append(" n/a")
            methodIndex++
        }
        return null
    }

    /**
     * After a [Step.PressRow]: [sent] = ACTION_CLICK accepted / the gesture completed; [touchCancelled] = the gesture was
     * cancelled because a finger of the user touched the screen (the same gesture is tried again, only if the sheet is
     * still unchanged after the reaction wait).
     */
    fun rowPressed(method: Method, sent: Boolean, touchCancelled: Boolean, now: Long) {
        trace.append(" · ").append(method.name.lowercase()).append(
            when { sent -> " sent"; touchCancelled -> " cancelled by a touch"; else -> " refused" })
        if (sent || method == Method.GESTURE) { rowPresses++; lastSent = method }
        if (touchCancelled && method == Method.GESTURE && gestureRetries < 2) { gestureRetries++; pendingMethod = Method.GESTURE }
        else methodIndex = Method.entries.indexOf(method) + 1
        if (!sent && !touchCancelled && method != Method.GESTURE) {
            // ACTION_CLICK refused: nothing happened, next way at once. 2.0.3: the row was already settled — the next
            // scan still checks that its bounds are unchanged (else it settles again), but does not wait a second time.
            enter(Phase.SETTLE, now)
            return
        }
        reactUntil = now + if (method == Method.GESTURE) 1_800 else 1_200
        enter(Phase.REACT, now)
    }

    /** After a [Step.PressOk]: [sent] = ACTION_CLICK (or the gesture on the button itself) accepted. */
    fun okPressed(sent: Boolean, now: Long) {
        trace.append(" · ok ").append(if (sent) "sent" else "refused")
        if (sent) { okPresses++; if (okAt < 0) okAt = now - start; enter(Phase.AFTER_OK, now); return }
        if (okRetries++ < 1) { okBox = null; return }
        enter(Phase.AFTER_OK, now)
    }

    companion object {
        /**
         * The row's bounds unchanged this long (SD Maid SE: 500 ms debounce for this sheet; FrostPro 2.0.2: 400 ms).
         * 2.0.3: 200 ms — the scans are event-driven (every accessibility event + 40 ms), the sheet's slide-in moves the
         * row every frame, so 200 ms without a move is well past the animation; the press itself is unchanged and the
         * gesture point is still checked against every data row.
         */
        const val SETTLE_MS = 200L
        const val SETTLE_CAP_MS = 2_500L
        const val NO_SHEET_MS = 1_500L
        const val GONE_MS = 900L
        /** 2.0.3: 120 ms (was 200): OK must also be visible (not `[h]`, not sliding) and enabled before this counts. */
        const val OK_SETTLE_MS = 120L
        /** 2.0.3: after OK, the next app starts as soon as the dialog is gone, at the latest after this (was 1.5 s). */
        const val AFTER_OK_MS = 1_000L
        const val DATA_STABLE_MS = 250L
    }
}
