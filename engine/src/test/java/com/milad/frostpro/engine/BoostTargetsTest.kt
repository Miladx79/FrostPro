package com.milad.frostpro.engine

import com.milad.frostpro.engine.BoostTargets.Candidate
import com.milad.frostpro.engine.BoostTargets.Policy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoostTargetsTest {
    private val now = 1_000_000_000L
    private val hour = 3_600_000L

    private fun user(pkg: String, stopped: Boolean = false, lastUsed: Long? = now - hour, launchable: Boolean = true) =
        Candidate(pkg, system = false, stopped = stopped, launchable = launchable, lastUsed = lastUsed)

    private fun system(pkg: String) = Candidate(pkg, system = true, stopped = false, launchable = true, lastUsed = now - hour)

    private val apps = listOf(
        user("com.chrome.dev"),
        user("org.telegram.messenger"),
        user("com.spotify.music"),
        user("com.whatsapp", stopped = true),
        user("com.old.game", lastUsed = now - 48 * hour),
        user("com.no.launcher", launchable = false),
        user("com.milad.frostpro"),
        user("com.example.keyboard"),
        user("com.example.onscreen"),
        system("com.miui.gallery"),
        system("com.android.systemui"),
        system("com.android.settings"),
        user("moe.shizuku.privileged.api"),
    )

    private val base = Policy(
        self = "com.milad.frostpro",
        protected = setOf("com.example.keyboard"),
        foreground = "com.example.onscreen",
        busy = setOf("com.spotify.music"),
        usedSince = now - 12 * hour,
    )

    @Test fun defaultIsRunningUserAppsOnly() {
        val t = BoostTargets.select(apps, base)
        assertEquals(listOf("com.chrome.dev", "org.telegram.messenger"), t)
    }

    @Test fun chromeDevIsEligibleAsUserApp() {
        assertTrue("com.chrome.dev" in BoostTargets.select(apps, base))
    }

    @Test fun neverSelfSystemUiSettingsShizukuKeyboardForegroundOrBusy() {
        val t = BoostTargets.select(apps, base.copy(includeSystem = true))
        listOf("com.milad.frostpro", "com.android.systemui", "com.android.settings", "moe.shizuku.privileged.api",
            "com.example.keyboard", "com.example.onscreen", "com.spotify.music").forEach { assertFalse(it, it in t) }
    }

    @Test fun systemAppsOnlyWhenOptedIn() {
        assertFalse("com.miui.gallery" in BoostTargets.select(apps, base))
        assertTrue("com.miui.gallery" in BoostTargets.select(apps, base.copy(includeSystem = true)))
    }

    @Test fun exceptionsAreSkipped() {
        assertFalse("org.telegram.messenger" in BoostTargets.select(apps, base.copy(exceptions = setOf("org.telegram.messenger"))))
    }

    @Test fun exactRunningListWins() {
        val t = BoostTargets.select(apps, base.copy(running = setOf("com.whatsapp", "com.old.game", "com.no.launcher", "com.spotify.music")))
        // stopped flag / recency / launcher entry are ignored with an exact process list; busy apps still skipped
        assertEquals(setOf("com.whatsapp", "com.old.game", "com.no.launcher"), t.toSet())
    }

    @Test fun withoutUsageDataEveryNonStoppedLaunchableUserApp() {
        val t = BoostTargets.select(apps, base.copy(usedSince = null))
        assertEquals(listOf("com.chrome.dev", "org.telegram.messenger", "com.old.game"), t)
    }

    @Test fun recencyWindowFilters() {
        assertFalse("com.old.game" in BoostTargets.select(apps, base))
        assertTrue("com.old.game" in BoostTargets.select(apps, base.copy(usedSince = now - 72 * hour)))
    }

    // ---- 2.0 rules -------------------------------------------------------------------------------------------
    private val v2 = base.copy(usedSince = null)

    @Test fun v2EveryNotStoppedUserAppIsListedWithoutARecencyWindow() {
        // a user app started in the background long ago (push message, boot receiver) is still "may be running"
        assertTrue("com.old.game" in BoostTargets.select(apps, v2))
        assertFalse("stopped apps are never listed", "com.whatsapp" in BoostTargets.select(apps, v2))
    }

    @Test fun v2AUserAppWithoutAnIconNeedsASignOfLife() {
        assertFalse("com.no.launcher" in BoostTargets.select(apps, v2))
        assertTrue("com.no.launcher" in BoostTargets.select(apps, v2.copy(active = setOf("com.no.launcher"))))
    }

    @Test fun v2SystemAppsNeedTheSwitchAndAnIconOrAForegroundService() {
        val sysService = Candidate("com.android.providers.foo", system = true, stopped = false, launchable = false)
        val list = apps + sysService
        assertFalse("com.miui.gallery" in BoostTargets.select(list, v2))
        val on = BoostTargets.select(list, v2.copy(includeSystem = true, active = setOf("com.android.providers.foo")))
        assertTrue("launchable system app listed with the switch on", "com.miui.gallery" in on)
        assertFalse("a system service without an icon is never listed", "com.android.providers.foo" in on)
        listOf("com.android.systemui", "com.android.settings").forEach { assertFalse(it, it in on) }
    }

    @Test fun v2LikelyRunningAppsComeFirst() {
        val t = BoostTargets.select(apps, v2.copy(active = setOf("com.old.game")))
        assertEquals("com.old.game", t.first())
    }

    @Test fun foregroundServiceEvents() {
        val events = listOf("a" to true, "b" to true, "a" to false, "c" to true, "c" to false, "c" to true)
        assertEquals(setOf("b", "c"), BoostTargets.activeForegroundServices(events))
    }
}
