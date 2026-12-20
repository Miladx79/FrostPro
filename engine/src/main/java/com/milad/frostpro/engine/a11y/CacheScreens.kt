/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Portions adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se), licensed under the GNU General Public License v3.0.
 * GPL-3.0-or-later.
 */
package com.milad.frostpro.engine.a11y

import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety

/**
 * Reads the clear-cache screens (App info, the HyperOS "Clear data" sheet, the storage page, confirmation dialogs)
 * from node trees and says what may be pressed. Pure: no Android calls, no clicks. [FrostAccessibilityService] does the
 * waiting and pressing; the unit tests feed recorded AOSP / HyperOS window dumps (1.2.1, e2e work).
 *
 * The rules are [CacheSafety]'s (exact clear-cache labels only, data / storage / "all" wording refused, dialogs with
 * such wording cancelled).
 */
object CacheScreens {

    /** What to press: [node] itself, or a gesture tap on [box] when [tapOnly]. */
    class Target(val node: UiNode, val box: Box, val tapOnly: Boolean = false)

    /** What the app's page offers for the cache (one scan). */
    class Page(
        val identity: Boolean, val stale: Boolean, val busy: Boolean, val window: String?,
        val opener: Target?, val direct: Target?, val directDisabled: Boolean,
        val storage: Target?, val manageSpaceOnly: Boolean, val texts: List<String>,
        /** 1.3.0: the HyperOS "Clear data" menu is there but greyed out (system apps): it can never open. */
        val openerDisabled: Boolean = false,
    ) {
        val actionable get() = opener != null || direct != null || directDisabled || storage != null || manageSpaceOnly || openerDisabled
    }

    /**
     * 2.0.3 (real HyperOS log 2026-12-20, Chrome Beta / Iron): App info's list (with its "Storage" row) can be on screen a
     * moment before the bottom bar with "Clear data". Taking the Storage row then led to HyperOS's storage page, which
     * has no Clear-cache button ("clear-cache option not found (storage page)"). In the HyperOS Security app the
     * "Clear data" menu is the way in; the Storage row is used only when no menu showed up for [HYPEROS_STORAGE_WAIT_MS].
     */
    fun acceptable(p: Page, sinceMs: Long): Boolean {
        if (!p.actionable) return false
        val hyperOs = p.window in CacheSafety.SHEET_PACKAGES
        if (hyperOs && p.opener == null && !p.openerDisabled && p.direct == null && !p.directDisabled && !p.manageSpaceOnly &&
            p.storage != null && sinceMs < HYPEROS_STORAGE_WAIT_MS) return false
        return true
    }

    const val HYPEROS_STORAGE_WAIT_MS = 1_200L

    fun page(windows: List<UiWindow>, names: Set<String>, otherNames: Set<String>, pkg: String, l: CacheLabels): Page? {
        if (windows.isEmpty()) return null
        var identity = false; var other = false; var busy = false
        var opener: Target? = null; var openerDisabled = false; var direct: Target? = null; var directDisabled = false
        var storage: Target? = null; var manage = false
        val texts = ArrayList<String>()
        for (w in windows) {
            val root = w.root
            w.root.walk { n ->
                val text = n.text
                if (text != null && texts.size < 8 && text.length in 1..28) texts += text.toString()
                if (!identity && (text != null && Labels.isIdentity(text, names, pkg) ||
                        n.desc?.let { Labels.isIdentity(it, names, pkg) } == true)) identity = true
                if (!other && otherNames.isNotEmpty() && text != null && Labels.isIdentity(text, otherNames, "")) other = true
                if (!busy && text != null && text.length <= 30 && (text.contains("…") || text.contains("..."))) busy = true
                // 1.3.1: some HyperOS bottom-bar items carry their label only as a content description
                val label = text ?: n.desc
                if (label == null || !n.visible) return@walk
                when {
                    opener == null && !openerDisabled && CacheSafety.isSheetOpener(label, w.pkg, l) -> {
                        // 1.3.0: a greyed "Clear data" menu (HyperOS system apps) can never open: skip the app at once
                        // instead of waiting for the sheet until the deadline (SD Maid SE PR #2308).
                        val tgt = target(n, root, l, allowOpener = true)
                        if (!n.enabled || (tgt != null && !tgt.tapOnly && !tgt.node.enabled)) openerDisabled = true else opener = tgt
                    }
                    direct == null && !directDisabled && CacheSafety.isClearCacheTarget(label, l) -> {
                        val tgt = target(n, root, l)
                        if (tgt == null || !n.enabled || !tgt.node.enabled) directDisabled = true else direct = tgt
                    }
                    storage == null && CacheSafety.isStorageEntry(label, l) -> storage = target(n, root, l, navigation = true)
                    Labels.hasLabel(l.manageSpace, Labels.norm(label)) -> manage = true
                }
            }
        }
        return Page(identity, other && !identity, busy, windows.first().pkg, opener, direct, directDisabled,
            storage, manageSpaceOnly = manage && opener == null && direct == null && storage == null, texts, openerDisabled)
    }

    /**
     * The node to press for a label: the label itself when clickable, else a clickable parent (≤ 3 up) whose whole
     * subtree holds no data wording (a container that also holds "Clear storage" is never pressed), else a gesture
     * tap on the label's own centre.
     */
    fun target(n: UiNode, root: UiNode, l: CacheLabels, allowOpener: Boolean = false, navigation: Boolean = false): Target? {
        fun dangerIn(x: UiNode): Boolean {
            var hit = false
            x.walk(limit = 80) { c ->
                if (c == n) return@walk
                val tx = c.text ?: c.desc ?: return@walk
                // navigation rows may say "… used in internal storage": only a real clear-data label counts there
                if (if (navigation) Labels.hasLabel(l.clearData, Labels.norm(tx)) else CacheSafety.isDataDanger(tx, l)) hit = true
            }
            return hit
        }
        if (!allowOpener && !navigation && CacheSafety.isDataDanger(n.text, l)) return null
        if (n.clickable && !dangerIn(n)) return Target(n, n.box)
        var p = n.parent; var depth = 0
        while (p != null && depth < 3) {
            if (p.clickable) return if (dangerIn(p)) tapOnly(n) else Target(p, p.box)
            p = p.parent; depth++
        }
        return tapOnly(n)
    }

    private fun tapOnly(n: UiNode): Target? = n.box.let { if (it.isEmpty) null else Target(n, it, tapOnly = true) }

    /** The HyperOS sheet, one scan: which row to press (only an exact clear-cache row), data-only, or not there yet. */
    sealed interface SheetScan {
        /**
         * [target]: the legacy press target. 2.0.1: [row] = the node whose **own** text is exactly a clear-cache label,
         * [ancestor] = its nearest clickable ancestor (≤ 3 up) whose whole subtree holds no data / all wording (null when
         * there is none), [dangers] = the bounds of every data / "all" labelled node of the sheet (title "Clear data",
         * row "Clear all data", …). A gesture is only ever sent to [safeTapPoint] of [row] against [dangers].
         */
        class Pick(val target: Target, val row: UiNode, val ancestor: UiNode?, val dangers: List<Box>) : SheetScan
        data object OnlyData : SheetScan
        /** 1.3.1: a "Manage space" row and no cache row (the app manages its own storage). */
        data object ManageSpace : SheetScan
        data object Wait : SheetScan
    }

    /**
     * Rows of the sheet opened by the "Clear data" menu. The sheet is a new window on top of App info: rows of the
     * App-info window itself ([openerWindowId]) are never sheet rows.
     */
    fun sheet(windows: List<UiWindow>, openerWindowId: Int, l: CacheLabels): SheetScan {
        val rows = ArrayList<Pair<CharSequence, Boolean>>()
        val nodes = ArrayList<Pair<UiNode, UiNode>>()
        val dangers = ArrayList<Box>()
        for (w in windows) {
            // App info's own window: only rows inside a dialog drawn into that window (HyperOS can draw the sheet
            // there instead of in a window of its own), never the page's rows.
            val scanRoots = if (w.root.windowId == openerWindowId) dialogContainers(w.root) else listOf(w.root)
            for (r in scanRoots) r.walk(limit = 1500) { n ->
                val tx = n.text ?: n.desc ?: return@walk
                if (!n.visible) return@walk
                if (CacheSafety.isDataDanger(tx, l) || CacheSafety.mentionsAll(Labels.norm(tx))) dangers += n.box
                // 2.0.2: a dialog title is never a row ("Clear cache?" of the next dialog in the same window)
                if (n.viewId.orEmpty().endsWith("id/alertTitle")) return@walk
                rows += tx to n.enabled
                nodes += n to w.root
            }
        }
        return when (val d = CacheSafety.sheet(rows, l)) {
            is CacheSafety.Sheet.Pick -> {
                val (n, root) = nodes[d.index]
                target(n, root, l)?.let { SheetScan.Pick(it, n, safeAncestor(n, l), dangers) } ?: SheetScan.Wait
            }
            CacheSafety.Sheet.OnlyData -> SheetScan.OnlyData
            CacheSafety.Sheet.ManageSpace -> SheetScan.ManageSpace
            CacheSafety.Sheet.Wait -> SheetScan.Wait
        }
    }

    /**
     * 2.0.1: the nearest clickable ancestor (≤ 3 up) of the exact cache row [n] whose subtree holds no data / "all"
     * wording (a list that also holds "Clear all data" is never clicked), or null.
     */
    fun safeAncestor(n: UiNode, l: CacheLabels): UiNode? {
        var p = n.parent; var depth = 0
        while (p != null && depth < 3) {
            if (p.clickable) {
                var danger = false
                p.walk(limit = 120) { c ->
                    if (c == n) return@walk
                    val tx = c.text ?: c.desc ?: return@walk
                    if (CacheSafety.isDataDanger(tx, l) || CacheSafety.mentionsAll(Labels.norm(tx))) danger = true
                }
                return if (danger) null else p
            }
            p = p.parent; depth++
        }
        return null
    }

    /**
     * 2.0.1 gesture guard (pure; unit-tested): the point to tap for the exact cache row [row], or null when a tap is not
     * safe. The row must have a real size, must not overlap any data / "all" labelled node ([dangers]; rows that only
     * touch at an edge are fine), and the point (the row's centre) must be inside the row and outside every danger box.
     * No position / order / left-right logic: only the row's own bounds.
     */
    fun safeTapPoint(row: Box, dangers: List<Box>): Pair<Int, Int>? {
        if (row.isEmpty || row.right - row.left < 4 || row.bottom - row.top < 4) return null
        if (dangers.any { it.overlaps(row) }) return null
        val x = row.centerX; val y = row.centerY
        if (!row.contains(x, y) || dangers.any { it.contains(x, y) }) return null
        return x to y
    }

    /** The storage page's "Clear cache" button: found, greyed (no cache) or not on screen (yet). */
    sealed interface StorageScan {
        class Found(val target: Target) : StorageScan
        /**
         * 2.0.3: HyperOS's own storage page ("Storage-<app>": Total / App size / User data / Cache rows) has no Clear-cache
         * button, only the same "Clear data" menu as App info, which opens the same sheet (real dumps 2026-12-20,
         * Chrome Beta). [target] is that menu: only the sheet flow follows (exact "Clear cache" row, cache dialog).
         */
        class Opener(val target: Target) : StorageScan
        data object Disabled : StorageScan
        data object Missing : StorageScan
    }

    fun storageButton(windows: List<UiWindow>, l: CacheLabels): StorageScan {
        var found: Target? = null
        var disabled = false
        var opener: Target? = null
        for (w in windows) w.root.walk(limit = 1500) { n ->
            val lab = n.text ?: n.desc
            if (opener == null && lab != null && n.visible && n.enabled && CacheSafety.isSheetOpener(lab, w.pkg, l)) opener = target(n, w.root, l, allowOpener = true)
            val tx = n.text ?: return@walk
            if (found != null || !n.visible || !CacheSafety.isClearCacheTarget(tx, l)) return@walk
            val tgt = target(n, w.root, l)
            if (tgt == null || !n.enabled || !tgt.node.enabled) disabled = true else found = tgt
        }
        return when {
            found != null -> StorageScan.Found(found!!)
            disabled -> StorageScan.Disabled
            opener?.node?.enabled == true -> StorageScan.Opener(opener!!)
            else -> StorageScan.Missing
        }
    }

    /** A dialog / action sheet on screen and the decision for it. [positive] only when it may be pressed. */
    class Dialog(
        val action: CacheSafety.DialogAction, val positive: Target?, val cacheRow: Boolean, val texts: List<String>,
        /** 2.0.1: the dialog's title (alertTitle) is exactly cache wording ("Clear cache?", «حافظه پنهان پاک شود؟»). */
        val cacheTitle: Boolean = false,
        val title: String? = null,
        /** 2.0.2: has a button that could confirm (button1 / a non-cancel button). */
        val canConfirm: Boolean = false,
        /** 2.0.2: title + button texts, to see that the same dialog stayed on screen between two scans. */
        val signature: String = "",
        /** 2.0.2: [positive] is visible to the user (not still sliding in from below the screen). */
        val positiveVisible: Boolean = false,
        val titleId: Int = -1,
    ) {
        /** 2.0.2: a real data / "all" confirmation (never the sheet, never a cache-titled dialog). */
        val isDataConfirm get() = action == CacheSafety.DialogAction.CANCEL && !cacheRow && !cacheTitle && canConfirm
        /** 2.0.2: the HyperOS "Clear cache?" confirmation: its title is exactly cache wording. */
        val isCacheConfirm get() = cacheTitle && !cacheRow
    }

    /**
     * 2.0.1: the AlertDialog positive / negative button ids of the framework and of MIUI / MIUIX dialogs. Only these
     * prefixes: an app's own "button1" is not a dialog button (AOSP's storage page calls its *Clear storage* button
     * `com.android.settings:id/button1`).
     */
    private val DIALOG_BUTTON_PREFIXES = listOf("android:id/", "miuix:id/", "miui:id/")
    fun isPositiveId(id: String?) = id != null && DIALOG_BUTTON_PREFIXES.any { id == it + "button1" }
    fun isNegativeId(id: String?) = id != null && DIALOG_BUTTON_PREFIXES.any { id == it + "button2" }

    /** Ids that mark a dialog / action sheet window (AOSP AlertDialog, MIUIX). A Settings page never has them. */
    val DIALOG_IDS = listOf("android:id/alertTitle", "id/alertTitle", "id/action_sheet_root_view", "id/action_sheet_content")

    /**
     * Ids of the panel that holds a whole dialog / action sheet (AOSP and MIUIX AlertDialog, HyperOS 3 action sheet).
     * A dialog is judged only by what is inside its panel, so a dialog drawn into App info's own window is not mixed
     * up with the page behind it (whose "Clear data" menu label would otherwise make every dialog look unsafe).
     */
    val DIALOG_CONTAINER_IDS = listOf("id/parentPanel", "id/dialog_root_view", "id/action_sheet_root_view",
        // 1.3.1: Material / MIUIX bottom sheets and popup lists drawn into App info's own window
        "id/design_bottom_sheet", "id/bottom_sheet", "id/action_sheet", "id/select_dialog_listview", "id/popup_list")

    /** The outermost dialog panels in [root] (empty when it shows no dialog). */
    fun dialogContainers(root: UiNode): List<UiNode> {
        val out = ArrayList<UiNode>()
        val queue = ArrayDeque<UiNode>().apply { add(root) }
        var n = 0
        while (queue.isNotEmpty() && n < 2500) {
            val node = queue.removeFirst(); n++
            val id = node.viewId.orEmpty()
            if (DIALOG_CONTAINER_IDS.any { id.endsWith(it) }) { out += node; continue }
            for (i in 0 until node.childCount) node.child(i)?.let { queue.add(it) }
        }
        return out
    }

    /**
     * The first dialog-like window (one holding android:id/button1, an alert title or a MIUIX action sheet). Its texts
     * and non-cancel buttons decide ([CacheSafety.dialogAction]); the positive button is offered only for CONFIRM.
     */
    fun dialog(windows: List<UiWindow>, l: CacheLabels): Dialog? = dialogs(windows, l, first = true).firstOrNull()

    /** 2.0.2: every dialog / sheet on screen (a sheet fading out and the next dialog can be up at the same time). */
    fun dialogs(windows: List<UiWindow>, l: CacheLabels, first: Boolean = false): List<Dialog> {
        val out = ArrayList<Dialog>()
        for (w in windows) for (scope in dialogContainers(w.root).ifEmpty { listOf(w.root) }) {
            if (first && out.isNotEmpty()) return out
            var positive: UiNode? = null
            var isDialog = false
            var cacheRow = false
            var title: CharSequence? = null
            val texts = ArrayList<CharSequence>()
            val buttons = ArrayList<UiNode>()
            scope.walk(limit = 600) { n ->
                val id = n.viewId.orEmpty()
                if (isPositiveId(id)) { if (positive == null) positive = n; isDialog = true }
                if (DIALOG_IDS.any { id.endsWith(it) }) isDialog = true
                val tx = n.text ?: return@walk
                if (id.endsWith("id/alertTitle") && title == null) title = tx
                // an exact "Clear cache" row (HyperOS 2 draws the sheet's rows as RadioButtons): the sheet itself
                if (CacheSafety.isClearCacheTarget(tx, l) && !id.endsWith("id/alertTitle")) cacheRow = true
                if (isPositiveId(id) || isNegativeId(id) || DIALOG_BUTTON_PREFIXES.any { id == it + "button3" } ||
                    n.className?.toString()?.endsWith("Button") == true) { buttons += n; return@walk }
                texts += tx
            }
            if (!isDialog) continue
            // Cancel / negative buttons are not judged (they say "Cancel"); every other button is.
            val judged = buttons.filter { b ->
                !isNegativeId(b.viewId) && b.text?.let { Labels.hasLabel(l.cancel, Labels.norm(it)) || Labels.hasLabel(Labels.CANCEL, Labels.norm(it)) } != true
            }.mapNotNull { it.text }
            val action = CacheSafety.dialogAction(texts, judged, l)
            val shown = texts.map { it.toString() } + buttons.mapNotNull { it.text?.toString() }
            val titleOk = title?.let { CacheSafety.isCacheTitle(it, l) } == true
            // 2.0.2: a dialog that can confirm something (a button1 or any non-cancel button) — the HyperOS sheet fading
            // out (title "Clear data", only Cancel) cannot, a real "Delete all data?" dialog can.
            val canConfirm = positive != null || judged.isNotEmpty()
            val sig = (listOfNotNull(title?.toString()) + buttons.mapNotNull { it.text?.toString() }).joinToString("|")
            if (action != CacheSafety.DialogAction.CONFIRM) {
                out += Dialog(action, null, cacheRow, shown, titleOk, title?.toString(), canConfirm, sig, titleId = titleIdOf(scope))
                continue
            }
            // 2.0.1: the positive button only by its id (button1) or by an exact confirm word — never by its position
            // (RTL swaps Cancel / OK on screen; ids and words do not move).
            val pos = positive?.takeIf { it.enabled && (it.text == null || CacheSafety.isConfirmButton(it.text, l)) }
                ?: buttons.firstOrNull { it.enabled && !isNegativeId(it.viewId) && CacheSafety.isConfirmButton(it.text, l) }
                // 2.0.2: HyperOS's own MIUIX dialogs carry the app's id ("com.miui.securitycenter:id/button1"): taken only
                // inside a dialog panel whose title is exactly cache wording, and only with an exact confirm word.
                ?: if (titleOk) buttons.firstOrNull { it.enabled && it.viewId.orEmpty().endsWith(":id/button1") && CacheSafety.isConfirmButton(it.text, l) } else null
            out += Dialog(action, pos?.let { Target(it, it.box) }, cacheRow, shown, titleOk, title?.toString(), canConfirm, sig,
                positiveVisible = pos?.visible == true, titleId = titleIdOf(scope))
        }
        return out
    }

    private fun titleIdOf(scope: UiNode): Int = scope.windowId

    /** The Cancel button of a sheet / dialog (pressed to leave without confirming), or null → BACK. */
    fun cancelButton(windows: List<UiWindow>, l: CacheLabels): UiNode? {
        var cancel: UiNode? = null
        for (w in windows) w.root.walk(limit = 600) { n ->
            if (cancel != null) return@walk
            val id = n.viewId.orEmpty()
            val tx = n.text
            if (isNegativeId(id) || (tx != null && (Labels.hasLabel(l.cancel, Labels.norm(tx)) || Labels.hasLabel(Labels.CANCEL, Labels.norm(tx))) && n.clickable)) cancel = n
        }
        return cancel
    }
}
