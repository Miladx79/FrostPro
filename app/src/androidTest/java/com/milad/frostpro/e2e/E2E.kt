package com.milad.frostpro.e2e

import android.app.Instrumentation
import android.app.UiAutomation
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import com.milad.frostpro.FrostApp
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.io.File
import java.io.FileInputStream

/**
 * Shared plumbing of the emulator end-to-end tests.
 *
 * The tests run inside FrostPro's own process (instrumentation), so the real [FrostAccessibilityService] binds into it
 * once it is switched on with `settings put secure enabled_accessibility_services`. UiAutomation is always used with
 * FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES: without it, the instrumentation's own UiAutomation connection would switch
 * every other accessibility service (FrostPro's) off for the whole run.
 */
object E2E {
    const val TAG = "FrostE2E"
    const val DUMMY = "com.milad.frostpro.dummy"
    const val SVC = "$DUMMY.svc"
    const val CACHE = "$DUMMY.cache"
    const val VPN = "$DUMMY.vpn"
    const val IDLE = "$DUMMY.idle"
    const val SENTINEL = "FROST-E2E-SENTINEL-DO-NOT-DELETE"
    val OUT_DIR = "/sdcard/Download/frost-e2e"

    val instr: Instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val ctx: Context get() = instr.targetContext
    val app: FrostApp get() = ctx.applicationContext as FrostApp

    init {
        Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES
    }

    val ua: UiAutomation get() = instr.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    val device: UiDevice get() = UiDevice.getInstance(instr)

    fun bulk(i: Int) = "$DUMMY.bulk%02d".format(java.util.Locale.ROOT, i)

    /** Runs a shell command as the shell user and returns stdout (stderr is merged by `2>&1` where it matters). */
    fun sh(cmd: String): String {
        val pfd: ParcelFileDescriptor = ua.executeShellCommand(cmd)
        return ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes().toString(Charsets.UTF_8) }.trim()
    }

    fun log(msg: String) { Log.i(TAG, msg) }

    fun installedDummies(): List<String> =
        sh("pm list packages $DUMMY").lines().map { it.removePrefix("package:").trim() }.filter { it.startsWith(DUMMY) }.sorted()

    fun bulkInstalled(): List<String> = installedDummies().filter { it.startsWith("$DUMMY.bulk") }

    // ---- device preparation ------------------------------------------------------------------------------------

    @Volatile private var prepared = false

    /** Screen on + unlocked, animations off, FrostPro's accessibility service on and bound, Usage access granted. */
    fun prepare() {
        if (!prepared) {
            sh("input keyevent KEYCODE_WAKEUP")
            sh("wm dismiss-keyguard")
            sh("svc power stayon true")
            sh("settings put system screen_off_timeout 1800000")
            sh("settings put global window_animation_scale 0")
            sh("settings put global transition_animation_scale 0")
            sh("settings put global animator_duration_scale 0")
            sh("mkdir -p $OUT_DIR")
            sh("appops set ${ctx.packageName} GET_USAGE_STATS allow")
            if (Build.VERSION.SDK_INT >= 33) sh("pm grant ${ctx.packageName} android.permission.POST_NOTIFICATIONS")
            val s = app.data.settings
            s.onboardingDone.value = true
            s.a11yDisclosureAccepted.value = true
            s.updateChecks.value = false
            s.lastSeenVersion.value = 1_000
            prepared = true
        }
        sh("input keyevent KEYCODE_WAKEUP")
        sh("wm dismiss-keyguard")
        enableAccessibility()
    }

    fun enableAccessibility() {
        val comp = FrostAccessibilityService.component(ctx).flattenToString()
        if (FrostAccessibilityService.instance == null) {
            // Toggle off → on: after `am instrument` force-stopped the app (or a crash), the same value already in the
            // setting does not rebind the service.
            sh("settings put secure enabled_accessibility_services null")
            sh("settings put secure accessibility_enabled 0")
            SystemClock.sleep(500)
            sh("settings put secure enabled_accessibility_services $comp")
            sh("settings put secure accessibility_enabled 1")
        }
        val svc = runBlocking { FrostAccessibilityService.awaitConnected(ctx, 20_000) }
        assertTrue("FrostPro accessibility service did not bind (enabled=${sh("settings get secure enabled_accessibility_services")})", svc != null)
    }

    // ---- dummy apps ------------------------------------------------------------------------------------------

    /** Starts a dummy app's activity (extras like `--ei cache_mb 8 --es svc bg`) and waits until its process is up. */
    fun launch(pkg: String, extras: String = "", finish: Boolean = false) {
        // No -W for an activity that finishes at once: on Android 11 `am start -W` can wait forever for a window that is
        // never drawn (it hung a whole run in CacheE2ETest.t03 on API 30).
        // --activity-clear-task: always a fresh activity with *these* extras (an old task brought to front would be
        // re-created from its first intent: the cache dummy once wrote 3 MB instead of the 7 asked for).
        // nonce: the dummy writes it to files/ready.txt when its setup (cache fill + fsync) is done. Waiting for the pid
        // alone raced a slow 9 MB fill on API 35 (UiE2ETest.u03: the clean started before the cache was written).
        val nonce = "n" + System.nanoTime()
        if (finish) sh("am start --activity-clear-task -n $pkg/$DUMMY.DummyActivity $extras --es nonce $nonce --ez finish true")
        else sh("am start -W --activity-clear-task -n $pkg/$DUMMY.DummyActivity $extras --es nonce $nonce")
        waitUntil(8_000) { pidOf(pkg) != null }
        val ready = waitUntil(45_000, 250) { sh("run-as $pkg cat files/ready.txt").trim() == nonce }
        if (!ready) log("launch $pkg: setup not confirmed in 45 s ($extras)")
        if (finish) SystemClock.sleep(300)
    }

    fun home() { sh("input keyevent KEYCODE_HOME"); SystemClock.sleep(400) }

    fun pidOf(pkg: String): String? = sh("pidof $pkg").ifBlank { null }

    /** ApplicationInfo.FLAG_STOPPED as PackageManager reports it right now. */
    fun stoppedFlag(pkg: String): Boolean =
        ctx.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_STOPPED != 0

    /** `dumpsys package` agrees (independent of FrostPro's own reading). */
    fun stoppedInDumpsys(pkg: String): Boolean =
        sh("dumpsys package $pkg").lines().any { it.contains("User 0:") && it.contains("stopped=true") }

    fun suspendedInDumpsys(pkg: String): Boolean =
        sh("dumpsys package $pkg").lines().any { it.contains("User 0:") && it.contains("suspended=true") }

    fun enabledState(pkg: String): String = sh("pm list packages -d $pkg").let { if (it.contains("package:$pkg")) "disabled" else "enabled" }

    fun forceStopShell(pkg: String) = sh("am force-stop $pkg")

    /** Bytes in the dummy's cache/ and code_cache/ (read with run-as; the dummies are debuggable). */
    fun cacheBytes(pkg: String): Long {
        val out = sh("run-as $pkg du -sk cache code_cache")
        return out.lines().mapNotNull { it.trim().split(Regex("\\s+")).firstOrNull()?.toLongOrNull() }.sum() * 1024
    }

    /** The data sentinels written by the dummy: every one must survive any cache clean. */
    fun sentinels(pkg: String): Map<String, Boolean> = mapOf(
        "files/sentinel.txt" to sh("run-as $pkg cat files/sentinel.txt").contains(SENTINEL),
        "shared_prefs/sentinel.xml" to sh("run-as $pkg cat shared_prefs/sentinel.xml").contains(SENTINEL),
        "databases/sentinel.db" to sh("run-as $pkg cat databases/sentinel.db").contains(SENTINEL),
    )

    fun assertSentinels(pkg: String, step: String) {
        val s = sentinels(pkg)
        assertTrue("DATA LOSS in $pkg after $step: $s (files: ${sh("run-as $pkg ls -la files shared_prefs databases 2>&1")})", s.values.all { it })
    }

    /** One line per package: what PackageManager, dumpsys, pidof and Usage access say (for failure analysis). */
    fun diag(pkgs: Collection<String>): String {
        val now = System.currentTimeMillis()
        val u = com.milad.frostpro.engine.UsageFacts.read(ctx, now - 24 * 3600_000L, now)
        return pkgs.joinToString("\n") { p ->
            "$p pmStopped=${runCatching { stoppedFlag(p) }.getOrNull()} dumpsysStopped=${stoppedInDumpsys(p)} pid=${pidOf(p)} " +
                "lastUsed=${u?.lastUsed?.get(p)?.let { (now - it) / 1000 }}s fgs=${u?.foregroundServices?.contains(p)} usage=${u != null}"
        }.also { log("diag:\n$it") }
    }

    fun waitUntil(timeoutMs: Long, pollMs: Long = 200, cond: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (runCatching(cond).getOrDefault(false)) return true
            SystemClock.sleep(pollMs)
        }
        return runCatching(cond).getOrDefault(false)
    }

    /** Lines of logcat that report an ANR / crash of FrostPro since [sinceEpochMs]. */
    fun anrOrCrashLines(): List<String> {
        val me = ctx.packageName
        return sh("logcat -d -b main,system,crash -v brief").lines().filter { l ->
            (l.contains("ANR in $me") || (l.contains("FATAL EXCEPTION") && l.contains(me)) ||
                (l.contains("Process: $me") && l.contains("PID")))
        }
    }

    fun clearLogcat() { sh("logcat -c") }

    fun screenshot(name: String) {
        val safe = name.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        sh("screencap -p $OUT_DIR/$safe.png")
        // never `uiautomator dump` from here: a second UiAutomation connection would replace the test's own
        runCatching {
            val f = File(ctx.getExternalFilesDir(null), "$safe.xml")
            device.dumpWindowHierarchy(f)
            sh("cp ${f.absolutePath} $OUT_DIR/$safe.xml")
        }
    }

    fun writeArtifact(name: String, text: String) {
        val f = File(ctx.getExternalFilesDir(null), name)
        f.writeText(text)
        sh("cp ${f.absolutePath} $OUT_DIR/$name")
    }

    /** Read back a file the shell can see (for checks). */
    fun readShellFile(path: String): String = sh("cat $path")

    @Suppress("unused")
    private fun readFd(pfd: ParcelFileDescriptor) = FileInputStream(pfd.fileDescriptor).readBytes()
}

/** Screenshot + window dump of every failed test into /sdcard/Download/frost-e2e (pulled by the workflow). */
class FailureShots : TestWatcher() {
    override fun failed(e: Throwable?, description: Description) {
        runCatching { E2E.screenshot("FAIL_${description.testClass.simpleName}_${description.methodName}") }
    }
    override fun starting(description: Description) { E2E.log("=== START ${description.testClass.simpleName}.${description.methodName}") }
    override fun finished(description: Description) { E2E.log("=== END ${description.testClass.simpleName}.${description.methodName}") }
}
