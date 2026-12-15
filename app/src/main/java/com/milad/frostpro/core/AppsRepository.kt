package com.milad.frostpro.core

import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import com.milad.frostpro.engine.FreezeEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One installed app as the lists show it. */
data class AppInfo(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val launchable: Boolean,
    val stopped: Boolean,
    val suspended: Boolean,
    val disabled: Boolean,
    val hidden: Boolean,
    val installedAt: Long,
    val updatedAt: Long,
    val version: String,
    val targetSdk: Int,
    val sizeBytes: Long,
    /** 1.1.0: can run at all (not an overlay / code-less / static library package) — see TargetFilter. */
    val eligible: Boolean = true,
) {
    val frozen get() = suspended || disabled || hidden
}

/**
 * Installed apps (one bulk PackageManager query, frozen and hidden apps included), refreshed on package changes and
 * after every engine batch, plus running info (exact RAM with Shizuku/root, else "active since last stop") and a
 * memory + size-bucketed icon cache. Structure follows the author's Mi Cloner InstalledApps.
 */
class AppsRepository(private val context: Context, private val scope: CoroutineScope) {
    private val pm: PackageManager get() = context.packageManager
    private val engine get() = FreezeEngine.get(context)

    private val _apps = MutableStateFlow<List<AppInfo>?>(null)
    val apps: StateFlow<List<AppInfo>?> = _apps.asStateFlow()
    /** package → RSS in KB, when Shizuku/root can see processes; null otherwise. */
    private val _running = MutableStateFlow<Map<String, Long>?>(null)
    val running: StateFlow<Map<String, Long>?> = _running.asStateFlow()
    /** package → last time used (ms), when Usage access is granted. */
    private val _lastUsed = MutableStateFlow<Map<String, Long>>(emptyMap())
    val lastUsed: StateFlow<Map<String, Long>> = _lastUsed.asStateFlow()
    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private var job: Job? = null
    private var started = false

    fun start() {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED); addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                refresh(debounceMs = 600)
                // Manifest receivers no longer get PACKAGE_ADDED on Android 8+; handle new installs while running.
                if (i?.action == Intent.ACTION_PACKAGE_ADDED && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                    runCatching { PackageReceiver().onReceive(context, i) }
                }
            }
        }, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch { engine.changes.collect { refresh(debounceMs = 150) } }
        refresh()
    }

    fun refresh(debounceMs: Long = 0) {
        job?.cancel()
        job = scope.launch(Dispatchers.IO) {
            if (debounceMs > 0) delay(debounceMs)
            _refreshing.value = true
            try {
                _apps.value = load()
                refreshRunning()
            } finally { _refreshing.value = false }
        }
    }

    suspend fun refreshRunning() {
        _running.value = runCatching { engine.runningExact() }.getOrNull()
        _lastUsed.value = runCatching { usage() }.getOrDefault(emptyMap())
    }

    @Suppress("DEPRECATION")
    private fun load(): List<AppInfo> {
        val flags = PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        val pkgs: List<PackageInfo> = runCatching { pm.getInstalledPackages(flags) }.getOrDefault(emptyList())
        val visible = runCatching { pm.getInstalledPackages(PackageManager.MATCH_DISABLED_COMPONENTS).map { it.packageName }.toHashSet() }.getOrDefault(hashSetOf())
        val launchable = runCatching {
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                .map { it.activityInfo.packageName }.toHashSet()
        }.getOrDefault(hashSetOf())
        val out = ArrayList<AppInfo>(pkgs.size)
        for (p in pkgs) {
            val ai = p.applicationInfo ?: continue
            if (ai.flags and ApplicationInfo.FLAG_INSTALLED == 0) continue // uninstalled for this user
            val hidden = p.packageName !in visible
            out += AppInfo(
                pkg = p.packageName,
                label = labelCache[p.packageName] ?: runCatching { ai.loadLabel(pm).toString() }.getOrDefault(p.packageName).also { labelCache[p.packageName] = it },
                system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
                launchable = p.packageName in launchable,
                stopped = ai.flags and ApplicationInfo.FLAG_STOPPED != 0,
                suspended = ai.flags and ApplicationInfo.FLAG_SUSPENDED != 0,
                // ApplicationInfo.enabled is false for DISABLED, DISABLED_USER and DISABLED_UNTIL_USED (no binder call per app)
                disabled = !ai.enabled,
                hidden = hidden,
                installedAt = p.firstInstallTime,
                updatedAt = p.lastUpdateTime,
                version = p.versionName ?: "",
                targetSdk = ai.targetSdkVersion,
                sizeBytes = runCatching { java.io.File(ai.sourceDir).length() }.getOrDefault(0L),
                eligible = com.milad.frostpro.engine.TargetFilter.eligible(
                    com.milad.frostpro.engine.TargetFilter.fromInfo(ai, p.packageName in launchable), context.packageName),
            )
        }
        return out.sortedBy { it.label.lowercase() }
    }

    private fun usage(): Map<String, Long> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyMap()
        val now = System.currentTimeMillis()
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3L * 24 * 3600 * 1000, now) ?: return emptyMap()
        val m = HashMap<String, Long>()
        for (s in stats) if (s.lastTimeUsed > (m[s.packageName] ?: 0L)) m[s.packageName] = s.lastTimeUsed
        return m
    }

    fun hasUsageAccess(): Boolean = runCatching {
        val aom = context.getSystemService(android.app.AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) aom.unsafeCheckOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        else @Suppress("DEPRECATION") aom.checkOpNoThrow(android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName)
        mode == android.app.AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)

    fun find(pkg: String): AppInfo? = _apps.value?.firstOrNull { it.pkg == pkg }

    // ---- icons ------------------------------------------------------------------------------------------------

    private val labelCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val icons = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cachedIcon(pkg: String, px: Int, grey: Boolean = false): Bitmap? = icons.get("$pkg@$px@$grey")

    suspend fun icon(pkg: String, px: Int, grey: Boolean = false): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$pkg@$px@$grey"
        icons.get(key)?.let { return@withContext it }
        val d = runCatching {
            pm.getApplicationIcon(pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS))
        }.getOrNull() ?: return@withContext null
        val bmp = createBitmap(px, px)
        val c = Canvas(bmp)
        d.setBounds(0, 0, px, px)
        if (grey) {
            val layer = createBitmap(px, px)
            d.draw(Canvas(layer))
            val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0.1f) })
                alpha = 200
            }
            c.drawBitmap(layer, 0f, 0f, paint)
        } else d.draw(c)
        icons.put(key, bmp)
        bmp
    }
}
