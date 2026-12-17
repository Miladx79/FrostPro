package com.milad.frostpro.engine.privileged

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.milad.frostpro.engine.BuildConfig
import com.milad.frostpro.engine.IFrostService
import com.topjohnwu.superuser.Shell
import com.topjohnwu.superuser.ipc.RootService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

/** The same privileged verbs, whichever transport carries them. */
interface PrivilegedOps {
    val isRoot: Boolean
    fun forceStop(pkg: String, user: Int): Boolean
    fun setEnabled(pkg: String, user: Int, enabled: Boolean): Boolean
    fun setSuspended(pkg: String, user: Int, suspended: Boolean): Boolean
    fun setHidden(pkg: String, user: Int, hidden: Boolean): Boolean
    fun setRestricted(pkg: String, user: Int, restricted: Boolean): Boolean
    fun running(): Map<String, Long>
    fun allowRestrictedSettings(pkg: String, user: Int): Boolean
    fun enableAccessibility(component: String): Boolean
    fun grantUsageAccess(pkg: String, user: Int): Boolean
    fun screenOff(): Boolean
    /** 1.2.0: clear one app's cache (never data). */
    fun clearCache(pkg: String, user: Int): Boolean
    /** 1.3.0: lets FrostPro re-enable its own accessibility service later without Shizuku. */
    fun grantSecureSettings(pkg: String): Boolean
    fun lastError(): String
}

/** Ops through a bound [IFrostService] (Shizuku UserService or libsu RootService). */
class RemoteOps(private val s: IFrostService) : PrivilegedOps {
    override val isRoot: Boolean = runCatching { s.uid() == 0 }.getOrDefault(false)
    private inline fun <T> safe(d: T, block: () -> T): T = runCatching(block).getOrDefault(d)
    override fun forceStop(pkg: String, user: Int) = safe(false) { s.forceStop(pkg, user) }
    override fun setEnabled(pkg: String, user: Int, enabled: Boolean) = safe(false) { s.setEnabled(pkg, user, enabled) }
    override fun setSuspended(pkg: String, user: Int, suspended: Boolean) = safe(false) { s.setSuspended(pkg, user, suspended) }
    override fun setHidden(pkg: String, user: Int, hidden: Boolean) = safe(false) { s.setHidden(pkg, user, hidden) }
    override fun setRestricted(pkg: String, user: Int, restricted: Boolean) = safe(false) { s.setBackgroundRestricted(pkg, user, restricted) }
    override fun running(): Map<String, Long> = safe(emptyMap()) { parseRunning(s.runningPackages()) }
    override fun allowRestrictedSettings(pkg: String, user: Int) = safe(false) { s.allowRestrictedSettings(pkg, user) }
    override fun enableAccessibility(component: String) = safe(false) { s.enableAccessibilityService(component) }
    override fun grantUsageAccess(pkg: String, user: Int) = safe(false) { s.grantUsageAccess(pkg, user) }
    override fun screenOff() = safe(false) { s.screenOff() }
    override fun clearCache(pkg: String, user: Int) = safe(false) { s.clearCache(pkg, user) }
    override fun grantSecureSettings(pkg: String) = safe(false) { s.grantSecureSettings(pkg) }
    override fun lastError(): String = safe("") { s.lastError() }
    val alive: Boolean get() = s.asBinder().isBinderAlive
}

internal fun parseRunning(text: String?): Map<String, Long> = text.orEmpty().lineSequence().mapNotNull { line ->
    val i = line.indexOf('\t'); if (i <= 0) null else line.substring(0, i) to (line.substring(i + 1).toLongOrNull() ?: 0L)
}.toMap()

/** Root without a RootService (fallback when binding fails): the same verbs as single su commands through libsu. */
class RootShellOps : PrivilegedOps {
    override val isRoot = true
    @Volatile private var last = ""
    private val pkgRe = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
    private fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"
    private fun run(vararg args: String): Boolean {
        val r = Shell.cmd(args.joinToString(" ") { q(it) }).exec()
        if (!r.isSuccess) last = (r.out + r.err).joinToString("\n").take(300)
        return r.isSuccess
    }
    private fun ok(pkg: String) = pkgRe.matches(pkg)
    override fun forceStop(pkg: String, user: Int) = ok(pkg) && run("am", "force-stop", "--user", "$user", pkg)
    override fun setEnabled(pkg: String, user: Int, enabled: Boolean): Boolean {
        if (!ok(pkg)) return false
        if (!enabled) forceStop(pkg, user)
        return run("pm", if (enabled) "enable" else "disable", "--user", "$user", pkg) ||
            run("pm", if (enabled) "enable" else "disable-user", "--user", "$user", pkg)
    }
    override fun setSuspended(pkg: String, user: Int, suspended: Boolean): Boolean {
        if (!ok(pkg)) return false
        if (suspended) forceStop(pkg, user)
        return run("pm", if (suspended) "suspend" else "unsuspend", "--user", "$user", pkg)
    }
    override fun setHidden(pkg: String, user: Int, hidden: Boolean): Boolean {
        if (!ok(pkg)) return false
        if (hidden) forceStop(pkg, user)
        return run("pm", if (hidden) "hide" else "unhide", "--user", "$user", pkg)
    }
    override fun setRestricted(pkg: String, user: Int, restricted: Boolean): Boolean {
        if (!ok(pkg)) return false
        val mode = if (restricted) "ignore" else "allow"
        val a = run("cmd", "appops", "set", "--user", "$user", pkg, "RUN_IN_BACKGROUND", mode)
        val b = run("cmd", "appops", "set", "--user", "$user", pkg, "RUN_ANY_IN_BACKGROUND", mode)
        val bucket = if (!restricted) "active" else if (android.os.Build.VERSION.SDK_INT >= 30) "restricted" else "rare"
        val c = run("am", "set-standby-bucket", "--user", "$user", pkg, bucket)
        if (restricted) forceStop(pkg, user)
        return a || b || c
    }
    override fun running(): Map<String, Long> {
        val r = Shell.cmd("ps -A -o RSS,NAME").exec()
        if (!r.isSuccess) return emptyMap()
        val sums = LinkedHashMap<String, Long>()
        r.out.drop(1).forEach { line ->
            val parts = line.trim().split(Regex("\\s+"), limit = 2)
            if (parts.size < 2) return@forEach
            val rss = parts[0].toLongOrNull() ?: return@forEach
            val name = parts[1].substringBefore(':')
            if (pkgRe.matches(name)) sums[name] = (sums[name] ?: 0L) + rss
        }
        return sums
    }
    override fun allowRestrictedSettings(pkg: String, user: Int) = ok(pkg) && run("cmd", "appops", "set", "--user", "$user", pkg, "ACCESS_RESTRICTED_SETTINGS", "allow")
    override fun enableAccessibility(component: String): Boolean {
        val cur = Shell.cmd("settings get secure enabled_accessibility_services").exec().out.firstOrNull().orEmpty().takeUnless { it == "null" }.orEmpty()
        val list = cur.split(':').map { it.trim() }.filter { it.isNotBlank() }.toMutableList()
        if (list.none { it.equals(component, true) }) list += component
        val a = run("settings", "put", "secure", "enabled_accessibility_services", list.joinToString(":"))
        run("settings", "put", "secure", "accessibility_enabled", "1")
        return a
    }
    override fun grantUsageAccess(pkg: String, user: Int) = ok(pkg) && run("cmd", "appops", "set", "--user", "$user", pkg, "GET_USAGE_STATS", "allow")
    override fun screenOff() = run("input", "keyevent", "223")
    override fun grantSecureSettings(pkg: String) = ok(pkg) && run("pm", "grant", pkg, "android.permission.WRITE_SECURE_SETTINGS")
    /** Only the app's own cache / code_cache folders' contents (CachePaths; find without -L never follows links). */
    override fun clearCache(pkg: String, user: Int): Boolean {
        if (!ok(pkg)) return false
        val cmds = com.milad.frostpro.engine.cache.CachePaths.shellCommands(pkg, user)
        var any = false
        for (c in cmds) {
            val dir = c[1]
            if (!com.milad.frostpro.engine.cache.CachePaths.isAllowed(dir, pkg, user)) continue
            // a missing folder is fine (not every app has every cache dir)
            val r = Shell.cmd("[ -d ${q(dir)} ] && [ ! -L ${q(dir)} ] && " + c.joinToString(" ") { q(it) }).exec()
            if (r.isSuccess) any = true
        }
        if (!any) last = "no cache folder found for $pkg"
        return any
    }
    override fun lastError() = last
}

/** Shizuku state + a bound FrostPro UserService. */
object ShizukuConnector {
    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4711

    enum class Status { NOT_INSTALLED, NOT_RUNNING, NO_PERMISSION, READY, UNSUPPORTED }

    private val _status = MutableStateFlow(Status.NOT_RUNNING)
    val status: StateFlow<Status> = _status.asStateFlow()
    private val _rootMode = MutableStateFlow(false)
    /** Shizuku itself runs as root (enables hide). */
    val rootMode: StateFlow<Boolean> = _rootMode.asStateFlow()

    private var appContext: Context? = null
    @Volatile private var ops: RemoteOps? = null
    @Volatile private var conn: ServiceConnection? = null
    private var initialized = false
    var serviceVersion = 1

    fun init(context: Context, versionCode: Int) {
        if (initialized) return
        initialized = true
        appContext = context.applicationContext
        serviceVersion = versionCode
        runCatching {
            Shizuku.addBinderReceivedListenerSticky { refresh() }
            Shizuku.addBinderDeadListener { ops = null; refresh() }
            Shizuku.addRequestPermissionResultListener { _, _ -> refresh() }
        }
        refresh()
    }

    fun refresh() {
        _status.value = compute()
        _rootMode.value = _status.value == Status.READY && runCatching { Shizuku.getUid() == 0 }.getOrDefault(false)
    }

    val isReady: Boolean get() = compute() == Status.READY

    private fun compute(): Status = try {
        when {
            !Shizuku.pingBinder() -> if (managerInstalled()) Status.NOT_RUNNING else Status.NOT_INSTALLED
            Shizuku.isPreV11() -> Status.UNSUPPORTED
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> Status.READY
            else -> Status.NO_PERMISSION
        }
    } catch (t: Throwable) {
        if (managerInstalled()) Status.NOT_RUNNING else Status.NOT_INSTALLED
    }

    fun managerInstalled(): Boolean = runCatching { appContext!!.packageManager.getPackageInfo(MANAGER_PACKAGE, 0); true }.getOrDefault(false)

    /** MIUI / HyperOS need "USB debugging (Security settings)" for shell to change app states. */
    fun isXiaomiLike(): Boolean = android.os.Build.MANUFACTURER.lowercase().let { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }

    /**
     * Can Shizuku clear other apps' caches here? Since Android 14 the package manager requires
     * INTERNAL_DELETE_CACHE_FILES, which only root has (Shizuku started as root runs with uid 0).
     */
    fun canClearCaches(): Boolean {
        val root = runCatching { Shizuku.getUid() == 0 }.getOrDefault(false)
        if (root) return true
        if (android.os.Build.VERSION.SDK_INT >= 34) return false
        // 1.3.0 (found by the emulator tests on Android 11): some older builds ignore the shell's cache clear too.
        // Once a Shizuku (adb) clean freed nothing on this OS build, Accessibility / root do the cache instead.
        return cacheBrokenOn() != buildKey()
    }

    /** Shizuku runs as the shell user (adb mode), not as root. */
    fun shellMode(): Boolean = runCatching { Shizuku.getUid() != 0 }.getOrDefault(false)

    private fun buildKey() = "${android.os.Build.VERSION.SDK_INT}:${android.os.Build.FINGERPRINT}"
    private fun prefs() = appContext?.getSharedPreferences("frost_engine", Context.MODE_PRIVATE)
    private fun cacheBrokenOn(): String? = runCatching { prefs()?.getString("shizuku_cache_broken", null) }.getOrNull()

    /** A Shizuku (adb mode) cache clean freed nothing although the package manager accepted it: remember it for this OS build. */
    fun markCacheBroken() { runCatching { prefs()?.edit()?.putString("shizuku_cache_broken", buildKey())?.apply() } }

    fun requestPermission() {
        runCatching { if (Shizuku.pingBinder() && !Shizuku.isPreV11()) Shizuku.requestPermission(REQUEST_CODE) }
    }

    fun openManager(context: Context): Boolean = runCatching {
        val i = context.packageManager.getLaunchIntentForPackage(MANAGER_PACKAGE) ?: return false
        context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    }.getOrDefault(false)

    private fun args(ctx: Context) = Shizuku.UserServiceArgs(ComponentName(ctx.packageName, FrostServiceImpl::class.java.name))
        .daemon(false)
        .processNameSuffix("frost")
        .tag("frostpro_ops")
        .version(serviceVersion)
        .debuggable(BuildConfig.DEBUG)

    /** The bound service, binding it on first use (≤ 8 s). null when Shizuku is not ready. */
    suspend fun ops(): RemoteOps? {
        val ctx = appContext ?: return null
        if (!isReady) return null
        ops?.let { if (it.alive) return it }
        val bound = withTimeoutOrNull(8_000) {
            suspendCancellableCoroutine<IFrostService?> { cont ->
                val c = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        val s = binder?.takeIf { it.pingBinder() }?.let { IFrostService.Stub.asInterface(it) }
                        if (cont.isActive) cont.resume(s)
                    }
                    override fun onServiceDisconnected(name: ComponentName?) { ops = null }
                }
                conn = c
                runCatching { Shizuku.bindUserService(args(ctx), c) }.onFailure { if (cont.isActive) cont.resume(null) }
            }
        } ?: return null
        runCatching { bound.setCaller(ctx.packageName) }
        return RemoteOps(bound).also { ops = it }
    }

    fun unbind() {
        val ctx = appContext ?: return
        runCatching { conn?.let { Shizuku.unbindUserService(args(ctx), it, true) } }
        ops = null
    }
}

/** libsu RootService hosting the same implementation as root. */
class FrostRootService : RootService() {
    override fun onBind(intent: Intent): IBinder = FrostServiceImpl(this)
}

/** Root state (asked once, only after the user switches root on) + a bound RootService with a su-shell fallback. */
object RootConnector {
    private val _granted = MutableStateFlow<Boolean?>(null)
    /** null = not asked yet. */
    val granted: StateFlow<Boolean?> = _granted.asStateFlow()
    @Volatile private var remote: RemoteOps? = null
    private val shellOps by lazy { RootShellOps() }

    init {
        runCatching { Shell.enableVerboseLogging = false; Shell.setDefaultBuilder(Shell.Builder.create().setFlags(Shell.FLAG_MOUNT_MASTER).setTimeout(10)) }
    }

    /** Shows the root manager's prompt (if needed). Blocking: call off the main thread. */
    fun request(): Boolean {
        val ok = runCatching { Shell.getShell().isRoot }.getOrDefault(false)
        _granted.value = ok
        return ok
    }

    /** Cheap check without prompting. */
    fun peek(): Boolean = (runCatching { Shell.isAppGrantedRoot() }.getOrNull() == true).also { if (it) _granted.value = true }

    suspend fun ops(context: Context): PrivilegedOps? {
        if (_granted.value != true && !withContext(Dispatchers.IO) { peek() }) return null
        remote?.let { if (it.alive) return it }
        val bound = withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine<IFrostService?> { cont ->
                val c = object : ServiceConnection {
                    override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                        if (cont.isActive) cont.resume(binder?.let { IFrostService.Stub.asInterface(it) })
                    }
                    override fun onServiceDisconnected(name: ComponentName?) { remote = null }
                }
                Handler(Looper.getMainLooper()).post {
                    runCatching { RootService.bind(Intent(context, FrostRootService::class.java), c) }
                        .onFailure { if (cont.isActive) cont.resume(null) }
                }
            }
        }
        if (bound != null) {
            runCatching { bound.setCaller(context.packageName) }
            return RemoteOps(bound).also { remote = it }
        }
        return shellOps
    }
}
