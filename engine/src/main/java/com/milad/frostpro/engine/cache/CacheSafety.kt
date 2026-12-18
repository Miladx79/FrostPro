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
            manageSpace = CacheSafety.BUILTIN_MANAGE_SPACE.map(Labels::norm).toSet(),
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
 *  1. A node is a **clear-cache target** only when its text is exactly a known clear-cache label (no fuzzy match)
 *     and it contains no data / storage / "all" word ([DATA_WORDS], [mentionsAll]) and is not a known clear-data label. "Clear storage", "Clear data", "Clear all data", «پاک کردن داده‌ها» are never targets.
 *  2. The only data-worded node FrostPro ever taps is HyperOS / MIUI's "Clear data" *menu* button in the Security
 *     app's App info, which only opens a sheet (Clear all data / Clear cache / Cancel). That tap is allowed only for
 *     that exact label, only in `com.miui.securitycenter`, and it is never confirmed by itself.
 *  3. A confirmation dialog is accepted only when it names the cache and no text or button mentions data, storage or
 *     "all" ([dialogAction]). A data / all dialog is cancelled at once and the app is aborted; an unknown one is
 *     cancelled at the deadline. Never confirmed.
 *  4. The HyperOS sheet: only a distinct row that is exactly "Clear cache" ([sheet]); no such row → Back.
 */
object CacheSafety {

    /** Substrings that mean user data / storage (normalized: lower-case, no ZWNJ, Persian ی/ک). */
    val DATA_WORDS: List<String> = listOf(
        "data", "storage", "داده", "ذخیره", "اطلاعات", "بيانات", "البيانات", "datos", "dados", "daten", "données", "donnees", "dati",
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
        "پاکسازی حافظه پنهان", "پاک کردن کش", "پاک‌سازی کش",
        // 1.3.1: Persian wordings seen on HyperOS / MIUI builds (normalisation also folds ZWNJ, ۀ / ٔ and Arabic ی / ک)
        "پاک کردن حافظهٔ موقت", "پاک کردن حافظه موقت", "پاک‌سازی حافظهٔ پنهان", "پاک کردن حافظهٔ نهان", "پاک کردن حافظه نهان",
        "پاک کردن حافظهٔ کش", "پاک کردن حافظه کش", "پاک کردن کَش", "حذف حافظهٔ پنهان", "حذف حافظه پنهان", "پاک کردن حافظه‌ی پنهان", "مسح ذاكرة التخزين المؤقت", "مسح الذاكرة المؤقتة", "Очистить кэш", "Очистить кеш",
        "Очистити кеш", "Önbelleği temizle", "Cache leeren", "Cache löschen", "Borrar caché", "Limpiar caché", "Vider le cache",
        "Limpar cache", "Svuota la cache", "Svuota cache", "清除缓存", "清除暫存", "清除快取", "キャッシュを削除", "キャッシュをクリア",
        "캐시 지우기", "캐시 삭제", "Hapus cache", "Bersihkan cache", "कैश साफ़ करें", "कैशे मिटाएं", "Xóa bộ nhớ đệm", "ล้างแคช",
        "ล้างหน่วยความจำแคช", "Wyczyść pamięć podręczną",
        // 2.0.1: MIUI / HyperOS SecurityCenter fa (values-fa-rIR app_manager_clear_cache / storage_app_detail_clear_cache,
        // github.com/Dissociable/MIUI-XML-12-PERSIAN; SD Maid SE HyperOsLabels fa fallback «پاک‌سازی حافظه پنهان»)
        "پاک‌سازی حافظه پنهان", "پاکسازی حافظهٔ پنهان", "پاک‌سازی حافظهٔ پنهان", "پاک کردن حافظه‌ی پنهان", "پاک‌سازی کش", "پاک‌کردن حافظه پنهان",
    )
    val BUILTIN_CACHE_TITLE = listOf(
        "Clear cache?", "حافظه پنهان پاک شود؟", "حافظهٔ پنهان پاک شود؟", "پاک کردن حافظه پنهان؟", "مسح الذاكرة المؤقتة؟", "Очистить кэш?",
        "Очистити кеш?", "Önbellek temizlensin mi?", "Cache löschen?", "¿Borrar caché?", "Vider le cache?", "Limpar cache?",
        "Svuotare la cache?", "确定清除应用缓存？", "確定清除應用暫存？", "キャッシュをクリアしますか？", "캐시를 지우시겠습니까?", "Hapus cache?",
        "Xóa bộ nhớ đệm?", "ล้างแคช?", "Wyczyścić pamięć podręczną?",
        // 2.0.1: MIUI / HyperOS SecurityCenter fa: app_manager_dlg_clear_cache_title, storage_app_detail_clear_cache_title
        "حافظه پنهان پاک شود؟", "حافظهٔ پنهان پاک شود؟", "حافظه پنهان برنامه پاک‌سازی شود؟", "حافظه پنهان پاک‌سازی شود؟",
        "پاک‌سازی حافظه پنهان؟", "کش پاک شود؟", "حافظه پنهان برنامه پاک شود؟",
    )
    /** Never a target, never confirmed. */
    val BUILTIN_CLEAR_DATA = listOf(
        "Clear data", "Clear all data", "Clear storage", "Delete app data?", "Clear app data?", "Clear data?", "Erase app data?",
        "Delete all data", "Manage storage", "Clear user data",
        "پاک کردن داده‌ها", "پاک کردن داده", "پاک کردن همه داده‌ها", "پاک کردن فضای ذخیره‌سازی", "پاک کردن داده‌های برنامه", "داده‌های برنامه حذف شود؟",
        "حذف داده‌های برنامه؟", "پاک‌سازی داده‌ها", "پاک کردن تمام داده‌ها",
        "پاک کردن اطلاعات", "پاک کردن همه اطلاعات", "پاک کردن تمام اطلاعات", "پاک کردن همهٔ داده‌ها", "حذف داده‌ها", "حذف همه داده‌ها",
        "پاک کردن داده‌های کاربر", "پاک کردن فضا",
        // 2.0.1: MIUI / HyperOS SecurityCenter fa (app_manager_clear_all_data, app_manager_clear_dlg_title,
        // app_manager_clear_data_dlg_title, app_manager_menu_clear_data)
        "پاک‌سازی همه داده‌ها", "پاک‌سازی همهٔ داده‌ها", "پاک‌سازی داده‌ها", "همه داده‌ها حذف شوند؟", "همهٔ داده‌ها حذف شوند؟", "حذف همه داده‌ها؟",
        "مسح البيانات", "مسح جميع البيانات", "Очистить", "Очистить данные", "Очистить хранилище", "Стереть данные", "Очистити дані",
        "Verileri temizle", "Daten löschen", "Speicher leeren", "Borrar datos", "Limpiar datos", "Effacer les données", "Limpar dados",
        "Elimina dati", "Cancella dati", "清除数据", "清除資料", "清除全部数据", "データを削除", "データをクリア", "데이터 지우기", "데이터 삭제",
        "Hapus data", "डेटा मिटाएं", "Xóa dữ liệu", "ล้างข้อมูล", "Wyczyść dane",
    )
    /** 1.3.1: apps declaring android:manageSpaceActivity show this instead of Clear data / Clear storage (never pressed). */
    val BUILTIN_MANAGE_SPACE = listOf(
        "Manage space", "Manage Space", "MANAGE SPACE", "مدیریت فضا", "مدیریت فضای ذخیره‌سازی", "مدیریت فضای برنامه", "إدارة المساحة",
        "Управление местом", "Speicherplatz verwalten", "Administrar espacio", "Gérer l'espace", "Gerenciar espaço", "Gestisci spazio",
        "管理空间", "管理空間", "空き容量を管理", "공간 관리", "Alanı yönet", "Kelola ruang",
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
        if (Labels.hasLabel(l.clearData, n)) return true
        return has(n, DATA_WORDS)
    }

    /**
     * May this text be tapped as the clear-cache action? (Rule 1, tightened in 1.2.0.) Only a text that **is exactly**
     * a known clear-cache label (read from the phone's own Settings / Security app in every enabled language, plus the
     * built-in list) and that holds no data / storage / "all" wording. No fuzzy matching: "Delete cache", "Cache 12 MB"
     * or a ROM's unknown wording are never pressed.
     */
    fun isClearCacheTarget(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        // 2.0.2: a question is a dialog title ("Clear cache?"), never a button / row. [Labels.norm] drops the "?", so
        // without this HyperOS's "Clear cache?" title looked like the sheet's "Clear cache" row (real log 2026-12-19).
        if (isQuestion(text)) return false
        val n = Labels.norm(text)
        if (n.length > 48) return false
        if (isDataDanger(text, l) || mentionsAll(n)) return false
        return Labels.hasLabel(l.clearCache, n)
    }

    /** 2.0.2: does the text end with a question mark (Latin, Persian / Arabic, full-width)? */
    fun isQuestion(text: CharSequence): Boolean = text.toString().trim().trimEnd('\u200F', '\u200E').let { it.endsWith('?') || it.endsWith('؟') || it.endsWith('？') }

    /** Words meaning "all" (a dialog / row that says "all" is never confirmed: "Clear all data", "Delete all app data?"). */
    // 1.2.1: was Regex("(?U)\\b(all|…)\\b"). Android's regex engine (ICU) rejects the (?U) flag: CacheSafety failed to
    // initialise and every Accessibility clear cache crashed FrostPro (found by the emulator E2E tests; the JVM unit
    // tests passed because desktop Java supports the flag). Plain whole-word matching instead, no regex.
    private val ALL_LATIN = listOf("all", "alle", "alles", "tous", "toutes", "tout", "todos", "todas", "todo", "tutti", "tutte", "tüm", "tümü",
        "semua", "wszystkie", "toate", "alla", "kaikki")
    val ALL_WORDS: List<String> = listOf("همه", "همهٔ", "تمام", "تمامی", "جميع", "كل", "کل", "все", "всё", "всі", "全部", "所有", "すべて", "全て", "모든", "전체", "tất cả", "ทั้งหมด", "सभी")
        .map { Labels.norm(it) }

    /** [w] occurs in [n] with no letter or digit right before or after it. */
    private fun wholeWord(n: String, w: String): Boolean {
        var i = n.indexOf(w)
        while (i >= 0) {
            val before = i == 0 || !n[i - 1].isLetterOrDigit()
            val after = i + w.length >= n.length || !n[i + w.length].isLetterOrDigit()
            if (before && after) return true
            i = n.indexOf(w, i + 1)
        }
        return false
    }

    /** Does the (normalized) text say "all"? Latin words as whole words; other scripts as substrings. */
    fun mentionsAll(n: String): Boolean {
        if (ALL_LATIN.any { w -> wholeWord(n, w) }) return true
        return ALL_WORDS.any { w ->
            var i = n.indexOf(w)
            while (i >= 0) {
                // Persian / Arabic / Cyrillic words: a whole word (not "کلید", "همهمه" or "всего")
                val before = i == 0 || !n[i - 1].isLetter()
                val after = i + w.length >= n.length || !n[i + w.length].isLetter()
                if ((before && after) || w.any { it.code in 0x3000..0xD7FF || it.code in 0x0E00..0x0E7F || it.code in 0x0900..0x097F }) return true
                i = n.indexOf(w, i + 1)
            }
            false
        }
    }

    /** HyperOS / MIUI Security-app "Clear data" menu button (opens the sheet). Rule 2. */
    fun isSheetOpener(text: CharSequence?, windowPackage: String?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank() || windowPackage !in SHEET_PACKAGES) return false
        val n = Labels.norm(text)
        return Labels.hasLabel(l.clearData, n) && Labels.hasLabel(l.sheetOpeners(), n)
    }

    /** "Storage & cache" entry on App info: navigation only, never a destructive action. */
    fun isStorageEntry(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (Labels.hasLabel(l.clearData, n)) return false
        if (n.startsWith("clear") || n.startsWith("پاک") || n.startsWith("delete") || n.startsWith("حذف")) return false
        return Labels.hasLabel(l.storageEntry, n)
    }

    /**
     * 2.0.1: is this dialog *title* exactly cache wording? A known cache title ("Clear cache?", «حافظه پنهان پاک شود؟»)
     * or clear-cache label, or a short text that names the cache — and never anything that mentions data, storage or
     * "all". The HyperOS flow confirms only a dialog whose title passes this.
     */
    fun isCacheTitle(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (n.length > 60 || isDataDanger(text, l) || mentionsAll(n) || Labels.hasLabel(l.clearData, n)) return false
        return Labels.hasLabel(l.cacheTitle, n) || Labels.hasLabel(l.clearCache, n) || has(n, CACHE_WORDS)
    }

    enum class Dialog { SAFE, UNSAFE, UNKNOWN }

    /**
     * What a confirmation dialog is about, from its texts (title, message; not its buttons). Since 1.2.0 the rule is
     * strict: **any** text that mentions data, storage or "all" makes the dialog UNSAFE, even when it also names the
     * cache. SAFE only when some text names the cache (a known cache title / label, or a short text with a cache word)
     * and nothing mentions data / storage / all. A sheet that still lists "Clear all data" next to "Clear cache" is
     * UNSAFE too: confirming there could pick the wrong row.
     */
    fun dialog(texts: Collection<CharSequence>, l: CacheLabels): Dialog {
        var cache = false
        for (t in texts) {
            if (t.isBlank()) continue
            val n = Labels.norm(t)
            if (Labels.hasLabel(l.clearData, n) || has(n, DATA_WORDS) || mentionsAll(n)) return Dialog.UNSAFE
            if (l.clearData.any { it.length >= 6 && n.startsWith(it) && !has(n, CACHE_WORDS) }) return Dialog.UNSAFE
            if (Labels.hasLabel(l.cacheTitle, n) || Labels.hasLabel(l.clearCache, n) || l.cacheTitle.any { it.length >= 4 && n.startsWith(it) }) { cache = true; continue }
            if (has(n, CACHE_WORDS) && n.length <= 60) cache = true
        }
        return if (cache) Dialog.SAFE else Dialog.UNKNOWN
    }

    /** What to do with a dialog on screen. */
    enum class DialogAction { CONFIRM, CANCEL, WAIT }

    /**
     * The decision for a dialog: [texts] = its title / message, [buttons] = its button texts. A data / storage / "all"
     * word anywhere (texts or buttons) → CANCEL at once (Cancel / Back, the app is aborted). A cache dialog with a
     * button that may confirm → CONFIRM. Anything else → WAIT (and Cancel / Back at the deadline).
     */
    fun dialogAction(texts: Collection<CharSequence>, buttons: Collection<CharSequence>, l: CacheLabels): DialogAction {
        if (buttons.any { isDataDanger(it, l) || mentionsAll(Labels.norm(it)) }) return DialogAction.CANCEL
        return when (dialog(texts, l)) {
            Dialog.UNSAFE -> DialogAction.CANCEL
            Dialog.SAFE -> if (buttons.isEmpty() || buttons.any { isConfirmButton(it, l) }) DialogAction.CONFIRM else DialogAction.WAIT
            Dialog.UNKNOWN -> DialogAction.WAIT
        }
    }

    /** The HyperOS / MIUI sheet opened by the "Clear data" menu, one scan. */
    sealed interface Sheet {
        /** Press row [index]: its text is exactly a clear-cache label (the only row FrostPro ever presses). */
        data class Pick(val index: Int) : Sheet
        /** Data rows ("Clear all data") and no clear-cache row: this app has no cache → Back, press nothing. */
        data object OnlyData : Sheet
        /** 1.3.1: no cache row, but a "Manage space" row: the app manages its own storage → Back, press nothing. */
        data object ManageSpace : Sheet
        /** Nothing recognisable yet (keep waiting; Back at the deadline). */
        data object Wait : Sheet
    }

    /**
     * Picks the row to press in the HyperOS sheet from its row texts (in screen order) and whether each is enabled.
     * Only a distinct, enabled row whose text is exactly a clear-cache label; never a data / all row; never a row that
     * holds both (a row text that also mentions data is refused by [isClearCacheTarget]).
     */
    fun sheet(rows: List<Pair<CharSequence, Boolean>>, l: CacheLabels): Sheet {
        val pick = rows.indexOfFirst { (t, enabled) -> enabled && isClearCacheTarget(t, l) }
        if (pick >= 0) return Sheet.Pick(pick)
        if (rows.any { (t, _) -> Labels.hasLabel(l.manageSpace, Labels.norm(t)) }) return Sheet.ManageSpace
        if (rows.any { (t, _) -> isDataDanger(t, l) }) return Sheet.OnlyData
        return Sheet.Wait
    }

    /** May this button confirm a SAFE dialog? A confirm word or the clear-cache label itself; never data / cancel. */
    fun isConfirmButton(text: CharSequence?, l: CacheLabels): Boolean {
        if (text.isNullOrBlank()) return false
        val n = Labels.norm(text)
        if (isDataDanger(text, l) || mentionsAll(n) || Labels.hasLabel(l.cancel, n) || Labels.hasLabel(Labels.CANCEL, n)) return false
        return Labels.hasLabel(l.confirm, n) || isClearCacheTarget(text, l)
    }

    /** Apps whose App info has the "Clear data" menu → sheet flow (HyperOS / MIUI Security app). */
    val SHEET_PACKAGES = setOf("com.miui.securitycenter")

    private val OPENERS = listOf("Clear data", "پاک کردن داده‌ها", "پاک کردن اطلاعات", "پاک‌سازی داده‌ها", "Очистить", "Очистити дані", "مسح البيانات", "Verileri temizle", "Daten löschen",
        "Limpiar datos", "Borrar datos", "Effacer les données", "Limpar dados", "Elimina dati", "清除数据", "清除資料", "データをクリア", "데이터 지우기",
        "Hapus data", "डेटा मिटाएं", "Xóa dữ liệu", "ล้างข้อมูล", "Wyczyść dane").map(Labels::norm).toSet()

    /**
     * The HyperOS menu-button labels: resources "app_manager_menu_clear_data" / "app_manager_clear_all_data" + built-ins.
     * HyperOS 2 words the menu "Clear all data" for every app; HyperOS 3 only for apps without cache. Either way the
     * tap opens a sheet / dialog, and only a cache row or a cache dialog is ever pressed after it.
     */
    private fun CacheLabels.sheetOpeners(): Set<String> = sheetOpenerExtra + OPENERS + ALL_DATA

    private val ALL_DATA = listOf("Clear all data", "پاک کردن همه داده‌ها", "پاک کردن تمام داده‌ها", "پاک کردن همهٔ داده‌ها", "پاک کردن همه اطلاعات", "مسح جميع البيانات", "清除全部数据", "Delete all data")
        .map(Labels::norm).toSet()

    /** Filled by LabelSource from com.miui.securitycenter's menu labels in every language. */
    @Volatile var sheetOpenerExtra: Set<String> = emptySet()
}
