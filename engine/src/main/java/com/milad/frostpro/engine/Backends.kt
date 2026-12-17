package com.milad.frostpro.engine

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.engine.owner.FrostAdminReceiver
import com.milad.frostpro.engine.privileged.PrivilegedOps
import com.milad.frostpro.engine.privileged.RootConnector
import com.milad.frostpro.engine.privileged.ShizukuConnector
import com.rosan.dhizuku.api.Dhizuku
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

/** One way of freezing apps. Results map package → null (done) or an error message. */
interface Backend {
    val id: BackendId
    /** What this backend can do right now; empty when it is not set up / not running. */
    suspend fun capabilities(): Set<Method>
    suspend fun apply(method: Method, pkgs: List<String>, restrict: Boolean, onEach: (Int, String) -> Unit): Map<String, String?>
    suspend fun undo(method: Method, pkgs: List<String>): Map<String, String?>
}

/** Shizuku and root share one implementation: both run FrostServiceImpl in a privileged process. */
class PrivilegedBackend(
    override val id: BackendId,
    private val inspector: AppInspector,
    private val provider: suspend () -> PrivilegedOps?,
) : Backend {

    override suspend fun capabilities(): Set<Method> {
        val ops = provider() ?: return emptySet()
        val base = mutableSetOf(Method.FORCE_STOP, Method.RESTRICT, Method.DISABLE)
        if (Build.VERSION.SDK_INT >= 28) base += Method.SUSPEND
        if (ops.isRoot) base += Method.HIDE
        return base
    }

    /**
     * No UI involved: force-stops run 4 at a time (each is one binder call into the privileged process), everything
     * else in order. Checks [RunControl] between apps.
     */
    override suspend fun apply(method: Method, pkgs: List<String>, restrict: Boolean, onEach: (Int, String) -> Unit): Map<String, String?> =
        withContext(Dispatchers.IO) {
            val ops = provider() ?: return@withContext pkgs.associateWith { "${id.key} not ready" }
            val u = inspector.userId
            fun one(pkg: String): String? {
                if (RunControl.cancelled) return RunControl.CANCELLED
                val ok = runCatching {
                    when (method) {
                        Method.FORCE_STOP -> ops.forceStop(pkg, u)
                        Method.RESTRICT -> ops.setRestricted(pkg, u, true)
                        Method.SUSPEND -> ops.setSuspended(pkg, u, true).also { if (it && restrict) ops.setRestricted(pkg, u, true) }
                        Method.DISABLE -> ops.setEnabled(pkg, u, false).also { if (it && restrict) ops.setRestricted(pkg, u, true) }
                        Method.HIDE -> ops.setHidden(pkg, u, true)
                    }
                }.getOrDefault(false)
                RunControl.stamp(pkg)
                return if (ok) null else ops.lastError().ifBlank { "failed" }
            }
            if (method == Method.FORCE_STOP && pkgs.size > 3) {
                val done = java.util.concurrent.atomic.AtomicInteger(0)
                pkgs.chunked((pkgs.size + 3) / 4).map { chunk ->
                    async {
                        chunk.map { pkg -> onEach(done.getAndIncrement(), pkg); pkg to one(pkg) }
                    }
                }.awaitAll().flatten().toMap()
            } else {
                pkgs.mapIndexed { i, pkg -> onEach(i, pkg); pkg to one(pkg) }.toMap()
            }
        }

    override suspend fun undo(method: Method, pkgs: List<String>): Map<String, String?> = withContext(Dispatchers.IO) {
        val ops = provider() ?: return@withContext pkgs.associateWith { "${id.key} not ready" }
        val u = inspector.userId
        pkgs.associateWith { pkg ->
            val ok = when (method) {
                Method.FORCE_STOP -> true
                Method.RESTRICT -> ops.setRestricted(pkg, u, false)
                Method.SUSPEND -> ops.setSuspended(pkg, u, false)
                Method.DISABLE -> ops.setEnabled(pkg, u, true)
                Method.HIDE -> ops.setHidden(pkg, u, false)
            }
            if (ok) null else ops.lastError().ifBlank { "failed" }
        }
    }

    companion object {
        fun shizuku(inspector: AppInspector) = PrivilegedBackend(BackendId.SHIZUKU, inspector) { ShizukuConnector.ops() }
        fun root(context: Context, inspector: AppInspector, enabled: () -> Boolean) =
            PrivilegedBackend(BackendId.ROOT, inspector) { if (enabled()) RootConnector.ops(context) else null }
    }
}

/**
 * Device-policy backend: FrostPro as Device/Profile Owner, or a delegate of Dhizuku (which holds Device Owner and
 * shares DELEGATION_PACKAGE_ACCESS). Can suspend and hide; it cannot force-stop or disable.
 */
open class PolicyBackend(
    override val id: BackendId,
    protected val context: Context,
) : Backend {
    protected val dpm: DevicePolicyManager? get() = context.getSystemService(DevicePolicyManager::class.java)

    /** The admin component to pass to DPM, or null when calling as a delegate. */
    protected open val admin: ComponentName? get() = ComponentName(context, FrostAdminReceiver::class.java)

    open suspend fun ready(): Boolean = runCatching {
        val d = dpm ?: return false
        d.isDeviceOwnerApp(context.packageName) || d.isProfileOwnerApp(context.packageName)
    }.getOrDefault(false)

    override suspend fun capabilities(): Set<Method> = if (ready()) setOf(Method.SUSPEND, Method.HIDE) else emptySet()

    private fun suspend(pkg: String, on: Boolean): String? = runCatching {
        val failed = dpm!!.setPackagesSuspended(admin, arrayOf(pkg), on)
        if (failed.isEmpty()) null else "refused by device policy"
    }.getOrElse { it.message ?: it.javaClass.simpleName }

    private fun hide(pkg: String, on: Boolean): String? = runCatching {
        if (dpm!!.setApplicationHidden(admin, pkg, on)) null else "refused by device policy"
    }.getOrElse { it.message ?: it.javaClass.simpleName }

    override suspend fun apply(method: Method, pkgs: List<String>, restrict: Boolean, onEach: (Int, String) -> Unit): Map<String, String?> =
        withContext(Dispatchers.IO) {
            pkgs.mapIndexed { i, pkg ->
                onEach(i, pkg)
                pkg to when (method) {
                    Method.SUSPEND -> suspend(pkg, true)
                    Method.HIDE -> hide(pkg, true)
                    else -> "unsupported"
                }.also { RunControl.stamp(pkg) }
            }.toMap()
        }

    override suspend fun undo(method: Method, pkgs: List<String>): Map<String, String?> = withContext(Dispatchers.IO) {
        pkgs.associateWith { pkg ->
            when (method) {
                Method.SUSPEND -> suspend(pkg, false)
                Method.HIDE -> hide(pkg, false)
                Method.FORCE_STOP -> null
                else -> "unsupported"
            }
        }
    }

    fun clearOwner(): Boolean = runCatching {
        @Suppress("DEPRECATION") dpm!!.clearDeviceOwnerApp(context.packageName); true
    }.getOrDefault(false)
}

class DhizukuBackend(context: Context) : PolicyBackend(BackendId.DHIZUKU, context) {
    override val admin: ComponentName? get() = null

    override suspend fun ready(): Boolean = withContext(Dispatchers.IO) { DhizukuState.ensureDelegated(context) }
}

/** Dhizuku status for the UI and the backend. */
object DhizukuState {
    const val PACKAGE = "com.rosan.dhizuku"

    fun installed(context: Context) = runCatching { context.packageManager.getPackageInfo(PACKAGE, 0); true }.getOrDefault(false)

    fun available(context: Context): Boolean = runCatching { Dhizuku.init(context) }.getOrDefault(false)

    fun granted(context: Context): Boolean = available(context) && runCatching { Dhizuku.isPermissionGranted() }.getOrDefault(false)

    fun delegated(context: Context): Boolean = runCatching {
        context.getSystemService(DevicePolicyManager::class.java)
            ?.getDelegatedScopes(null, context.packageName)?.contains(DevicePolicyManager.DELEGATION_PACKAGE_ACCESS) == true
    }.getOrDefault(false)

    /** Granted + package-access delegation (asks Dhizuku to delegate once). */
    fun ensureDelegated(context: Context): Boolean {
        if (delegated(context)) return true
        if (!granted(context)) return false
        runCatching { Dhizuku.setDelegatedScopes(arrayOf(DevicePolicyManager.DELEGATION_PACKAGE_ACCESS)) }
        return delegated(context)
    }

    fun requestPermission(context: Context, onResult: (Boolean) -> Unit) {
        if (!available(context)) { onResult(false); return }
        runCatching {
            Dhizuku.requestPermission(object : com.rosan.dhizuku.api.DhizukuRequestPermissionListener() {
                override fun onRequestPermission(grantResult: Int) {
                    val ok = grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (ok) ensureDelegated(context)
                    onResult(ok)
                }
            })
        }.onFailure { onResult(false) }
    }
}

/** No-root backend: drives Settings → App info → Force stop through FrostPro's accessibility service. */
class AccessibilityBackend(private val context: Context, private val inspector: AppInspector, private val settings: () -> com.milad.frostpro.data.FrostSettings) : Backend {
    override val id = BackendId.ACCESSIBILITY

    /** Also "capable" while the service is switched on but not (yet) bound: [apply] waits for it or says why not. */
    override suspend fun capabilities(): Set<Method> =
        if (FrostAccessibilityService.instance != null || FrostAccessibilityService.isEnabled(context) ||
            (com.milad.frostpro.engine.a11y.A11ySelfHeal.canWrite(context) && com.milad.frostpro.engine.a11y.A11ySelfHeal.wanted(context))) setOf(Method.FORCE_STOP) else emptySet()

    override suspend fun apply(method: Method, pkgs: List<String>, restrict: Boolean, onEach: (Int, String) -> Unit): Map<String, String?> {
        if (method != Method.FORCE_STOP) return pkgs.associateWith { "unsupported" }
        // 1.3.0: switched off or stuck (HyperOS) → put it back first when FrostPro may (WRITE_SECURE_SETTINGS)
        if (FrostAccessibilityService.instance == null) runCatching { com.milad.frostpro.engine.a11y.A11ySelfHeal.heal(context, "before run") }
        val svc = FrostAccessibilityService.awaitConnected(context)
            ?: return pkgs.associateWith {
                RunControl.stamp(it)
                if (FrostAccessibilityService.isEnabled(context)) RunControl.A11Y_NOT_RUNNING else RunControl.A11Y_OFF
            }
        if (!ScreenState.usable(context)) return pkgs.associateWith { SCREEN_LOCKED }
        // 1.3.0: never open Settings over a phone / VoIP call; the apps wait in the queue until it ends.
        if (CallGuard.inCall(context)) return pkgs.associateWith { RunControl.stamp(it); CallGuard.IN_CALL }
        val s = settings()
        // Never drive Settings against System UI, the launcher, the keyboard or FrostPro itself (breaks navigation).
        val never = neverTouch()
        val (skip, run) = pkgs.partition { it in never }
        val out = if (run.isEmpty()) emptyMap() else
            svc.forceStop(run, inspector, overlay = s.a11yOverlay.value, speed = s.a11ySpeed.value, finish = s.a11yFinish.value,
                isCancelled = { RunControl.cancelled }, onEach = onEach)
        return out + skip.associateWith { RunControl.stamp(it); "not touched by accessibility (system UI / launcher / keyboard / FrostPro)" }
    }

    override suspend fun undo(method: Method, pkgs: List<String>): Map<String, String?> =
        pkgs.associateWith { if (method == Method.FORCE_STOP) null else "unsupported" }

    private fun neverTouch(): Set<String> {
        val s = hashSetOf(context.packageName, "com.android.systemui", "com.android.settings", "android")
        runCatching {
            val home = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName?.let(s::add)
        }
        runCatching {
            android.provider.Settings.Secure.getString(context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.let(s::add)
        }
        return s
    }

    companion object { const val SCREEN_LOCKED = "screen locked" }
}

object ScreenState {
    fun usable(context: Context): Boolean {
        val pm = context.getSystemService(android.os.PowerManager::class.java)
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        return (pm?.isInteractive != false) && (km?.isKeyguardLocked != true)
    }
}
