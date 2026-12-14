package com.miladx79.frostpro.engine

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager

/**
 * Packages FrostPro never touches. FrostPro's own list (written from Android's documented core components and the
 * privilege tools it depends on), plus what is a default on this phone right now: launcher, keyboard, dialer, SMS,
 * enabled accessibility services and device admins. Freezing any of these can lock the user out of their phone.
 */
class SafetyGuard(private val context: Context) {

    private val always = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.telephony",
        "com.android.providers.settings",
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.google.android.providers.media.module",
        "com.android.providers.contacts",
        "com.android.providers.downloads",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.shell",
        "com.android.nfc",
        "com.android.bluetooth",
        "com.android.networkstack",
        "com.google.android.networkstack",
        "com.android.networkstack.tethering",
        "com.android.se",
        "com.android.keychain",
        "com.android.inputdevices",
        "com.android.externalstorage",
        "com.android.location.fused",
        "com.android.wifi.resources",
        "com.google.android.ext.services",
        "com.android.ext.services",
        "com.android.emergency",
        "com.google.android.gsf",
        "com.android.vending.billing",
        // Xiaomi / Samsung / Oppo core
        "com.miui.securitycenter",
        "com.lbe.security.miui",
        "com.miui.core",
        "com.samsung.android.providers.context",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        // privilege tools FrostPro relies on
        "moe.shizuku.privileged.api",
        "com.rosan.dhizuku",
        "com.topjohnwu.magisk",
        "io.github.huskydg.magisk",
        "io.github.vvb2060.magisk",
        "me.weishu.kernelsu",
        "me.bmax.apatch",
        "com.oasisfeng.island",
        "com.oasisfeng.island.fdroid",
    )

    /** Apps that may be force-stopped but never disabled / hidden / suspended (a deep freeze breaks the phone). */
    private val noDeep = setOf(
        "com.google.android.gms",
        "com.android.vending",
        "com.google.android.webview",
        "com.android.webview",
        "com.android.chrome",
        "com.google.android.inputmethod.latin",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.sec.android.app.launcher",
    )

    @Volatile private var cachedDefaults: Set<String> = emptySet()
    @Volatile private var cachedAt = 0L

    fun isAlwaysProtected(pkg: String) = pkg == context.packageName || pkg in always

    /** Defaults of this phone (cached 30 s). */
    fun dynamicProtected(): Set<String> {
        val now = System.currentTimeMillis()
        if (now - cachedAt < 30_000) return cachedDefaults
        val s = HashSet<String>()
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                ?.takeIf { it != "android" }?.let(s::add)
        }
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
                ?.substringBefore('/')?.takeIf { it.isNotBlank() }?.let(s::add)
        }
        runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let(s::add) }
        runCatching { Telephony.Sms.getDefaultSmsPackage(context)?.let(s::add) }
        runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')?.mapNotNull { it.substringBefore('/').takeIf { p -> p.isNotBlank() } }?.let(s::addAll)
        }
        runCatching {
            context.getSystemService(DevicePolicyManager::class.java)?.activeAdmins?.forEach { s.add(it.packageName) }
        }
        s.remove(context.packageName) // handled by isAlwaysProtected
        cachedDefaults = s
        cachedAt = now
        return s
    }

    /** null = allowed; otherwise why not. */
    fun check(pkg: String, level: Level, protectDefaults: Boolean): SkipReason? = when {
        pkg == context.packageName -> SkipReason.SELF
        pkg in always -> SkipReason.PROTECTED
        protectDefaults && pkg in dynamicProtected() -> SkipReason.PROTECTED
        level.rank >= Level.SUSPEND.rank && pkg in noDeep -> SkipReason.PROTECTED
        else -> null
    }

    fun isProtected(pkg: String, protectDefaults: Boolean = true) = check(pkg, Level.FORCE_STOP, protectDefaults) != null

    /** Deep freeze is refused for these even though force-stop is allowed. */
    fun deepRefused(pkg: String) = pkg in noDeep
}
