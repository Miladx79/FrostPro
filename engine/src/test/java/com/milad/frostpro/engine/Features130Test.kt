package com.milad.frostpro.engine

import com.milad.frostpro.engine.a11y.A11yList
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

    @Test fun selfHealAddsOnlyItsOwnEntryAndKeepsOthers() {
        val other = "com.google.android.marvin.talkback/.TalkBackService"
        assertEquals("$other:$me", A11yList.with(other, me))
        assertEquals(me, A11yList.with(null, me))
        assertEquals(me, A11yList.with("null", me))
        // already there (short form): unchanged, not duplicated
        assertEquals("$other:com.milad.frostpro/.engine.a11y.FrostAccessibilityService",
            A11yList.with("$other:com.milad.frostpro/.engine.a11y.FrostAccessibilityService", me))
    }

    @Test fun selfHealCleansSpacesAndBlanks() {
        // spaces / empty entries corrupt the list on some ROMs (hyperos-accessibility-fix #1)
        val raw = " a.b/.S :: c.d/c.d.T : "
        assertEquals("a.b/.S:c.d/c.d.T:$me", A11yList.with(raw, me))
        assertEquals("a.b/.S:c.d/c.d.T", A11yList.without("$raw:$me", me))
    }

    @Test fun selfHealRemoveKeepsEveryOtherService() {
        val raw = "x.y/.A:$me:z.w/.B"
        assertEquals("x.y/.A:z.w/.B", A11yList.without(raw, me))
        assertTrue(A11yList.contains(raw, me))
        assertFalse(A11yList.contains("x.y/.A", me))
        assertEquals(listOf("x.y", "com.milad.frostpro", "z.w"), A11yList.packages(raw))
    }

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

    @Test fun lockPolicy() {
        assertTrue(LockPolicy.lockAfter(explicit = true, option = false, listOrBoost = true, source = Source.TILE))
        assertTrue(LockPolicy.lockAfter(explicit = true, option = false, listOrBoost = true, source = Source.USER))
        assertTrue(LockPolicy.lockAfter(explicit = false, option = true, listOrBoost = true, source = Source.SHORTCUT))
        // inside the app or from a schedule: never locks on its own
        assertFalse(LockPolicy.lockAfter(explicit = false, option = true, listOrBoost = true, source = Source.USER))
        assertFalse(LockPolicy.lockAfter(explicit = false, option = true, listOrBoost = true, source = Source.SCHEDULE))
        assertFalse(LockPolicy.lockAfter(explicit = false, option = true, listOrBoost = false, source = Source.TILE))
        assertFalse(LockPolicy.lockAfter(explicit = false, option = false, listOrBoost = true, source = Source.TILE))
    }

    // ---- close the app on screen --------------------------------------------------------------------------------

    @Test fun closeCurrentSkipsLauncherSystemUiAndSelf() {
        val ex = setOf("com.miui.home", "com.milad.frostpro", "com.android.systemui")
        assertEquals("com.instagram.android", ForegroundPicker.pick(listOf("com.miui.home", "com.instagram.android", "org.telegram.messenger"), ex))
        assertEquals("org.telegram.messenger", ForegroundPicker.pick(listOf("org.telegram.messenger", "com.miui.home"), ex))
        assertNull(ForegroundPicker.pick(listOf("com.miui.home", "com.milad.frostpro"), ex))
        assertNull(ForegroundPicker.pick(emptyList(), ex))
        // HyperOS control center package is never "the app on screen"
        assertEquals("com.whatsapp", ForegroundPicker.pick(listOf("miui.systemui.plugin", "com.whatsapp"), ex + "miui.systemui.plugin"))
    }

    // ---- rarely used --------------------------------------------------------------------------------------------

    @Test fun rarelyUsedRules() {
        val day = RarelyUsed.DAY
        val now = 100 * day
        val c = listOf(
            RarelyUsed.Candidate("old.unused", null, now - 60 * day, false, true),
            RarelyUsed.Candidate("used.recently", now - 1 * day, now - 60 * day, false, true),
            RarelyUsed.Candidate("used.long.ago", now - 20 * day, now - 60 * day, false, true),
            RarelyUsed.Candidate("new.install", null, now - 2 * day, false, true),
            RarelyUsed.Candidate("system.app", null, now - 60 * day, true, true),
            RarelyUsed.Candidate("no.launcher", null, now - 60 * day, false, false),
            RarelyUsed.Candidate("in.list", null, now - 60 * day, false, true),
            RarelyUsed.Candidate("com.milad.frostpro", null, now - 60 * day, false, true),
        )
        val p = RarelyUsed.Policy(now, 7, "com.milad.frostpro", excluded = setOf("in.list"))
        assertEquals(listOf("old.unused", "used.long.ago"), RarelyUsed.select(c, p).map { it.pkg })
        // a longer window drops the app used 20 days ago
        assertEquals(listOf("old.unused"), RarelyUsed.select(c, p.copy(days = 30)).map { it.pkg })
        assertEquals(5, RarelyUsed.historyDays(now - 5 * day, now))
        assertEquals(0, RarelyUsed.historyDays(null, now))
    }

    // ---- wake-up chips ------------------------------------------------------------------------------------------

    @Test fun wakeFactsFromManifest() {
        val messenger = WakeFacts.parse(
            requestedPermissions = listOf("android.permission.FOREGROUND_SERVICE", "android.permission.SCHEDULE_EXACT_ALARM"),
            servicePermissions = listOf("android.permission.BIND_JOB_SERVICE"),
            receiverActions = listOf(WakeFacts.ACTION_PUSH, "android.intent.action.BOOT_COMPLETED"),
            widgetProviders = 1, syncAdapters = 1,
        )
        assertEquals(listOf(WakeFacts.Kind.PUSH, WakeFacts.Kind.BOOT, WakeFacts.Kind.WIDGET, WakeFacts.Kind.ALARM,
            WakeFacts.Kind.SYNC, WakeFacts.Kind.JOBS, WakeFacts.Kind.FGS), messenger.kinds)
        assertTrue(messenger.needsWarning)

        val game = WakeFacts.parse(emptyList(), emptyList(), emptyList(), 0, 0)
        assertTrue(game.kinds.isEmpty())
        assertFalse(game.needsWarning)

        // push declared only through the C2DM permission; locked-boot receiver counts as boot
        val p2 = WakeFacts.parse(listOf("com.google.android.c2dm.permission.RECEIVE"), emptyList(), listOf("android.intent.action.LOCKED_BOOT_COMPLETED"), 0, 0)
        assertTrue(p2.push); assertTrue(p2.boot)
        val nl = WakeFacts.parse(emptyList(), listOf("android.permission.BIND_NOTIFICATION_LISTENER_SERVICE"), emptyList(), 0, 0)
        assertTrue(nl.needsWarning)
    }

    // ---- restart detector ---------------------------------------------------------------------------------------

    @Test fun restartDetector() {
        val t = 1_000_000L
        val watch = mapOf("a" to t, "b" to t, "c" to t, "d" to t, "e" to t - RestartWatch.MAX_AGE_MS - 10)
        val stopped = mapOf("a" to false, "b" to true, "c" to false, "d" to null, "e" to true)
        val opened = mapOf("c" to t + 500)  // the user opened c himself
        val e = RestartWatch.evaluate(watch, stopped, opened, now = t + 1_000)
        assertEquals(listOf("a"), e.cameBack)
        assertEquals(setOf("a", "c", "d", "e"), e.drop.toSet())   // b keeps being watched
        // opened BEFORE we stopped it does not count as the user opening it
        val e2 = RestartWatch.evaluate(mapOf("x" to t), mapOf("x" to false), mapOf("x" to t - 1), t + 1)
        assertEquals(listOf("x"), e2.cameBack)
    }

    @Test fun restartOffendersCount() {
        var m = RestartWatch.count(emptyMap(), listOf("a", "b"), 10)
        m = RestartWatch.count(m, listOf("a"), 20)
        assertEquals(2, m["a"]!!.count); assertEquals(20L, m["a"]!!.lastAt)
        assertEquals(1, m["b"]!!.count)
    }

    // ---- diagnostics --------------------------------------------------------------------------------------------

    @Test fun conflictingServices() {
        val raw = "com.tafayor.killall/.acc.KillAllService:com.milad.frostpro/.engine.a11y.FrostAccessibilityService:com.google.android.marvin.talkback/.TalkBackService:com.oasisfeng.greenify/.a"
        assertEquals(listOf("com.tafayor.killall", "com.oasisfeng.greenify"), Conflicts.match(raw, "com.milad.frostpro"))
        assertTrue(Conflicts.match(null, "com.milad.frostpro").isEmpty())
    }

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
