package com.milad.frostpro.engine

import com.milad.frostpro.engine.BoostTargets.Candidate
import com.milad.frostpro.engine.BoostTargets.Policy
import com.milad.frostpro.engine.a11y.Labels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Regression tests for the 1.0.2 fixes (Xiaomi / HyperOS device report on 1.0.1). */
class Fixes102Test {

    // ---- B: App-info page recognised by the app's name in any language --------------------------------------

    @Test fun identityMatchesNameInAnotherLanguage() {
        // FrostPro in Persian, phone in English: App info shows "Bazaar", FrostPro knows «بازار» and "Bazaar".
        val names = setOf("بازار", "Bazaar")
        assertTrue(Labels.isIdentity("Bazaar", names, "com.farsitel.bazaar"))
        assertTrue(Labels.isIdentity("بازار", names, "com.farsitel.bazaar"))
        assertFalse(Labels.isIdentity("Storage", names, "com.farsitel.bazaar"))
    }

    @Test fun identityIgnoresZwnjBidiMarksAndArabicLetters() {
        val names = setOf("دیجی\u200Cکالا")
        assertTrue(Labels.isIdentity("\u200Fدیجی کالا", names, "com.digikala"))
        assertTrue(Labels.isIdentity("ديجي\u200Cكالا", names, "com.digikala")) // Arabic yeh / kaf
        assertTrue(Labels.isIdentity("com.digikala", names, "com.digikala"))
    }

    @Test fun shortNamesNeedAnExactMatch() {
        val names = setOf("بله", "Bale")
        assertTrue(Labels.isIdentity("بله", names, "ir.nasim"))
        assertTrue(Labels.isIdentity("Bale", names, "ir.nasim"))
        assertFalse(Labels.isIdentity("Balance", names, "ir.nasim"))
    }

    @Test fun cancelWordsAreRecognised() {
        val l = Labels(setOf(Labels.norm("Force stop")), setOf(Labels.norm("OK")), emptySet(), emptySet())
        assertTrue(l.isCancel("لغو"))
        assertTrue(l.isCancel("Cancel"))
        assertFalse(l.isCancel("تأیید"))
        assertTrue(Labels.norm("تأیید") == Labels.norm("تایید"))
    }

    // ---- A: VPN apps ---------------------------------------------------------------------------------------

    @Test fun vpnVerdicts() {
        // 1.2.0 rules (see Cache120Test for the log case)
        assertNull(VpnFacts.verdict(stopped = true, wasRunning = true, vpnStillUp = false, isAlwaysOn = null, retried = false).failure)
        assertNull(VpnFacts.verdict(stopped = true, wasRunning = true, vpnStillUp = true, isAlwaysOn = false, retried = false).failure) // someone else's VPN
        assertTrue(VpnFacts.verdict(stopped = false, wasRunning = true, vpnStillUp = true, isAlwaysOn = null, retried = false).retry)
        assertEquals(RunControl.VPN_ALWAYS_ON, VpnFacts.verdict(stopped = false, wasRunning = true, vpnStillUp = true, isAlwaysOn = true, retried = false).failure)
    }

    private val now = 1_000_000_000L
    private val hour = 3_600_000L

    @Test fun vpnAppsAreNotSkippedAsBusyAndBusyAppsAreReported() {
        val apps = listOf(
            Candidate("com.v2ray.ang", system = false, stopped = false, launchable = true, lastUsed = now - 30 * hour),
            Candidate("com.spotify.music", system = false, stopped = false, launchable = true, lastUsed = now - hour),
            Candidate("org.telegram.messenger", system = false, stopped = false, launchable = true, lastUsed = now - hour),
        )
        val p = Policy(
            self = "com.milad.frostpro",
            busy = setOf("com.v2ray.ang", "com.spotify.music"),
            vpn = setOf("com.v2ray.ang"),
            usedSince = now - 12 * hour,
        )
        val sel = BoostTargets.selectDetailed(apps, p)
        assertTrue("com.v2ray.ang" in sel.targets) // connected VPN counts as running even if not opened recently
        assertTrue("org.telegram.messenger" in sel.targets)
        assertEquals(listOf("com.spotify.music"), sel.skippedBusy)
    }

    @Test fun vpnInExceptionsStaysProtected() {
        val apps = listOf(Candidate("com.v2ray.ang", system = false, stopped = false, launchable = true, lastUsed = now))
        val p = Policy(self = "x", exceptions = setOf("com.v2ray.ang"), vpn = setOf("com.v2ray.ang"), busy = setOf("com.v2ray.ang"))
        val sel = BoostTargets.selectDetailed(apps, p)
        assertTrue(sel.targets.isEmpty() && sel.skippedBusy.isEmpty())
    }

    @Test fun frostProNeverTargetsItself() {
        val apps = listOf(Candidate("com.milad.frostpro", system = false, stopped = false, launchable = true, lastUsed = now))
        assertTrue(BoostTargets.select(apps, Policy(self = "com.milad.frostpro")).isEmpty())
    }

    // ---- per-app timestamps ----------------------------------------------------------------------------------

    @Test fun stampsArePerApp() {
        RunControl.reset()
        RunControl.stamp("a")
        Thread.sleep(5)
        RunControl.stamp("b")
        assertTrue(RunControl.stampOf("b")!! > RunControl.stampOf("a")!!)
        RunControl.note("a", RunControl.RESTARTED)
        assertEquals(RunControl.RESTARTED, RunControl.noteOf("a"))
        RunControl.reset()
        assertNull(RunControl.stampOf("a"))
        assertNull(RunControl.noteOf("a"))
    }

    // ---- E: no blank icons -----------------------------------------------------------------------------------

    /**
     * 1.0.1 shipped ms_insights / ms_auto_awesome with 24-unit path data inside a 960-unit viewport (shifted by
     * translateY=960): drawn far outside the icon, so the buttons looked empty. Every vector's path data must fit its
     * viewport.
     */
    @Test fun vectorPathsFitTheirViewport() {
        val dirs = listOf("../app/src/main/res/drawable", "../core-ui/src/main/res/drawable", "src/main/res/drawable").map(::File)
        val bad = ArrayList<String>()
        var checked = 0
        for (d in dirs) for (f in d.listFiles().orEmpty()) {
            if (!f.name.endsWith(".xml")) continue
            val s = f.readText()
            if ("<vector" !in s) continue
            val vw = Regex("viewportWidth=\"([\\d.]+)\"").find(s)?.groupValues?.get(1)?.toFloat() ?: continue
            val nums = Regex("pathData=\"([^\"]+)\"").findAll(s).flatMap { m ->
                Regex("-?\\d*\\.?\\d+").findAll(m.groupValues[1]).map { kotlin.math.abs(it.value.toFloat()) }
            }.toList()
            if (nums.isEmpty()) continue
            checked++
            val max = nums.max()
            if (vw >= 100f && max < vw / 10f) bad += "${f.name}: viewport $vw but path max $max"
            if (vw <= 48f && max > vw * 3f) bad += "${f.name}: viewport $vw but path max $max"
        }
        assertTrue("no drawables checked", checked >= 5) // 2.0 removed most icons
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }
}
