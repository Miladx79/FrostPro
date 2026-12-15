package com.milad.frostpro.engine

import android.content.pm.ApplicationInfo
import android.os.Build

/**
 * Which installed packages can be a freeze / Boost target at all (1.1.0). Pure logic, unit-tested.
 *
 * 1.0.2 offered every package under the "All" filter, so users picked runtime resource overlays
 * (`com.google.android.overlay.*`, `com.android.wifi.resources.overlay.*`, `android.aosp.overlay`) and similar
 * code-less packages. They never run, App info shows their Force-stop button greyed, and each one cost a full
 * accessibility round-trip that ended in a (false) failure.
 *
 * The rules (idea from App Manager's ApplicationInfoCompat, GPL-3.0-or-later; re-implemented with public APIs):
 *  - no code (`FLAG_HAS_CODE` clear) → nothing can run;
 *  - a runtime resource overlay (`ApplicationInfo.isResourceOverlay()`, API 29+) → nothing can run;
 *  - a static shared library (versioned "library" packages like `com.google.android.trichromelibrary_…`) → no process
 *    of its own;
 *  - FrostPro itself.
 */
object TargetFilter {

    /** What the filter needs to know about one package (gathered by [fromInfo] or by tests). */
    data class Facts(
        val pkg: String,
        val hasCode: Boolean,
        val overlay: Boolean,
        val staticLibrary: Boolean,
        val system: Boolean,
        val launchable: Boolean,
    )

    enum class Verdict { OK, NO_CODE, OVERLAY, LIBRARY, SELF }

    fun verdict(f: Facts, self: String): Verdict = when {
        f.pkg == self -> Verdict.SELF
        f.overlay -> Verdict.OVERLAY
        !f.hasCode -> Verdict.NO_CODE
        f.staticLibrary -> Verdict.LIBRARY
        else -> Verdict.OK
    }

    fun eligible(f: Facts, self: String) = verdict(f, self) == Verdict.OK

    /**
     * Picker rule: "User apps" shows user-installed (or updated-system) apps with a launcher entry or code;
     * "All" also shows system apps — but never what [eligible] rejects. Already-selected packages stay visible so the
     * user can untick them, even if they are no longer eligible (old lists from 1.0.x).
     */
    fun visibleInPicker(f: Facts, self: String, includeSystem: Boolean, selected: Boolean): Boolean {
        if (selected && f.pkg != self) return true
        if (!eligible(f, self)) return false
        return includeSystem || !f.system
    }

    /** `PRIVATE_FLAG_STATIC_SHARED_LIBRARY` is hidden; static libraries are recognisable by their versioned name. */
    private val STATIC_LIB = Regex(".*library_\\d+$")
    private val OVERLAY_NAME = Regex("(^|.*\\.)(overlay|overlays)(\\..*|$)|.*\\.resources\\.overlay.*")

    /** Builds [Facts] from an [ApplicationInfo] ([system] = pre-installed and not updated, as the lists define it). */
    fun fromInfo(ai: ApplicationInfo, launchable: Boolean): Facts {
        val overlay = (Build.VERSION.SDK_INT >= 29 && runCatching { ai.isResourceOverlay }.getOrDefault(false)) ||
            // Pre-29, or ROMs that ship overlays with code: name convention + no launcher
            (!launchable && OVERLAY_NAME.matches(ai.packageName) && ai.flags and ApplicationInfo.FLAG_SYSTEM != 0)
        return Facts(
            pkg = ai.packageName,
            hasCode = ai.flags and ApplicationInfo.FLAG_HAS_CODE != 0,
            overlay = overlay,
            staticLibrary = !launchable && STATIC_LIB.matches(ai.packageName),
            system = ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
            launchable = launchable,
        )
    }

    /** Same overlay / library name rules as [fromInfo], for tests and for callers that only know the name. */
    fun looksLikeOverlay(pkg: String) = OVERLAY_NAME.matches(pkg)
    fun looksLikeStaticLibrary(pkg: String) = STATIC_LIB.matches(pkg)
}
