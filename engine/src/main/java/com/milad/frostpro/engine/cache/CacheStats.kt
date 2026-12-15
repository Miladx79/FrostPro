package com.milad.frostpro.engine.cache

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Process
import android.os.storage.StorageManager

/**
 * Cache sizes from Android's StorageStatsManager (API 26+). For other apps this needs Usage access
 * (PACKAGE_USAGE_STATS), which FrostPro already asks for; FrostPro's own size is always readable.
 * StorageStats.cacheBytes covers the internal and the external (Android/data/<pkg>/cache) cache.
 */
object CacheStats {

    /** Cache bytes of [pkg], or null when Android refuses (no Usage access) or the app is gone. */
    fun cacheOf(context: Context, pkg: String): Long? = runCatching {
        val ssm = context.getSystemService(StorageStatsManager::class.java) ?: return null
        val ai = context.packageManager.getApplicationInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS)
        ssm.queryStatsForPackage(ai.storageUuid ?: StorageManager.UUID_DEFAULT, pkg, Process.myUserHandle()).cacheBytes
    }.getOrNull()

    /** Can FrostPro read other apps' sizes right now? */
    fun canRead(context: Context): Boolean {
        val probe = listOf("com.android.settings", "com.android.vending", "com.google.android.gms")
            .firstOrNull { p -> runCatching { context.packageManager.getApplicationInfo(p, 0); true }.getOrDefault(false) } ?: return false
        return cacheOf(context, probe) != null
    }

    /**
     * Scans every installed app that can run (TargetFilter rules are applied by the caller) and returns its cache
     * and data sizes. [onProgress] gets (done, total).
     */
    fun scan(context: Context, apps: List<ApplicationInfo>, label: (ApplicationInfo) -> String, onProgress: (Int, Int) -> Unit = { _, _ -> }): CacheScan {
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val user = Process.myUserHandle()
        var known = false
        val items = ArrayList<CacheItem>(apps.size)
        for ((i, ai) in apps.withIndex()) {
            val st = runCatching { ssm?.queryStatsForPackage(ai.storageUuid ?: StorageManager.UUID_DEFAULT, ai.packageName, user) }.getOrNull()
            if (st != null && ai.packageName != context.packageName) known = true
            items += CacheItem(
                pkg = ai.packageName,
                label = runCatching { label(ai) }.getOrDefault(ai.packageName),
                cacheBytes = st?.cacheBytes ?: -1L,
                system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                dataBytes = st?.let { it.dataBytes + it.appBytes } ?: -1L,
            )
            if (i % 8 == 0) onProgress(i, apps.size)
        }
        onProgress(apps.size, apps.size)
        return CacheScan(items, System.currentTimeMillis(), sizesKnown = known)
    }
}
