/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Portions adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se), licensed under the GNU General Public License v3.0.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine.a11y

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The words FrostPro looks for on the App-info screen, in the phone's own language.
 *
 * Primary source: the string resources of the installed Settings app (and the OEM app-info apps of MIUI/HyperOS,
 * ColorOS and One UI) read through the public PackageManager.getResourcesForApplication, for every enabled locale.
 * A built-in multilingual list (FrostPro's own) is the fallback. Matching is done on normalized text.
 */
class Labels(
    val forceStop: Set<String>,
    val confirm: Set<String>,
    val dialogTitle: Set<String>,
    val danger: Set<String>,
    /** Cancel / No words read from the Settings apps (1.1.0); [CANCEL] is the built-in list. */
    val cancel: Set<String> = emptySet(),
) {
    fun isForceStop(t: CharSequence?) = t != null && hasLabel(forceStop, norm(t))
    fun isConfirm(t: CharSequence?) = t != null && norm(t).let { hasLabel(confirm, it) || hasLabel(forceStop, it) }
    fun isDialogTitle(t: CharSequence?) = t != null && norm(t).let { n -> hasLabel(dialogTitle, n) || dialogTitle.any { n.startsWith(it) } }
    fun isDanger(t: CharSequence?) = t != null && hasLabel(danger, norm(t))
    /** A confirm word that is not also a Force-stop label. */
    fun isConfirmWord(t: CharSequence?) = t != null && norm(t).let { hasLabel(confirm, it) && !hasLabel(forceStop, it) }
    fun isCancel(t: CharSequence?) = t != null && norm(t).let { hasLabel(CANCEL, it) || hasLabel(cancel, it) }

    companion object {
        private val ZERO_WIDTH = Regex("[\\u200B\\u200D-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\u061C\\uFEFF\\u00AD]")
        /** Arabic diacritics (harakat, tanwin, shadda, sukun, hamza above / below, superscript alef) and tatweel. */
        private val MARKS = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
        private val SPACES = Regex("\\s+")

        /**
         * Lower-case, no bidi / zero-width marks, Arabic ي/ك/ى folded to Persian ی/ک, no trailing ?!.:
         * 1.3.1 (real HyperOS fa screens): the half-space ZWNJ (U+200C) and the other Unicode spaces become a normal
         * space («داده‌ها» = «داده ها»), Arabic diacritics and the hamza above are dropped («حافظهٔ» = «حافظه»),
         * ۀ → ه. Exact matching then also ignores where spaces fall ([hasLabel]: «پاک‌کردن» = «پاک کردن» = «پاککردن»).
         */
        fun norm(t: CharSequence): String = t.toString().lowercase(Locale.ROOT)
            .replace('\u200C', ' ').replace('\u00A0', ' ').replace('\u202F', ' ').replace('\u2009', ' ').replace('\u2007', ' ')
            .replace(ZERO_WIDTH, "").replace(MARKS, "")
            .replace('\u064A', '\u06CC').replace('\u0649', '\u06CC').replace('\u0643', '\u06A9').replace('\u06C0', '\u0647')
            .replace('\u0623', '\u0627').replace('\u0625', '\u0627').replace('\u0622', '\u0627')
            .trim().trimEnd('?', '؟', '!', '.', '…', ':', '؛').trim()
            .replace(SPACES, " ")

        /** [norm]ed text without any spaces: the key [hasLabel] compares. */
        fun compact(n: String): String = n.replace(" ", "")

        private val compactSets = java.util.Collections.synchronizedMap(java.util.IdentityHashMap<Set<String>, Set<String>>())

        /** Is the [norm]ed [n] exactly one of [labels] (also [norm]ed), ignoring where the spaces fall? */
        fun hasLabel(labels: Set<String>, n: String): Boolean {
            if (n in labels) return true
            if (labels.isEmpty()) return false
            val c = compactSets[labels] ?: labels.mapTo(HashSet()) { compact(it) }.also {
                if (compactSets.size > 64) compactSets.clear()
                compactSets[labels] = it
            }
            return compact(n) in c
        }

        /** Compact form for name comparison: [norm] without spaces. */
        fun key(t: CharSequence): String = norm(t).replace(" ", "")

        /**
         * Is [text] (a node on the App-info page) the name of the target app? [names] = every name the app may be shown
         * with ([com.milad.frostpro.engine.AppInspector.labelVariants]). Exact match, or the page shows the name with a
         * suffix / truncated ("Telegram X", "Digikala…"). Pure; unit-tested.
         */
        fun isIdentity(text: CharSequence, names: Collection<String>, pkg: String): Boolean {
            val t = key(text)
            if (t.isEmpty()) return false
            if (t == pkg.lowercase(Locale.ROOT)) return true
            for (n in names) {
                val k = key(n)
                if (k.isEmpty()) continue
                if (t == k) return true
                if (k.length >= 4 && t.startsWith(k)) return true
                if (t.length >= 6 && k.startsWith(t)) return true
            }
            return false
        }

        val CANCEL: Set<String> = listOf("Cancel", "No", "لغو", "انصراف", "خیر", "نه", "إلغاء", "Abbrechen", "Annuler", "Cancelar", "Отмена", "取消", "キャンセル", "취소", "İptal")
            .map { norm(it) }.toSet()
    }
}

object LabelSource {
    /** Apps that show the App-info page on various skins. */
    private val SOURCE_PACKAGES = listOf(
        "com.android.settings",
        "com.miui.securitycenter",       // MIUI / HyperOS app details
        "com.xiaomi.misettings",
        "com.coloros.safecenter", "com.oplus.safecenter", // ColorOS / OxygenOS
        "com.samsung.android.settings",
        "com.android.permissioncontroller",
    )

    // 1.1.0: "menu_item_force_stop" is the real key in com.miui.securitycenter (HyperOS / MIUI app details) and
    // "oplus_force_stop" the ColorOS / OxygenOS confirm label — both from SD Maid SE's per-ROM specs (GPL-3.0,
    // d4rken-org: HyperOsLabels.kt, ColorOSLabels.kt).
    private val FORCE_STOP_KEYS = listOf("force_stop", "menu_item_force_stop", "oplus_force_stop", "force_stop_button", "app_manager_force_stop", "am_force_stop", "force_close", "common_force_stop", "app_manager_force_stop_text", "force_stop_app")
    private val CONFIRM_KEYS = listOf("dlg_ok", "okay", "ok", "app_manager_dlg_ok", "dialog_ok", "yes", "confirm", "ok_button", "button_ok", "app_manager_force_stop_ok")
    private val CANCEL_KEYS = listOf("cancel", "dlg_cancel", "app_manager_dlg_cancel")
    private val TITLE_KEYS = listOf("force_stop_dlg_title", "app_manager_force_stop_dlg_title", "force_stop_dialog_title")
    private val DANGER_KEYS = listOf("uninstall_text", "disable_text", "uninstall_all_users_text", "clear_user_data_text", "archive", "app_archive_button", "uninstall")

    /** FrostPro's own fallback words (several languages). */
    private val BUILTIN_FORCE_STOP = listOf(
        // HyperOS 3 (Android 16) relabels the button "Close app" / «Закрыть» (SD Maid SE HyperOsLabels fallbacks)
        "Close app", "Закрыть",
        "Force stop", "Force Stop", "FORCE STOP", "Force close", "Stop",
        "توقف اجباری", "اجبار به توقف", "متوقف کردن اجباری", "توقف اجباری برنامه", "بستن اجباری", "خروج اجباری", "توقف اجبارى", "فرض الإيقاف", "إيقاف إجباري",
        "Forzar detención", "Forzar cierre", "Stopp erzwingen", "Beenden erzwingen", "Forcer l'arrêt", "Forcer l’arrêt",
        "Forçar parada", "Forçar paragem", "Forza arresto", "Termina", "Arresto forzato", "Paksa berhenti", "Hentikan paksa",
        "Остановить", "Принудительно остановить", "Зупинити", "Durmaya zorla", "Zorla durdur", "Wymuś zatrzymanie",
        "Forceer stoppen", "Tvångsstoppa", "Tving stopp", "Pakota pysäytys", "Vynutit ukončení",
        "强行停止", "强制停止", "结束运行", "強制停止", "強制終了", "강제 중지", "बलपूर्वक रोकें", "Buộc dừng", "บังคับหยุด",
    )
    private val BUILTIN_CONFIRM = listOf(
        "OK", "Ok", "Okay", "Yes", "Confirm", "تأیید", "باشه", "تایید", "بله", "قبول", "متوقف شود", "حسناً", "موافق", "Aceptar", "Sí",
        "Bestätigen", "Ja", "Valider", "Oui", "Confirmar", "Sim", "Conferma", "Sì", "Oke", "Ya", "ОК", "Да", "Tamam", "Evet",
        "确定", "確定", "확인", "ठीक है", "Đồng ý", "ตกลง",
    )
    private val BUILTIN_TITLE = listOf("Force stop?", "Force stop", "Force stop app?", "توقف اجباری؟", "اجبار به توقف؟", "توقف اجباری برنامه؟",
        // 2.0.1: MIUI / HyperOS SecurityCenter fa app_manager_force_stop_dlg_title
        "به اجبار متوقف شود؟", "強行停止？", "强行停止？")
    private val BUILTIN_DANGER = listOf(
        "Uninstall", "Disable", "Archive", "Clear data", "Clear storage", "Uninstall updates",
        "حذف نصب", "غیرفعال کردن", "غیرفعال", "بایگانی", "پاک کردن داده", "حذف", "卸载", "停用", "Desinstalar", "Deinstallieren", "Désinstaller",
    )

    private val cached = KeyedCache<Labels>()

    /**
     * 1.3.0: the cache key holds the version of every source app as well as the languages, so the words are read
     * again when Settings or the Security app is updated from the store (a new HyperOS SecurityCenter can rename its
     * buttons; 1.2.0 kept the old words until FrostPro restarted).
     */
    private fun key(context: Context, locales: List<Locale>): String =
        LabelCacheKey.of(locales.map { it.toLanguageTag() }, versions(context))

    private fun versions(context: Context): List<String> {
        val pm = context.packageManager
        return SOURCE_PACKAGES.map { p ->
            runCatching {
                val pi = pm.getPackageInfo(p, PackageManager.MATCH_DISABLED_COMPONENTS)
                @Suppress("DEPRECATION") val v = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
                "$p@$v:${pi.lastUpdateTime}"
            }.getOrDefault("$p@-")
        }
    }

    fun get(context: Context): Labels {
        val locales = currentLocales()
        return cached.get(key(context, locales)) { load(context, locales) }
    }

    /** Forget the words (they are read again on the next run). */
    fun invalidate() { cached.clear(); cachedCache.clear() }

    private fun currentLocales(): List<Locale> {
        val list = LocaleList.getDefault()
        val out = ArrayList<Locale>()
        for (i in 0 until list.size()) out += list[i]
        val sys = Resources.getSystem().configuration.locales
        for (i in 0 until sys.size()) if (sys[i] !in out) out += sys[i]
        if (out.none { it.language == "en" }) out += Locale.ENGLISH
        return out
    }

    @SuppressLint("DiscouragedApi")
    private fun load(context: Context, locales: List<Locale>): Labels {
        val fs = HashSet<String>(); val ok = HashSet<String>(); val title = HashSet<String>(); val danger = HashSet<String>(); val cancel = HashSet<String>()
        val pm = context.packageManager
        for (pkg in SOURCE_PACKAGES) {
            val base = runCatching { pm.getResourcesForApplication(pkg) }.getOrNull() ?: continue
            for (loc in locales) {
                val res = localized(base, loc)
                fun read(keys: List<String>, into: MutableSet<String>) {
                    for (k in keys) {
                        val id = res.getIdentifier(k, "string", pkg)
                        if (id != 0) runCatching { res.getString(id) }.getOrNull()?.takeIf { it.isNotBlank() && it.length < 40 }?.let { into += Labels.norm(it) }
                    }
                }
                read(FORCE_STOP_KEYS, fs); read(CONFIRM_KEYS, ok); read(TITLE_KEYS, title); read(DANGER_KEYS, danger); read(CANCEL_KEYS, cancel)
            }
        }
        // the framework's own OK / Yes
        for (loc in locales) {
            val res = localized(Resources.getSystem(), loc)
            runCatching { ok += Labels.norm(res.getString(android.R.string.ok)) }
            runCatching { ok += Labels.norm(res.getString(android.R.string.yes)) }
        }
        BUILTIN_FORCE_STOP.forEach { fs += Labels.norm(it) }
        BUILTIN_CONFIRM.forEach { ok += Labels.norm(it) }
        BUILTIN_TITLE.forEach { title += Labels.norm(it) }
        BUILTIN_DANGER.forEach { danger += Labels.norm(it) }
        // a word must never be both a target and a danger
        danger.removeAll(fs); danger.removeAll(ok)
        fs.remove(""); ok.remove("")
        // a cancel word is never a confirm / force-stop word (some ROMs reuse short words)
        cancel.removeAll(fs); cancel.removeAll(ok); cancel.remove("")
        return Labels(fs, ok, title, danger, cancel)
    }

    // ---- 1.2.0: clear cache (keys from SD Maid SE's AOSP / HyperOS AppCleaner label sources, GPL-3.0) -----------
    private val CACHE_KEYS = listOf("clear_cache_btn_text", "app_manager_clear_cache", "storage_app_detail_clear_cache")
    private val CACHE_TITLE_KEYS = listOf("app_manager_dlg_clear_cache_title", "clear_cache_dlg_title", "storage_app_detail_clear_cache_title")
    private val DATA_KEYS = listOf("app_manager_menu_clear_data", "app_manager_clear_all_data", "clear_user_data_text",
        "clear_data_dlg_title", "app_manager_clear_data", "app_manager_dlg_clear_data_title", "clear_storage", "clear_storage_text",
        "app_manager_clear_data_dlg_title", "app_manager_clear_dlg_title")
    private val STORAGE_KEYS = listOf("storage_settings_for_app", "storage_use", "storage_settings", "app_manager_storage")
    private val MANAGE_SPACE_KEYS = listOf("app_manager_manage_space", "manage_space_text", "app_manager_menu_manage_space", "manage_space")

    private val cachedCache = KeyedCache<com.milad.frostpro.engine.cache.CacheLabels>()

    /** The clear-cache words of this phone's Settings apps in every enabled language, plus FrostPro's built-ins. */
    @SuppressLint("DiscouragedApi")
    fun cache(context: Context): com.milad.frostpro.engine.cache.CacheLabels {
        val locales = currentLocales()
        return cachedCache.get(key(context, locales)) { loadCache(context, locales) }
    }

    @SuppressLint("DiscouragedApi")
    private fun loadCache(context: Context, locales: List<Locale>): com.milad.frostpro.engine.cache.CacheLabels {
        val b = com.milad.frostpro.engine.cache.CacheLabels.builtin()
        val cc = HashSet(b.clearCache); val title = HashSet(b.cacheTitle); val data = HashSet(b.clearData)
        val storage = HashSet(b.storageEntry); val manage = HashSet(b.manageSpace); val openers = HashSet<String>()
        val pm = context.packageManager
        for (pkg in SOURCE_PACKAGES) {
            val base = runCatching { pm.getResourcesForApplication(pkg) }.getOrNull() ?: continue
            for (loc in locales) {
                val res = localized(base, loc)
                fun read(keys: List<String>, into: MutableSet<String>, max: Int = 48) {
                    for (k in keys) {
                        val id = res.getIdentifier(k, "string", pkg)
                        if (id != 0) runCatching { res.getString(id) }.getOrNull()?.takeIf { it.isNotBlank() && it.length < max }?.let { into += Labels.norm(it) }
                    }
                }
                read(CACHE_KEYS, cc); read(CACHE_TITLE_KEYS, title, 80); read(DATA_KEYS, data, 80); read(STORAGE_KEYS, storage); read(MANAGE_SPACE_KEYS, manage)
                if (pkg == "com.miui.securitycenter") read(listOf("app_manager_menu_clear_data", "app_manager_clear_all_data"), openers)
            }
        }
        // A word is never both: anything that also means "data" is dropped from the cache / storage sets.
        cc.removeAll(data); title.removeAll(data); storage.removeAll(data); manage.removeAll(cc)
        cc.remove(""); title.remove(""); storage.remove("")
        com.milad.frostpro.engine.cache.CacheSafety.sheetOpenerExtra = openers
        val fs = get(context)
        val out = com.milad.frostpro.engine.cache.CacheLabels(cc, title, data, storage, manage,
            confirm = (fs.confirm - fs.forceStop) + b.confirm, cancel = fs.cancel + b.cancel)
        return out
    }

    @Suppress("DEPRECATION")
    private fun localized(base: Resources, locale: Locale): Resources {
        val conf = Configuration(base.configuration)
        conf.setLocale(locale)
        if (Build.VERSION.SDK_INT >= 24) conf.setLocales(LocaleList(locale))
        return Resources(base.assets, base.displayMetrics, conf)
    }

    /** Is [pkg] installed (used to pick the OEM flow). */
    fun has(context: Context, pkg: String) = runCatching { context.packageManager.getPackageInfo(pkg, PackageManager.MATCH_DISABLED_COMPONENTS); true }.getOrDefault(false)
}

/** A value loaded for a key and loaded again when the key changes (pure; unit-tested). */
class KeyedCache<T : Any> {
    private var key: String? = null
    private var value: T? = null
    @Synchronized fun get(k: String, load: () -> T): T {
        val v = value
        if (v != null && k == key) return v
        return load().also { value = it; key = k }
    }
    @Synchronized fun clear() { key = null; value = null }
}

/** The label cache key: languages + "package@version:updateTime" of each source app (pure; unit-tested). */
object LabelCacheKey {
    fun of(locales: List<String>, versions: List<String>): String = locales.joinToString(",") + "|" + versions.joinToString(",")
}
