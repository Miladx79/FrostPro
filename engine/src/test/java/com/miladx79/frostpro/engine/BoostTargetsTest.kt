package com.miladx79.frostpro.engine

import com.miladx79.frostpro.engine.BoostTargets.Candidate
import com.miladx79.frostpro.engine.BoostTargets.Policy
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
        user("com.miladx79.frostpro"),
        user("com.example.keyboard"),
        user("com.example.onscreen"),
        system("com.miui.gallery"),
        system("com.android.systemui"),
        system("com.android.settings"),
        user("moe.shizuku.privileged.api"),
    )

    private val base = Policy(
        self = "com.miladx79.frostpro",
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
        listOf("com.miladx79.frostpro", "com.android.systemui", "com.android.settings", "moe.shizuku.privileged.api",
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
        assertEquals(listOf("com.whatsapp", "com.old.game", "com.no.launcher"), t)
    }

    @Test fun withoutUsageDataEveryNonStoppedLaunchableUserApp() {
        val t = BoostTargets.select(apps, base.copy(usedSince = null))
        assertEquals(listOf("com.chrome.dev", "org.telegram.messenger", "com.old.game"), t)
    }

    @Test fun recencyWindowFilters() {
        assertFalse("com.old.game" in BoostTargets.select(apps, base))
        assertTrue("com.old.game" in BoostTargets.select(apps, base.copy(usedSince = now - 72 * hour)))
    }

    @Test fun foregroundServiceEvents() {
        val events = listOf("a" to true, "b" to true, "a" to false, "c" to true, "c" to false, "c" to true)
        assertEquals(setOf("b", "c"), BoostTargets.activeForegroundServices(events))
    }
}
