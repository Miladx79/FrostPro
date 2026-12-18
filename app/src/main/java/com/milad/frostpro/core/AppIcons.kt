package com.milad.frostpro.core

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.LruCache
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** App icons and labels, cached in memory (icons by size). */
object AppIcons {
    private val icons = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val labels = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun cached(pkg: String, px: Int): Bitmap? = icons.get("$pkg@$px")

    suspend fun load(context: Context, pkg: String, px: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = "$pkg@$px"
        icons.get(key)?.let { return@withContext it }
        val pm = context.packageManager
        val d = runCatching { pm.getApplicationIcon(pm.getApplicationInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)) }.getOrNull()
            ?: return@withContext null
        val bmp = createBitmap(px, px)
        d.setBounds(0, 0, px, px)
        d.draw(Canvas(bmp))
        icons.put(key, bmp)
        bmp
    }

    fun label(context: Context, pkg: String): String = labels.getOrPut(pkg) {
        runCatching { context.packageManager.getApplicationInfo(pkg, 0).loadLabel(context.packageManager).toString() }.getOrDefault(pkg)
    }
}
