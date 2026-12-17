package com.milad.frostpro.engine

import com.milad.frostpro.engine.a11y.CacheScreens
import com.milad.frostpro.engine.a11y.Labels
import com.milad.frostpro.engine.a11y.NodeDump
import com.milad.frostpro.engine.a11y.XmlScreens
import com.milad.frostpro.engine.a11y.walk
import com.milad.frostpro.engine.cache.CacheLabels
import com.milad.frostpro.engine.cache.CacheSafety
import com.milad.frostpro.engine.cache.CacheSelection
import com.milad.frostpro.engine.cache.CacheSelection.TrialFacts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.1: fixes from the user's HyperOS 2 (redwood, system locale fa) log. */
class Fixes131Test {
    private val l = CacheLabels.builtin()
    private val names = setOf("Frost Dummy Cache")
    private val pkg = "com.milad.frostpro.dummy.cache"
    private val zw = "\u200C"

    // ---- Persian normalisation -------------------------------------------------------------------------------

    @Test fun persianSpellingsNormaliseToTheSameLabel() {
        val forms = listOf("پاک کردن حافظه پنهان", "پاک${zw}کردن حافظهٔ پنهان", "پاك كردن حافظه\u0654 پنهان", "پاک  کردن\u00A0حافظۀ پنهان",
            "\u200Fپاک کردن حافظه پنهان؟", "پاککردن حافظه پنهان")
        for (f in forms) assertTrue("cache label not recognised: '$f'", CacheSafety.isClearCacheTarget(f, l))
        assertEquals(Labels.norm("داده ها"), Labels.norm("داده${zw}ها"))
        assertEquals(Labels.norm("همه"), Labels.norm("همهٔ"))
    }

    @Test fun persianDataWordingIsNeverATarget() {
        val danger = listOf("پاک${zw}کردن داده${zw}ها", "پاك كردن همه\u200Cی داده\u200Cها", "پاک کردن اطلاعات", "پاک کردن همه اطلاعات",
            "پاک کردن حافظه پنهان و داده ها", "پاک کردن همهٔ حافظه پنهان", "پاک${zw}کردن فضای ذخیره${zw}سازی", "حذف داده${zw}ها",
            "پاک کردن داده", "Clear data", "Clear storage", "Clear all data", "مدیریت فضا")
        for (d in danger) assertFalse("must never be pressed as clear cache: '$d'", CacheSafety.isClearCacheTarget(d, l))
        assertTrue(CacheSafety.mentionsAll(Labels.norm("پاک${zw}کردن همهٔ داده${zw}ها")))
        assertTrue(CacheSafety.mentionsAll(Labels.norm("پاک کردن همه${zw}ی داده ها")))
        assertTrue(CacheSafety.isDataDanger("پاک کردن اطلاعات", l))
    }

    @Test fun persianDialogsAreJudgedSafely() {
        assertEquals(CacheSafety.DialogAction.CANCEL,
            CacheSafety.dialogAction(listOf("پاک${zw}کردن همهٔ داده${zw}ها؟", "همه فایل ها و تنظیمات حذف می شوند"), listOf("تأیید"), l))
        assertEquals(CacheSafety.DialogAction.CONFIRM, CacheSafety.dialogAction(listOf("حافظهٔ پنهان پاک شود؟"), listOf("تأیید"), l))
        assertEquals(CacheSafety.DialogAction.CANCEL, CacheSafety.dialogAction(listOf("حافظه پنهان پاک شود؟"), listOf("پاک کردن اطلاعات"), l))
    }

    // ---- Persian HyperOS fixtures ----------------------------------------------------------------------------

    @Test fun faAppInfoFindsTheClearDataMenuWithHalfSpaceAndArabicKaf() {
        val p = CacheScreens.page(XmlScreens.load("hyperos2_fa_app_info.xml"), names, emptySet(), pkg, l)!!
        assertTrue(p.identity)
        assertNotNull("«پاک‌کردن داده‌ها» menu", p.opener)
        assertNull(p.direct)
    }

    @Test fun faAppInfoFindsTheMenuWhenTheLabelIsOnlyADescription() {
        val p = CacheScreens.page(XmlScreens.load("hyperos2_fa_app_info_desc.xml"), names, emptySet(), pkg, l)!!
        assertNotNull("menu with content-desc only", p.opener)
    }

    @Test fun faSheetPicksOnlyTheCacheRow() {
        val ws = XmlScreens.load("hyperos2_fa_clear_data_sheet.xml")
        val scan = CacheScreens.sheet(ws, ws[0].root.windowId, l)
        assertTrue("scan: $scan", scan is CacheScreens.SheetScan.Pick)
        val t = (scan as CacheScreens.SheetScan.Pick).target
        assertEquals("پاك كردن حافظهٔ پنهان", t.node.text.toString())
        var danger = false
        t.node.walk(50) { n -> (n.text ?: n.desc)?.let { if (CacheSafety.isDataDanger(it, l)) danger = true } }
        assertFalse("the pressed row holds data wording", danger)
        // the same sheet as a dialog: never confirmed (it still lists "all data")
        val d = CacheScreens.dialog(ws, l)!!
        assertEquals(CacheSafety.DialogAction.CANCEL, d.action)
        assertTrue(d.cacheRow)
        assertNull(d.positive)
    }

    @Test fun faSheetWithManageSpaceIsSkippedWithoutPressing() {
        val ws = XmlScreens.load("hyperos2_fa_manage_space_sheet.xml")
        assertEquals(CacheScreens.SheetScan.ManageSpace, CacheScreens.sheet(ws, ws[0].root.windowId, l))
        val rows = listOf("پاک کردن همه داده ها" to true, "مدیریت فضا" to true, "لغو" to true)
        assertEquals(CacheSafety.Sheet.ManageSpace, CacheSafety.sheet(rows, l))
    }

    @Test fun faSheetWithOnlyInformationWordingIsOnlyData() {
        val ws = XmlScreens.load("hyperos2_fa_only_data_sheet.xml")
        assertEquals(CacheScreens.SheetScan.OnlyData, CacheScreens.sheet(ws, ws[0].root.windowId, l))
    }

    @Test fun sheetInsideABottomSheetContainerOfTheSameWindowIsRead() {
        // the HyperOS dialog drawn into App info's own window, wrapped in a Material bottom sheet container id
        val ws = XmlScreens.load("hyperos2_dialog_in_app_window.xml")
        val scan = CacheScreens.sheet(ws, ws[0].root.windowId, l)
        assertTrue("scan: $scan", scan is CacheScreens.SheetScan.Pick)
        assertTrue(CacheScreens.DIALOG_CONTAINER_IDS.contains("id/design_bottom_sheet"))
    }

    // ---- node dump --------------------------------------------------------------------------------------------

    @Test fun nodeDumpIsCompactAndMasksNumbers() {
        val ws = XmlScreens.load("hyperos2_fa_clear_data_sheet.xml")
        val dump = NodeDump.format("clear-cache option not found", pkg, ws, listOf("com.android.systemui/3"))
        assertTrue(dump, dump.contains("reason: clear-cache option not found"))
        assertTrue(dump, dump.contains("RadioButton #text1 \"پاك كردن حافظهٔ پنهان\""))
        assertTrue(dump, dump.contains("pkg=com.miui.securitycenter"))
        assertTrue(dump, dump.contains("other windows: com.android.systemui/3"))
        assertFalse("digits must be masked: $dump", dump.contains("12.6") || dump.contains("Version 1.0"))
        assertTrue(dump, dump.contains("\"##.# MB\""))
        assertEquals("abcdefghijklmnopqrstuvwxyzabcdef…", NodeDump.safe("abcdefghijklmnopqrstuvwxyzabcdefghij"))
        assertEquals("Version #.#", NodeDump.safe("Version 1.0"))
        assertEquals("۱".map { if (it.isDigit()) '#' else it }.joinToString(""), NodeDump.safe("۱"))
    }

    // ---- test-run app -------------------------------------------------------------------------------------------

    private fun f(p: String, mb: Long, system: Boolean = false, launchable: Boolean = true, manage: Boolean = false) =
        p to TrialFacts(p, mb * 1024 * 1024, system, launchable, manage)

    @Test fun trialPicksANormalUserAppWithARealCache() {
        val facts = mapOf(
            f("com.ludashi.dualspaci", 300), f("com.ludashi.superboost", 200), f("com.app.withmanage", 150, manage = true),
            f("com.android.chrome", 120, system = true), f("org.telegram.messenger", 90), f("com.tiny.app", 1),
            f("com.no.launcher", 100, launchable = false),
        )
        val order = facts.keys.sortedByDescending { facts[it]!!.cacheBytes }
        assertEquals("org.telegram.messenger", CacheSelection.trialPick(order, facts, emptySet()))
        // never the excluded ones
        assertEquals("org.telegram.messenger", CacheSelection.trialPick(order, facts, setOf("com.android.settings")))
        assertTrue(CacheSelection.isCloner("com.ludashi.dualspaci"))
        assertTrue(CacheSelection.isCloner("com.lbe.parallel.intl"))
        assertFalse(CacheSelection.isCloner("org.telegram.messenger"))
    }

    @Test fun trialFallsBackToSmallNormalAppsThenAnything() {
        val small = mapOf(f("com.ludashi.dualspaci", 300), f("com.tiny.app", 2), f("com.tinier.app", 1))
        assertEquals("com.tiny.app", CacheSelection.trialPick(small.keys.toList(), small, emptySet()))
        val onlyCloner = mapOf(f("com.ludashi.dualspaci", 300))
        assertEquals("com.ludashi.dualspaci", CacheSelection.trialPick(onlyCloner.keys.toList(), onlyCloner, emptySet()))
        assertNull(CacheSelection.trialPick(emptyList(), emptyMap(), emptySet()))
    }

    // ---- VPN ------------------------------------------------------------------------------------------------------

    @Test fun vpnOwnerGuess() {
        val vpnApps = setOf("com.v2ray.ang", "com.wireguard.android", "net.openvpn.openvpn", "com.security.suite")
        // the connected one keeps a foreground service
        assertEquals(setOf("com.v2ray.ang"), VpnFacts.ownerGuess(true, vpnApps, fgs = setOf("com.v2ray.ang", "com.spotify.music"),
            notStopped = setOf("com.v2ray.ang", "com.wireguard.android"), alwaysOn = null))
        // Android told us the owner
        assertEquals(setOf("com.wireguard.android"), VpnFacts.ownerGuess(true, vpnApps, setOf("com.v2ray.ang"), vpnApps, null, setOf("com.wireguard.android")))
        // VPN up, no usage facts: every VPN app that is not stopped is kept (safe side)
        assertEquals(setOf("com.v2ray.ang", "com.wireguard.android"),
            VpnFacts.ownerGuess(true, vpnApps, emptySet(), setOf("com.v2ray.ang", "com.wireguard.android", "com.other"), null))
        // always-on app
        assertTrue("net.openvpn.openvpn" in VpnFacts.ownerGuess(true, vpnApps, setOf("com.v2ray.ang"), setOf("com.v2ray.ang"), "net.openvpn.openvpn"))
        // VPN not visible (split tunnelling) but a VPN app holds a foreground service: still kept
        assertEquals(setOf("com.v2ray.ang"), VpnFacts.ownerGuess(false, vpnApps, setOf("com.v2ray.ang"), setOf("com.v2ray.ang"), null))
        // no VPN, no VPN service running: nothing kept
        assertTrue(VpnFacts.ownerGuess(false, vpnApps, setOf("com.spotify.music"), setOf("com.v2ray.ang"), null).isEmpty())
    }

    @Test fun boostKeepsTheConnectedVpnEvenWhenVpnAppsAreNotBusy() {
        val now = 1_000_000L
        val apps = listOf(
            BoostTargets.Candidate("com.v2ray.ang", false, false, true, now),
            BoostTargets.Candidate("org.telegram.messenger", false, false, true, now),
            BoostTargets.Candidate("com.android.vending", false, false, true, now),
            BoostTargets.Candidate("com.google.android.gms", false, false, true, now),
        )
        val base = BoostTargets.Policy(self = "com.milad.frostpro", busy = setOf("com.v2ray.ang"), usedSince = now - 10, vpn = setOf("com.v2ray.ang"))
        // 1.3.0 behaviour (keep off): the VPN app is a target even though it is busy
        assertTrue("com.v2ray.ang" in BoostTargets.selectDetailed(apps, base).targets)
        val sel = BoostTargets.selectDetailed(apps, base.copy(keepVpn = setOf("com.v2ray.ang")))
        assertFalse("com.v2ray.ang" in sel.targets)
        assertEquals(listOf("com.v2ray.ang"), sel.keptVpn)
        assertTrue("com.v2ray.ang" in sel.skippedBusy)
        // Play Store / Play services are never Boost targets
        assertFalse("com.android.vending" in sel.targets)
        assertFalse("com.google.android.gms" in sel.targets)
        assertTrue("org.telegram.messenger" in sel.targets)
    }

    // ---- messengers ---------------------------------------------------------------------------------------------

    @Test fun messengerSuggestions() {
        val installed = listOf("org.telegram.messenger", "org.telegram.plus", "com.whatsapp", "ir.eitaa.messenger", "com.spotify.music",
            "xyz.nextalone.nagram", "org.thunderdog.challegram")
        val s = Messengers.suggest(installed, exceptions = setOf("com.whatsapp"))
        assertTrue("org.telegram.messenger" in s)
        assertTrue("org.telegram.plus" in s)
        assertTrue("ir.eitaa.messenger" in s)
        assertTrue("xyz.nextalone.nagram" in s)
        assertFalse("already an exception", "com.whatsapp" in s)
        assertFalse("com.spotify.music" in s)
    }

    // ---- exit reasons -------------------------------------------------------------------------------------------

    @Test fun swipeUpCleanIsRecognisedAsRecentsCleanup() {
        assertTrue(ExitHints.killedFromRecents("SwipeUpClean"))
        assertTrue(ExitHints.killedFromRecents("OneKeyClean"))
        assertFalse(ExitHints.killedFromRecents("crash"))
        assertFalse(ExitHints.killedFromRecents(null))
    }
}
