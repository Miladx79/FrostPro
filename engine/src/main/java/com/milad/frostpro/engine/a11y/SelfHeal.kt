/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * The idea of re-enabling the service through WRITE_SECURE_SETTINGS follows SD Maid SE's "ACS: automatic service
 * restart" (GPL-3.0, d4rken-org) and the failure modes documented by hyperos-accessibility-guard (MIT); the code is
 * FrostPro's own.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine.a11y

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import com.milad.frostpro.data.FrostData
import com.milad.frostpro.engine.privileged.ShizukuConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Android's colon-separated `enabled_accessibility_services` list, edited safely (pure; unit-tested).
 * Only FrostPro's own entry is ever added or removed; other services are kept in their order. Blank entries and
 * whitespace are dropped (spaces in the list break it on some ROMs: hyperos-accessibility-fix issue #1).
 */
object A11yList {
    fun parse(raw: String?): List<String> =
        raw.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }

    /** "pkg/.Cls" → "pkg/pkg.Cls" so both spellings of one component compare equal. */
    fun normalize(entry: String): String {
        val e = entry.trim()
        val i = e.indexOf('/')
        if (i <= 0) return e
        val pkg = e.substring(0, i)
        val cls = e.substring(i + 1)
        return "$pkg/" + if (cls.startsWith(".")) pkg + cls else cls
    }

    fun contains(raw: String?, component: String): Boolean {
        val me = normalize(component)
        return parse(raw).any { normalize(it).equals(me, ignoreCase = true) }
    }

    /** The list with [component] present exactly once (appended when missing), cleaned. */
    fun with(raw: String?, component: String): String {
        val list = parse(raw)
        val me = normalize(component)
        return if (list.any { normalize(it).equals(me, true) }) list.joinToString(":") else (list + component).joinToString(":")
    }

    /** The list without [component]; every other service stays. */
    fun without(raw: String?, component: String): String {
        val me = normalize(component)
        return parse(raw).filterNot { normalize(it).equals(me, true) }.joinToString(":")
    }

    /** Packages of the enabled services (for the conflict check). */
    fun packages(raw: String?): List<String> = parse(raw).map { it.substringBefore('/') }.distinct()
}

/**
 * 1.3.0: keeps FrostPro's accessibility service alive.
 *
 * HyperOS switches third-party accessibility services off, and Android itself drops an app's grant when the app is
 * force-stopped (for example by the phone's cleaner). With `WRITE_SECURE_SETTINGS` (granted once over ADB, or by
 * FrostPro itself through Shizuku) FrostPro puts its own entry back and, when the service is "stuck" (on in Settings
 * but never bound), removes and re-adds it so Android binds it again.
 *
 * It only acts when the user set Accessibility up before (the disclosure was accepted and the service has run at least
 * once) and "Keep Accessibility on" is switched on.
 */
object A11ySelfHeal {
    const val PERMISSION = "android.permission.WRITE_SECURE_SETTINGS"

    enum class Outcome { RUNNING, ENABLED, REPAIRED, NO_PERMISSION, NOT_WANTED, FAILED }

    data class Status(val outcome: Outcome, val at: Long, val why: String)

    private val _last = MutableStateFlow<Status?>(null)
    /** What the last check did (Diagnostics / Setup). */
    val last: StateFlow<Status?> = _last.asStateFlow()

    private val mutex = Mutex()

    fun canWrite(context: Context): Boolean =
        context.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun adbCommand(context: Context): String = "adb shell pm grant ${context.packageName} $PERMISSION"

    /** The user set Accessibility up and wants FrostPro to keep it on. */
    fun wanted(context: Context): Boolean {
        val s = FrostData.get(context).settings
        // ever connected on this phone, or the user granted the permission on purpose (upgrades from 1.2.0 whose
        // service HyperOS had already switched off)
        return s.a11yAutoHeal.value && s.a11yDisclosureAccepted.value && (s.a11yEverOn.value || canWrite(context))
    }

    /** Grants WRITE_SECURE_SETTINGS to FrostPro through Shizuku (it stays granted after Shizuku stops). */
    suspend fun grantWithShizuku(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (canWrite(context)) return@withContext true
        if (!ShizukuConnector.isReady) return@withContext false
        val ops = ShizukuConnector.ops() ?: return@withContext false
        runCatching { ops.grantSecureSettings(context.packageName) }
        // the grant is visible to our process right away
        repeat(10) { if (canWrite(context)) return@withContext true; delay(100) }
        canWrite(context)
    }

    /**
     * Checks the service and repairs it when needed. [force] = the user pressed "Repair now" (ignores [wanted]).
     * Safe to call often: it returns at once while the service is bound.
     */
    suspend fun heal(context: Context, why: String, force: Boolean = false): Outcome = mutex.withLock {
        withContext(Dispatchers.IO) { healLocked(context.applicationContext, why, force) }.also {
            _last.value = Status(it, System.currentTimeMillis(), why)
        }
    }

    private suspend fun healLocked(context: Context, why: String, force: Boolean): Outcome {
        if (FrostAccessibilityService.instance != null) return Outcome.RUNNING
        if (!force && !wanted(context)) return Outcome.NOT_WANTED
        if (!canWrite(context) && !grantWithShizuku(context)) return Outcome.NO_PERMISSION
        val me = FrostAccessibilityService.component(context).flattenToString()
        val cr = context.contentResolver
        val enabled = FrostAccessibilityService.isEnabled(context)
        if (!enabled) {
            if (!write(context, A11yList.with(Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), me))) return Outcome.FAILED
            return if (FrostAccessibilityService.awaitConnected(context, 8_000) != null) Outcome.ENABLED else Outcome.FAILED
        }
        // On in Settings: give Android a moment to bind it (right after FrostPro's process started).
        if (FrostAccessibilityService.awaitConnected(context, 5_000) != null) return Outcome.RUNNING
        // "Stuck": remove our entry, wait, put it back (only ours; other services are never touched).
        val now = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        if (!write(context, A11yList.without(now, me))) return Outcome.FAILED
        delay(1_800)
        val again = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        if (!write(context, A11yList.with(again, me))) return Outcome.FAILED
        return if (FrostAccessibilityService.awaitConnected(context, 8_000) != null) Outcome.REPAIRED else Outcome.FAILED
    }

    private fun write(context: Context, list: String): Boolean = runCatching {
        val cr = context.contentResolver
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, list)
        if (list.isNotEmpty()) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        true
    }.getOrDefault(false)
}
