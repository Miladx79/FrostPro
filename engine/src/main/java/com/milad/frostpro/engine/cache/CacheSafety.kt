/*
 * FrostPro — Copyright (C) 2026 Miladx79
 * Label lists partly adapted from SD Maid SE — Copyright (C) darken (d4rken-org) and contributors
 * (https://github.com/d4rken-org/sdmaid-se: app-tool-appcleaner/.../automation/specs/aosp + hyperos label sources),
 * licensed under the GNU General Public License v3.0.
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
 * License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later
 * version. This program is distributed WITHOUT ANY WARRANTY; see <https://www.gnu.org/licenses/>.
 */
package com.milad.frostpro.engine.cache

import com.milad.frostpro.engine.a11y.Labels

/**
 * The words of the clear-cache flow on the App-info screens, normalized with [Labels.norm].
 * Loaded from the Settings apps' own resources in every enabled language ([com.milad.frostpro.engine.a11y.LabelSource.cache])
 * plus the built-in lists below.
 */
class CacheLabels(
    /** "Clear cache" (AOSP button, HyperOS sheet option). */
    val clearCache: Set<String>,
    /** "Clear cache?" dialog titles. */
    val cacheTitle: Set<String>,
    /** DANGER: "Clear data", "Clear storage", "Clear all data", "Delete app data?" … — never confirmed. */
    val clearData: Set<String>,
    /** The App-info entry that opens the app's storage page ("Storage & cache"). Navigation only. */
    val storageEntry: Set<String>,
    /** "Manage space" (HyperOS shows it instead of Clear data for apps without cache). */
    val manageSpace: Set<String> = emptySet(),
    /** OK / confirm words (for a dialog without android:id/button1). */
    val confirm: Set<String> = emptySet(),
    val cancel: Set<String> = emptySet(),
) {
    companion object {
        /** Built-in lists only (unit tests and the fallback when Settings' resources cannot be read). */
        fun builtin(): CacheLabels = CacheLabels(
            clearCache = CacheSafety.BUILTIN_CLEAR_CACHE.map(Labels::norm).toSet(),
            cacheTitle = CacheSafety.BUILTIN_CACHE_TITLE.map(Labels::norm).toSet(),
            clearData = CacheSafety.BUILTIN_CLEAR_DATA.map(Labels::norm).toSet(),
            storageEntry = CacheSafety.BUILTIN_STORAGE_ENTRY.map(Labels::norm).toSet(),
            confirm = listOf("OK", "Ok", "Okay", "Yes", "Confirm", "تأیید", "تایید", "باشه", "بله", "حسناً", "موافق", "ОК", "Да", "确定", "確定", "확인", "Aceptar", "Tamam")
                .map(Labels::norm).toSet(),
            cancel = Labels.CANCEL,
        )
    }
}

/**
 * The guard rails of the Accessibility clear-cache flow (pure; unit-tested). The one thing that must never happen is a
 * tap that wipes an app's data (logins, chats, settings). Rules:
 *
 *  1. A node is a **clear-cache target** only when its text is a known clear-cache label, or names the cache
 *     ([CACHE_WORDS]) — and in both cases it must contain no data / storage word ([DATA_WORDS]) and must not be a
 *     known clear-data label. "Clear storage", "Clear data", "Clear all data", «پاک کردن داده‌ها» are never targets.
 *  2. The only data-worded node FrostPro ever taps is HyperOS / MIUI's "Clear data" *menu* button in the Security
 *     app's App info, which only opens a sheet (Clear all data / Clear cache / Cancel). That tap is allowed only for
 *     that exact label, only in `com.miui.securitycenter`, and it is never confirmed by itself.
 *  3. A confirmation dialog is accepted only when it names the cache and shows no clear-data wording ([dialog]).
 *     Anything else (unknown dialog, "Delete app data?") is cancelled, never confirmed.
 */
object CacheSafety {

    /** Substrings that mean user data / storage (normalized: lower-case, no ZWNJ, Persian ی/ک). */
    val DATA_WORDS: List<String> = listOf(
        "data", "storage", "داده", "ذخیره", "بيانات", "البيانات", "datos", "dados", "daten", "données", "donnees", "dati",
        "gegevens", "dane", "danych", "veri", "данные", "данных", "дані", "даних", "хранилищ", "сховищ", "数据", "資料", "存储", "儲存",
        "データ", "ストレージ", "데이터", "저장", "almacenamiento", "armazenamento", "archiviazione", "stockage", "speicher leeren",
        "penyimpanan", "dữ liệu", "ข้อมูล", "डेटा", "डाटा", "úložiště", "tárhely", "adat", "δεδομέν",
    ).map { Labels.norm(it) }

    /** Substrings that name the cache. */
    val CACHE_WORDS: List<String> = listOf(
        "cache", "حافظه پنهان", "حافظهٔ پنهان", "کش", "کَش", "ذاکرة التخزين المؤقت", "الذاكرة المؤقتة", "caché", "кэш", "кеш",
        "缓存", "暫存", "快取", "キャッシュ", "캐시", "önbellek", "pamięć podręczn", "mezipaměť", "gyorsítótár", "predmemorij",
        "predpomnilnik", "bộ nhớ đệm", "แคช", "कैश", "कैशे", "välimuisti", "vahemälu", "memoria cache", "memória cache",
    ).map { Labels.norm(it) }

    /** Verbs of a clear action: a fuzzy cache match must also say "clear" (a "Cache  12 MB" row is not a button). */
    val CLEAR_VERBS: List<String> = listOf(
        "clear", "delete", "empty", "wipe", "erase", "پاک", "حذف", "مسح", "очист", "удал", "limpiar", "borrar", "eliminar", "vider", "effacer",
        "leeren", "löschen", "svuota", "cancella", "limpar", "apagar", "清除", "清理", "删除", "削除", "クリア", "지우", "삭제", "temizle", "hapus",
        "bersihkan", "kosongkan", "xóa", "ล้าง", "wyczyść", "usuń", "vymazat", "törl", "मिटा", "साफ़",
    ).map { Labels.norm(it) }

    // ---- built-in labels (fallback; the phone's own Settings strings are read first) -------------------------

    val BUILTIN_CLEAR_CACHE = listOf(
        // AOSP clear_cache_btn_text / HyperOS app_manager_clear_cache (SD Maid SE lists)
        "Clear cache", "Clear Cache", "CLEAR CACHE", "پاک کردن حافظهٔ پنهان", "پاک کردن حافظه پنهان", "پاک‌سازی حافظه پنهان",
        "پاکسازی حافظه پنهان", "پاک کردن کش", "پاک‌سازی کش", "مسح ذاكرة التخزين المؤقت", "مسح الذاكرة المؤقتة", "Очистить кэш", "Очистить кеш",
        "Очистити кеш", "Önbelleği temizle", "Cache leeren", "Cache löschen", "Borrar caché", "Limpiar caché", "Vider le cache",
        "Limpar cache", "Svuota la cache", "Svuota cache", "清除缓存", "清除暫存", "清除快取", "キャッシュを削除", "キャッシュをクリア",
        "캐시 지우기", "캐시 삭제", "Hapus cache", "Bersihkan cache", "कैश साफ़ करें", "कैशे मिटाएं", "Xóa bộ nhớ đệm", "ล้างแคช",
        "ล้างหน่วยความจำแคช", "Wyczyść pamięć podręczną",
    )
    val BUILTIN_CACHE_TITLE = listOf(
        "Clear cache?", "حافظه پنهان پاک شود؟", "حافظهٔ پنهان پاک شود؟", "پاک کردن حافظه پنهان؟", "مسح الذاكرة المؤقتة؟", "Очистить кэш?",
        "Очистити кеш?", "Önbellek temizlensin mi?", "Cache löschen?", "¿Borrar caché?", "Vider le cache?", "Limpar cache?",
        "Svuotare la cache?", "确定清除应用缓存？", "確定清除應用暫存？", "キャッシュをクリアしますか？", "캐시를 지우시겠습니까?", "Hapus cache?",
        "Xóa bộ nhớ đệm?", "ล้างแคช?", "Wyczyścić pamięć podręczną?",
    )
    /** Never a target, never confirmed. */
    val BUILTIN_CLEAR_DATA = listOf(
        "Clear data", "Clear all data", "Clear storage", "Delete app data?", "Clear app data?", "Clear data?", "Erase app data?",
        "Delete all data", "Manage storage", "Clear user data",
        "پاک کردن داده‌ها", "پاک کردن داده", "پاک کردن همه داده‌ها", "پاک کردن فضای ذخیره‌سازی", "پاک کردن داده‌های برنامه", "داده‌های برنامه حذف شود؟",
        "حذف داده‌های برنامه؟", "پاک‌سازی داده‌ها", "پاک کردن تمام داده‌ها",
        "مسح البيانات", "مسح جميع البيانات", "Очистить", "Очистить данные", "Очистить хранилище", "Стереть данные", "Очистити дані",
        "Verileri temizle", "Daten löschen", "Speicher leeren", "Borrar datos", "Limpiar datos", "Effacer les données", "Limpar dados",
        "Elimina dati", "Cancella dati", "清除数据", "清除資料", "清除全部数据", "データを削除", "データをクリア", "데이터 지우기", "데이터 삭제",
        "Hapus data", "डेटा मिटाएं", "Xóa dữ liệu", "ล้างข้อมูล", "Wyczyść dane",
    )
    val BUILTIN_STORAGE_ENTRY = listOf(
        "Storage & cache", "Storage and cache", "Storage usage", "Storage", "فضای ذخیره‌سازی و حافظه پنهان", "فضای ذخیره‌سازی و حافظهٔ پنهان",
        "فضای ذخیره‌سازی", "حافظه", "التخزين وذاكرة التخزين المؤقت", "مساحة التخزين", "Хранилище и кэш", "Хранилище и кеш", "Память и кэш",
        "Хранилище", "Сховище та кеш", "Depolama alanı ve önbellek", "Depolama", "Speicher und Cache", "Speicher", "Almacenamiento y caché",
        "Almacenamiento", "Stockage et cache", "Stockage", "Armazenamento e cache", "Armazenamento", "Spazio di archiviazione e cache",
        "Memoria archiviazione", "存储和缓存", "存储", "儲存空間與快取", "ストレージとキャッシュ", "ストレージ", "저장용량 및 캐시", "저장공간",
        "Penyimpanan & cache", "Penyimpanan", "Bộ nhớ và bộ nhớ đệm", "Bộ nhớ", "พื้นที่เก็บข้อมูลและแคช",
    )

    // ---- classification ---------------------------------------------------------------------------------------

    private fun has(n: String, words: List<String>) = words.any { it.isNotEmpty() && n.contains(it) }

    /** Text that would delete user data if confirmed (never a target). */
    fun isDataDanger(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (n in l.clearData) return true
        return has(n, DATA_WORDS)
    }

    /** May this text be tapped as the clear-cache action? (Rule 1.) */
    fun isClearCacheTarget(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (n.length > 48) return false
        if (isDataDanger(text, l)) return false
        if (n in l.clearCache) return true
        // e.g. a ROM that words it differently: must still say "cache", say "clear" and be short like a button
        return has(n, CACHE_WORDS) && has(n, CLEAR_VERBS) && n.length <= 32 && n !in l.cacheTitle
    }

    /** HyperOS / MIUI Security-app "Clear data" menu button (opens the sheet). Rule 2. */
    fun isSheetOpener(text: CharSequence?, windowPackage: String?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank() || windowPackage !in SHEET_PACKAGES) return false
        val n = Labels.norm(text)
        return n in l.clearData && n in l.sheetOpeners()
    }

    /** "Storage & cache" entry on App info: navigation only, never a destructive action. */
    fun isStorageEntry(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (n in l.clearData) return false
        if (n.startsWith("clear") || n.startsWith("پاک") || n.startsWith("delete") || n.startsWith("حذف")) return false
        return n in l.storageEntry
    }

    enum class Dialog { SAFE, UNSAFE, UNKNOWN }

    /**
     * What a confirmation dialog is about, from its texts (title, message; not its buttons). SAFE only when one text
     * names the cache (a cache title / label, or a short text with a cache word and no data word) and no text is a
     * clear-data title / label. A sheet that still lists "Clear all data" next to "Clear cache" is UNSAFE: confirming
     * there could pick the wrong row.
     */
    fun dialog(texts: Collection<CharSequence>, l: CacheLabels): Dialog {
        var cache = false
        for (t in texts) {
            if (t.isBlank()) continue
            val n = Labels.norm(t)
            if (n in l.clearData) return Dialog.UNSAFE
            val hasCache = has(n, CACHE_WORDS)
            val hasData = has(n, DATA_WORDS)
            // a short data-worded text without the cache ("Delete app data?", "Clear storage") is a data dialog
            if (hasData && !hasCache && n.length <= 60) return Dialog.UNSAFE
            if (n in l.cacheTitle || n in l.clearCache || l.cacheTitle.any { it.length >= 4 && n.startsWith(it) }) { cache = true; continue }
            if (hasCache && !hasData && n.length <= 60) { cache = true; continue }
            // a longer text that starts like a clear-data label and never mentions the cache
            if (!hasCache && l.clearData.any { it.length >= 6 && n.startsWith(it) }) return Dialog.UNSAFE
        }
        return if (cache) Dialog.SAFE else Dialog.UNKNOWN
    }

    /** May this button confirm a SAFE dialog? A confirm word or the clear-cache label itself; never data / cancel. */
    fun isConfirmButton(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (isDataDanger(text, l) || n in l.cancel || n in Labels.CANCEL) return false
        return n in l.confirm || n in l.clearCache || isClearCacheTarget(text, l)
    }

    /** Apps whose App info has the "Clear data" menu → sheet flow (HyperOS / MIUI Security app). */
    val SHEET_PACKAGES = setOf("com.miui.securitycenter")

    private val OPENERS = listOf("Clear data", "پاک کردن داده‌ها", "Очистить", "Очистити дані", "مسح البيانات", "Verileri temizle", "Daten löschen",
        "Limpiar datos", "Borrar datos", "Effacer les données", "Limpar dados", "Elimina dati", "清除数据", "清除資料", "データをクリア", "데이터 지우기",
        "Hapus data", "डेटा मिटाएं", "Xóa dữ liệu", "ล้างข้อมูล", "Wyczyść dane").map(Labels::norm).toSet()

    /**
     * The HyperOS menu-button labels: resources "app_manager_menu_clear_data" / "app_manager_clear_all_data" + built-ins.
     * HyperOS 2 words the menu "Clear all data" for every app; HyperOS 3 only for apps without cache. Either way the
     * tap opens a sheet / dialog, and only a cache row or a cache dialog is ever pressed after it.
     */
    private fun CacheLabels.sheetOpeners(): Set<String> = sheetOpenerExtra + OPENERS + ALL_DATA

    private val ALL_DATA = listOf("Clear all data", "پاک کردن همه داده‌ها", "پاک کردن تمام داده‌ها", "مسح جميع البيانات", "清除全部数据", "Delete all data")
        .map(Labels::norm).toSet()

    /** Filled by LabelSource from com.miui.securitycenter's menu labels in every language. */
    @Volatile var sheetOpenerExtra: Set<String> = emptySet()
}
