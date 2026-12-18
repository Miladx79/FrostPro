package com.milad.frostpro.engine

import com.milad.frostpro.engine.a11y.KeyedCache
import com.milad.frostpro.engine.a11y.LabelCacheKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.0: self-heal list edits, call guard, close-current pick, suggestions, wake-up chips, restart detector, labels. */
class Features130Test {
    private val me = "com.milad.frostpro/com.milad.frostpro.engine.a11y.FrostAccessibilityService"

    // ---- accessibility self-heal -------------------------------------------------------------------------------




    // ---- call guard ---------------------------------------------------------------------------------------------

    @Test fun callGuardModes() {
        assertFalse(CallGuard.busy(0, null))          // MODE_NORMAL
        assertTrue(CallGuard.busy(1, null))           // ringing
        assertTrue(CallGuard.busy(2, null))           // cellular call
        assertTrue(CallGuard.busy(3, null))           // VoIP (WhatsApp, Telegram…)
        assertTrue(CallGuard.busy(0, 2))              // telephony off-hook
        assertFalse(CallGuard.busy(0, 0))
        assertFalse(CallGuard.busyMode(-2))           // MODE_INVALID
    }

    @Test fun callGuardQueuesUntilTheCallEnds() {
        // a run during a call is queued; nothing runs while busy or locked; it runs once the call is over
        var queued = 3
        val timeline = listOf(true to true, true to true, false to false, false to true)
        val ran = timeline.map { (busy, usable) ->
            CallGuard.shouldRunQueued(queued, busy, usable).also { if (it) queued = 0 }
        }
        assertEquals(listOf(false, false, false, true), ran)
        assertFalse(CallGuard.shouldRunQueued(queued, busy = false, screenUsable = true)) // nothing left
    }


    // ---- close the app on screen --------------------------------------------------------------------------------


    // ---- rarely used --------------------------------------------------------------------------------------------


    // ---- wake-up chips ------------------------------------------------------------------------------------------


    // ---- restart detector ---------------------------------------------------------------------------------------



    // ---- diagnostics --------------------------------------------------------------------------------------------


    @Test fun exitReasons() {
        assertEquals("force_stopped", ExitReasons.key(ExitReasons.USER_REQUESTED))
        assertEquals("low_memory", ExitReasons.key(3))
        assertEquals("unknown", ExitReasons.key(999))
        assertTrue(ExitReasons.killedByForceStop(listOf(ExitReasons.Exit(2, 10, null, 0, "p"), ExitReasons.Exit(1, 3, null, 0, "p"))))
        assertFalse(ExitReasons.killedByForceStop(listOf(ExitReasons.Exit(2, 3, null, 0, "p"))))
        assertFalse(ExitReasons.killedByForceStop(emptyList()))
    }

    // ---- label cache invalidation (W4) --------------------------------------------------------------------------

    @Test fun labelCacheReloadsWhenSettingsAppIsUpdated() {
        val cache = KeyedCache<String>()
        var loads = 0
        val k1 = LabelCacheKey.of(listOf("fa-IR", "en"), listOf("com.android.settings@34:1", "com.miui.securitycenter@100:5"))
        val k2 = LabelCacheKey.of(listOf("fa-IR", "en"), listOf("com.android.settings@34:1", "com.miui.securitycenter@101:9"))
        assertEquals("v1", cache.get(k1) { loads++; "v1" })
        assertEquals("v1", cache.get(k1) { loads++; "v1b" })   // same versions: cached
        assertEquals(1, loads)
        assertEquals("v2", cache.get(k2) { loads++; "v2" })    // SecurityCenter updated: read again
        assertEquals(2, loads)
        // language change also reloads
        val k3 = LabelCacheKey.of(listOf("en"), listOf("com.android.settings@34:1", "com.miui.securitycenter@101:9"))
        assertEquals("v3", cache.get(k3) { loads++; "v3" })
        cache.clear()
        assertEquals("v4", cache.get(k3) { loads++; "v4" })
        assertEquals(4, loads)
    }
}
