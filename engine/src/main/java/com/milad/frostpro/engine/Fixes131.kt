/*
 * FrostPro — Copyright (C) 2026 Miladx79. GPL-3.0-or-later.
 */
package com.milad.frostpro.engine

/**
 * 1.3.1: messengers the user may want on the Exceptions list ("never touch"), so Boost / automation never delay their
 * messages. Only a suggestion: nothing is added without the user's tap. Pure, unit-tested.
 */
object Messengers {
    private val EXACT = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.thoughtcrime.securesms", "ir.eitaa.messenger", "ir.nasim", "ir.bale.messenger",
        "mobi.mmdt.ottplus", "app.rbmain.a", "com.facebook.orca", "com.facebook.mlite", "com.viber.voip", "com.discord",
        "jp.naver.line.android", "com.skype.raider", "com.google.android.apps.messaging", "im.vector.app", "ch.threema.app",
        "com.imo.android.imoim", "com.tencent.mm", "com.kakao.talk", "com.wire", "chat.simplex.app", "im.molly.app",
        "org.thunderdog.challegram", "com.microsoft.teams", "com.slack", "com.instagram.android", "ir.gap.messenger",
        "com.igap", "net.iGap", "com.samsung.android.messaging",
    )
    private val PREFIXES = listOf("org.telegram.", "xyz.nextalone.nagram", "tw.nekomimi.", "com.exteragram.", "org.forkgram.",
        "com.radolyn.ayugram", "uz.unnarsx.cherrygram", "com.iMe.", "ir.ilmili.telegraph", "org.vidogram.", "com.hanista.")

    fun isMessenger(pkg: String) = pkg in EXACT || PREFIXES.any { pkg.startsWith(it) }

    /** Installed messengers that are not on the Exceptions list yet, in [installed] order. */
    fun suggest(installed: Collection<String>, exceptions: Set<String>): List<String> =
        installed.filter { isMessenger(it) && it !in exceptions }.distinct()
}

/** 1.3.1: what an exit reason means for the user (Diagnostics). Pure, unit-tested. */
object ExitHints {
    /**
     * HyperOS / MIUI record "SwipeUpClean" (swiped away in Recents) or "OneKeyClean" / "clean all" (the Recents clean
     * button, the Security app's cleaner) as REASON_OTHER: the system killed FrostPro because it was cleared from Recents.
     */
    fun killedFromRecents(description: String?): Boolean {
        val d = description?.lowercase() ?: return false
        return "swipeupclean" in d || "onekeyclean" in d || "swipe up clean" in d || "clean all" in d || "cleanall" in d ||
            "forceclean" in d || "recentclean" in d || "memclean" in d
    }

    fun killedFromRecents(list: List<ExitReasons.Exit>): Boolean = list.firstOrNull()?.description?.let { killedFromRecents(it) } == true
}

/**
 * 1.3.1: a run that Android ended by killing FrostPro (HyperOS "SwipeUpClean" from Recents) is reported clearly on the
 * next start instead of vanishing: a marker is written when a run starts and removed when it ends.
 */
object RunMarker {
    const val INTERRUPTED = "run interrupted: Android closed FrostPro before it finished"
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("frost_run_marker", android.content.Context.MODE_PRIVATE)

    fun start(c: android.content.Context, verb: String, total: Int) {
        prefs(c).edit().putString("verb", verb).putInt("total", total).putLong("at", System.currentTimeMillis()).commit()
    }

    fun end(c: android.content.Context) { prefs(c).edit().clear().apply() }

    /** The run that was going on when FrostPro was killed (verb, total, start time), then forgotten; null when none. */
    fun takeInterrupted(c: android.content.Context): Triple<String, Int, Long>? {
        val p = prefs(c)
        val verb = p.getString("verb", null) ?: return null
        val r = Triple(verb, p.getInt("total", 0), p.getLong("at", 0L))
        p.edit().clear().commit()
        return r
    }
}
