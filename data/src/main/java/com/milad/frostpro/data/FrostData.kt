package com.milad.frostpro.data

import android.content.Context

/** Every persistent store in one place (one instance per process). */
class FrostData private constructor(context: Context) {
    val settings = FrostSettings(context)
    val history = HistoryStore(context)

    companion object {
        @Volatile private var instance: FrostData? = null
        fun get(context: Context): FrostData =
            instance ?: synchronized(this) { instance ?: FrostData(context.applicationContext).also { instance = it } }
    }
}
