package com.milad.frostpro.engine.privileged

import android.content.Context
import android.os.Build
import android.os.IBinder
import android.os.Process
import com.milad.frostpro.engine.IFrostService
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

/**
 * FrostPro's privileged operations, written from scratch for FrostPro.
 *
 * This class runs OUTSIDE the app process: as a Shizuku UserService (uid 2000 "shell" or uid 0 when Shizuku runs as
 * root) or as a libsu RootService (uid 0). It talks to system services directly through their binders (fast: no
 * process per app) and falls back to the equivalent `am` / `pm` / `cmd` shell verb when a binder method is missing
 * or has an OEM-specific signature. Every package name is validated; no free-form command is ever accepted.
 */
class FrostServiceImpl() : IFrostService.Stub() {

    /** Shizuku v13+ prefers a constructor taking a Context. */
    @Suppress("UNUSED_PARAMETER")
    constructor(context: Context) : this() {
        runCatching { callerOverride = context.packageName }
    }

    @Volatile private var callerOverride: String? = null
    @Volatile private var last: String = ""

    init {
        if (Build.VERSION.SDK_INT >= 28) runCatching { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("") }
    }

    private val isRoot get() = Process.myUid() == 0
    /** Calling package for PackageManager calls: the shell must say "com.android.shell". */
    private val caller: String get() = if (Process.myUid() == SHELL_UID) "com.android.shell" else callerOverride ?: "android"

    // ---- binder plumbing --------------------------------------------------------------------------------------

    private fun service(name: String): IBinder? = runCatching {
        Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java).invoke(null, name) as IBinder?
    }.getOrNull()

    private fun asInterface(iface: String, binder: IBinder?): Any? = binder?.let {
        runCatching { Class.forName("$iface\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, it) }.getOrNull()
    }

    private val am by lazy { asInterface("android.app.IActivityManager", service("activity")) }
    private val pm by lazy { asInterface("android.content.pm.IPackageManager", service("package")) }

    /** Invokes the first public method named [name] with [args].size parameters. */
    private fun call(target: Any?, name: String, vararg args: Any?): Any? {
        target ?: throw IllegalStateException("service unavailable")
        val m = target.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == args.size }
            ?: throw NoSuchMethodException("$name/${args.size}")
        return try { m.invoke(target, *args) } catch (e: java.lang.reflect.InvocationTargetException) { throw e.targetException ?: e }
    }

    private inline fun attempt(what: String, block: () -> Boolean): Boolean = try {
        block()
    } catch (t: Throwable) {
        last = "$what: ${t.javaClass.simpleName}: ${t.message}"
        false
    }

    // ---- shell fallback ---------------------------------------------------------------------------------------

    private data class ShellResult(val code: Int, val out: String)

    private fun bin(name: String): String {
        val f = java.io.File("/system/bin/$name")
        return if (f.exists()) f.path else name
    }

    private fun sh(vararg args: String): ShellResult = try {
        val argv = args.toMutableList().also { if (it.isNotEmpty()) it[0] = bin(it[0]) }
        val p = ProcessBuilder(argv).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().use { it.readText() }
        val finished = p.waitFor(15, TimeUnit.SECONDS)
        if (!finished) { p.destroy(); ShellResult(-1, "timeout") } else ShellResult(p.exitValue(), out.trim())
    } catch (t: Throwable) {
        ShellResult(-1, "${t.javaClass.simpleName}: ${t.message}")
    }

    private fun shOk(vararg args: String): Boolean {
        val r = sh(*args)
        val ok = r.code == 0 && !r.out.contains("Exception", ignoreCase = false) && !r.out.startsWith("Error", ignoreCase = true) &&
            !r.out.contains("Unknown command", ignoreCase = true)
        if (!ok) last = "${args.joinToString(" ")} → ${r.code}: ${r.out.take(300)}"
        return ok
    }

    private fun valid(pkg: String?): Boolean = pkg != null && PKG.matches(pkg) && pkg.length < 256

    // ---- IFrostService ----------------------------------------------------------------------------------------

    override fun destroy() { exitProcess(0) }

    override fun uid(): Int = Process.myUid()

    override fun setCaller(callerPackage: String?) { if (valid(callerPackage)) callerOverride = callerPackage }

    override fun lastError(): String = last

    override fun forceStop(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        if (attempt("forceStopPackage") { call(am, "forceStopPackage", pkg, userId); true }) return true
        return shOk("am", "force-stop", "--user", userId.toString(), pkg)
    }

    override fun killBackground(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        if (attempt("killBackgroundProcesses") { call(am, "killBackgroundProcesses", pkg, userId); true }) return true
        return shOk("am", "kill", "--user", userId.toString(), pkg)
    }

    override fun setEnabled(pkg: String, userId: Int, enabled: Boolean): Boolean {
        if (!valid(pkg)) return false
        if (!enabled) forceStop(pkg, userId)
        val state = when {
            enabled -> STATE_ENABLED
            isRoot -> STATE_DISABLED
            else -> STATE_DISABLED_USER
        }
        if (attempt("setApplicationEnabledSetting") { call(pm, "setApplicationEnabledSetting", pkg, state, 0, userId, caller); true }) return true
        return shOk("pm", if (enabled) "enable" else "disable-user", "--user", userId.toString(), pkg)
    }

    override fun setSuspended(pkg: String, userId: Int, suspended: Boolean): Boolean {
        if (!valid(pkg)) return false
        if (suspended) forceStop(pkg, userId)
        // The binder signature of setPackagesSuspendedAsUser changes almost every release (and on OEM ROMs); the
        // pm verb is stable from Android 9 on and handles the caller identity itself.
        return shOk("pm", if (suspended) "suspend" else "unsuspend", "--user", userId.toString(), pkg)
    }

    override fun setHidden(pkg: String, userId: Int, hidden: Boolean): Boolean {
        if (!valid(pkg)) return false
        if (hidden) forceStop(pkg, userId)
        if (attempt("setApplicationHiddenSettingAsUser") { call(pm, "setApplicationHiddenSettingAsUser", pkg, hidden, userId) as? Boolean ?: true }) return true
        return shOk("pm", if (hidden) "hide" else "unhide", "--user", userId.toString(), pkg)
    }

    override fun setBackgroundRestricted(pkg: String, userId: Int, restricted: Boolean): Boolean {
        if (!valid(pkg)) return false
        val u = userId.toString()
        val mode = if (restricted) "ignore" else "allow"
        val a = shOk("cmd", "appops", "set", "--user", u, pkg, "RUN_IN_BACKGROUND", mode)
        val b = if (Build.VERSION.SDK_INT >= 28) shOk("cmd", "appops", "set", "--user", u, pkg, "RUN_ANY_IN_BACKGROUND", mode) else true
        val bucket = if (!restricted) "active" else if (Build.VERSION.SDK_INT >= 30) "restricted" else "rare"
        val c = shOk("am", "set-standby-bucket", "--user", u, pkg, bucket)
        if (restricted) forceStop(pkg, userId)
        return a || b || c
    }

    override fun runningPackages(): String {
        // toybox ps: "RSS NAME" (KB). Processes of one app are "pkg" and "pkg:suffix".
        val r = sh("ps", "-A", "-o", "RSS,NAME")
        if (r.code != 0) { last = "ps → ${r.code}: ${r.out.take(200)}"; return "" }
        val sums = LinkedHashMap<String, Long>()
        r.out.lineSequence().drop(1).forEach { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) return@forEach
            val rss = parts[0].toLongOrNull() ?: return@forEach
            val name = parts[1].substringBefore(':').trim()
            if (!PKG.matches(name)) return@forEach
            sums[name] = (sums[name] ?: 0L) + rss
        }
        return sums.entries.joinToString("\n") { "${it.key}\t${it.value}" }
    }

    override fun allowRestrictedSettings(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        return shOk("cmd", "appops", "set", "--user", userId.toString(), pkg, "ACCESS_RESTRICTED_SETTINGS", "allow")
    }

    override fun enableAccessibilityService(flattenedComponent: String): Boolean {
        if (!COMPONENT.matches(flattenedComponent)) return false
        val current = sh("settings", "get", "secure", "enabled_accessibility_services").out.trim()
            .takeUnless { it == "null" || it.isBlank() }.orEmpty()
        val list = current.split(':').map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
        if (list.none { it.equals(flattenedComponent, true) }) list += flattenedComponent
        val ok = shOk("settings", "put", "secure", "enabled_accessibility_services", list.joinToString(":"))
        shOk("settings", "put", "secure", "accessibility_enabled", "1")
        return ok
    }

    override fun grantUsageAccess(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        return shOk("cmd", "appops", "set", "--user", userId.toString(), pkg, "GET_USAGE_STATS", "allow")
    }

    override fun screenOff(): Boolean = shOk("input", "keyevent", "223")

    override fun grantSecureSettings(pkg: String): Boolean {
        if (!valid(pkg)) return false
        return shOk("pm", "grant", pkg, "android.permission.WRITE_SECURE_SETTINGS")
    }

    override fun installExisting(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        return shOk("cmd", "package", "install-existing", "--user", userId.toString(), pkg)
    }

    override fun clearCache(pkg: String, userId: Int): Boolean {
        if (!valid(pkg)) return false
        // 1.2.1 (found by the emulator E2E tests): since Android 14 the package manager silently ignores this call
        // unless the caller holds INTERNAL_DELETE_CACHE_FILES, which the shell (Shizuku in adb mode) does not — it never
        // answered, so every app waited 15 s and then failed "cache size did not change". Say so at once instead;
        // CacheCleaner picks Accessibility (or root) for the cache on these phones.
        if (!isRoot && android.os.Build.VERSION.SDK_INT >= 34) {
            last = SHELL_CACHE_UNSUPPORTED
            return false
        }
        // 1) the package manager's own cache clear (what Settings' "Clear cache" button calls). Needs
        //    DELETE_CACHE_FILES, which the shell (Shizuku) and root have.
        if (attempt("deleteApplicationCacheFilesAsUser") { deleteCacheViaPm(pkg, userId) }) return true
        // 2) root only: empty the cache folders directly (CachePaths: own cache dirs only, links never followed).
        if (isRoot) {
            val freed = runCatching { com.milad.frostpro.engine.cache.CachePaths.wipe(pkg, userId) }.getOrDefault(-1L)
            if (freed >= 0) return true
            last = "no cache folder found for $pkg"
        }
        return false
    }

    /**
     * IPackageManager.deleteApplicationCacheFilesAsUser(pkg, userId, IPackageDataObserver). The observer is a
     * hand-made binder answering IPackageDataObserver.onRemoveCompleted(String, boolean) (oneway, transaction 1),
     * so the call waits for the real result instead of guessing. Without an observer (proxy unavailable) the call is
     * still made and the app re-reads the cache size to verify.
     */
    private fun deleteCacheViaPm(pkg: String, userId: Int): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        val result = java.util.concurrent.atomic.AtomicInteger(-1)
        val binder = object : android.os.Binder() {
            override fun onTransact(code: Int, data: android.os.Parcel, reply: android.os.Parcel?, flags: Int): Boolean {
                if (code == android.os.IBinder.FIRST_CALL_TRANSACTION) {
                    runCatching {
                        data.enforceInterface(OBSERVER)
                        data.readString()
                        result.set(if (data.readInt() != 0) 1 else 0)
                    }
                    latch.countDown()
                    return true
                }
                return super.onTransact(code, data, reply, flags)
            }
        }
        val observer = runCatching {
            Class.forName("$OBSERVER\$Stub").getMethod("asInterface", IBinder::class.java).invoke(null, binder)
        }.getOrNull()
        val asUser = pm?.javaClass?.methods?.any { it.name == "deleteApplicationCacheFilesAsUser" && it.parameterTypes.size == 3 } == true
        if (asUser) call(pm, "deleteApplicationCacheFilesAsUser", pkg, userId, observer)
        else call(pm, "deleteApplicationCacheFiles", pkg, observer)
        if (observer == null) { Thread.sleep(400); return true }
        if (!latch.await(15, TimeUnit.SECONDS)) return true // no answer: the app verifies by re-reading the size
        if (result.get() == 0) { last = "package manager reported failure"; return false }
        return true
    }

    companion object {
        private const val OBSERVER = "android.content.pm.IPackageDataObserver"
        const val SHELL_CACHE_UNSUPPORTED = "Android 14+ lets only root (not Shizuku in adb mode) clear other apps' caches"
        private const val SHELL_UID = 2000
        private const val STATE_ENABLED = 1
        private const val STATE_DISABLED = 2
        private const val STATE_DISABLED_USER = 3
        private val PKG = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
        private val COMPONENT = Regex("[A-Za-z][A-Za-z0-9_.]*/[A-Za-z0-9_.$]+")
    }
}
