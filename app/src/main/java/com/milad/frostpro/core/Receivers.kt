package com.milad.frostpro.core

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.milad.frostpro.FrostApp
import com.milad.frostpro.MainActivity
import com.milad.frostpro.R
import com.milad.frostpro.engine.Level
import com.milad.frostpro.engine.Report
import com.milad.frostpro.engine.Source
import com.milad.frostpro.widget.FrostWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shared one-shot actions (tiles, widget, shortcuts, notification, API). */
object Actions {
    const val BOOST = "com.milad.frostpro.BOOST"
    const val FREEZE_LIST = "com.milad.frostpro.FREEZE_LIST"
    const val UNFREEZE_ALL = "com.milad.frostpro.UNFREEZE_ALL"
    const val LAUNCH = "com.milad.frostpro.LAUNCH"
    const val FREEZE_GROUP = "com.milad.frostpro.FREEZE_GROUP"
    /** 1.3.0 launcher shortcuts. */
    const val FREEZE_LOCK = "com.milad.frostpro.FREEZE_LOCK"
    const val BOOST_LOCK = "com.milad.frostpro.BOOST_LOCK"
    const val CLOSE_LAST = "com.milad.frostpro.CLOSE_LAST"
    const val BOOST_OPEN = "com.milad.frostpro.BOOST_OPEN"

    suspend fun boost(context: Context, source: Source, toast: Boolean = true, targets: List<String>? = null, skippedBusy: List<String>? = null): Report {
        val r = context.engine.boost(source, targets, skippedBusy)
        after(context, r, context.getString(R.string.notif_boost_title), toast)
        return r
    }

    suspend fun freezeList(context: Context, source: Source, toast: Boolean = true): Report {
        val r = context.engine.freezeList(source)
        after(context, r, context.getString(R.string.notif_freeze_list_title), toast)
        return r
    }

    suspend fun unfreezeAll(context: Context, source: Source, toast: Boolean = true): Report {
        val e = context.engine
        val frozen = FrostApp.from(context).data.frozen.records.value.keys.filter { e.isFrozen(it) } +
            (FrostApp.from(context).apps.apps.value?.filter { it.frozen }?.map { it.pkg }.orEmpty())
        val r = e.unfreeze(frozen.distinct(), source)
        after(context, r, context.getString(R.string.notif_unfreeze_title), toast)
        return r
    }

    suspend fun freezeGroup(context: Context, id: String, source: Source, freeze: Boolean = true, toast: Boolean = true): Report? {
        val app = FrostApp.from(context)
        val g = app.data.groups.get(id) ?: return null
        val r = if (freeze) app.engine.freeze(g.packages, g.level?.let { Level.of(it) }, source)
        else app.engine.unfreeze(g.packages.filter { app.engine.isFrozen(it) }, source)
        after(context, r, g.name, toast)
        return r
    }

    private suspend fun after(context: Context, r: Report, title: String, toast: Boolean) {
        runCatching { FrostWidget.updateAll(context) }
        if (!toast) return
        withContext(Dispatchers.Main) {
            val msg = summary(context, r)
            Toast.makeText(context, "$title — $msg", Toast.LENGTH_SHORT).show()
        }
    }

    fun summary(context: Context, r: Report): String {
        val queued = r.skipped.count { it.reason == com.milad.frostpro.engine.SkipReason.QUEUED }
        val base = when {
            r.done.isEmpty() && r.failed.isEmpty() && queued > 0 -> context.resources.getQuantityString(R.plurals.result_queued, queued, queued)
            r.done.isEmpty() && r.failed.isEmpty() && r.skipped.isNotEmpty() &&
                r.skipped.all { it.reason == com.milad.frostpro.engine.SkipReason.PROTECTED || it.reason == com.milad.frostpro.engine.SkipReason.SELF } ->
                context.getString(R.string.result_protected)
            r.results.isEmpty() || (r.done.isEmpty() && r.failed.isEmpty()) -> context.getString(R.string.result_nothing)
            r.failed.isEmpty() -> context.resources.getQuantityString(R.plurals.result_done, r.done.size, r.done.size)
            else -> context.getString(R.string.result_partial, r.done.size, r.failed.size)
        }
        val cancelled = r.skipped.count { it.reason == com.milad.frostpro.engine.SkipReason.CANCELLED }
        val withCancel0 = if (cancelled > 0) base + " · " + context.resources.getQuantityString(R.plurals.result_cancelled, cancelled, cancelled) else base
        // 1.1.0: apps that were not running (skipped, or App info showed nothing to stop) are not failures.
        val idle = r.skipped.count { it.reason == com.milad.frostpro.engine.SkipReason.NOT_RUNNING } +
            r.done.count { it.note?.startsWith(com.milad.frostpro.engine.RunControl.NOT_RUNNING) == true }
        val withCancel = if (idle > 0) withCancel0 + " · " + context.getString(R.string.result_not_running, idle) else withCancel0
        return if (r.freedBytes > 0) withCancel + " · " + context.getString(R.string.freed_ram, com.milad.frostpro.ui.common.AppLocale.size(context, r.freedBytes)) else withCancel
    }
}

/** Invisible trampoline: launcher shortcuts, the widget and pinned "unfreeze & launch" shortcuts. */
class ActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = FrostApp.from(this)
        val ctx = applicationContext
        val action = intent?.action
        val pkg = intent?.getStringExtra("pkg")
        when (action) {
            // Long jobs go to the foreground service (progress + Cancel in the notification).
            Actions.BOOST -> WorkService.start(ctx, WorkService.BOOST, Source.SHORTCUT)
            Actions.FREEZE_LIST -> WorkService.start(ctx, WorkService.FREEZE_LIST, Source.SHORTCUT)
            Actions.UNFREEZE_ALL -> WorkService.start(ctx, WorkService.UNFREEZE_ALL, Source.SHORTCUT)
            Actions.FREEZE_GROUP -> intent?.getStringExtra("group")?.let { WorkService.start(ctx, WorkService.FREEZE_GROUP, Source.SHORTCUT, it) }
            Actions.FREEZE_LOCK -> WorkService.start(ctx, WorkService.FREEZE_LOCK, Source.SHORTCUT)
            Actions.BOOST_LOCK -> WorkService.start(ctx, WorkService.BOOST_LOCK, Source.SHORTCUT)
            // the launcher is in front now: close the app the user just left
            Actions.CLOSE_LAST -> WorkService.start(ctx, WorkService.CLOSE_CURRENT, Source.SHORTCUT)
            Actions.BOOST_OPEN -> pkg?.let { WorkService.start(ctx, WorkService.BOOST_OPEN, Source.SHORTCUT, it) }
            Actions.LAUNCH -> app.scope.launch {
                if (pkg != null && !app.engine.unfreezeAndLaunch(pkg, Source.SHORTCUT)) {
                    withContext(Dispatchers.Main) { Toast.makeText(ctx, R.string.launch_failed, Toast.LENGTH_LONG).show() }
                }
            }
        }
        finish()
        if (android.os.Build.VERSION.SDK_INT >= 34) overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        else @Suppress("DEPRECATION") overridePendingTransition(0, 0)
    }
}

/**
 * Quick notification actions only. Anything that can take more than a moment is handed to [WorkService] at once:
 * holding goAsync() for a whole accessibility run was the 1.0.0 "isn't responding" dialog.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = FrostApp.from(context)
        val pkg = intent.getStringExtra("pkg")
        when (intent.action) {
            BOOST -> WorkService.start(context, WorkService.BOOST, Source.NOTIFICATION)
            FREEZE_LIST -> WorkService.start(context, WorkService.FREEZE_LIST, Source.NOTIFICATION)
            FREEZE_ONE -> pkg?.let {
                Notifications.cancelNewApp(context, it)
                WorkService.start(context, WorkService.FREEZE_ONE, Source.NOTIFICATION, it)
            }
            ADD_TO_LIST -> pkg?.let {
                app.data.settings.toggleIn(app.data.settings.frostList, it, true)
                Notifications.cancelNewApp(context, it)
            }
        }
    }

    companion object {
        const val BOOST = "boost"
        const val FREEZE_LIST = "freeze_list"
        const val ADD_TO_LIST = "add_to_list"
        const val FREEZE_ONE = "freeze_one"
    }
}

class SystemReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Schedules.rescheduleAll(context)
        Automation.sync(context)
        Shortcuts.publishDynamic(context)
        // 1.3.0: after a reboot / update, put the accessibility service back if FrostPro may
        val pending = goAsync()
        FrostApp.from(context).scope.launch {
            try { runCatching { com.milad.frostpro.engine.a11y.A11ySelfHeal.heal(context, intent.action ?: "boot") } } finally { pending.finish() }
        }
    }
}

class PackageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.data?.schemeSpecificPart ?: return
        val app = FrostApp.from(context)
        when (intent.action) {
            Intent.ACTION_PACKAGE_ADDED -> {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                if (!app.data.settings.newInstallPrompt.value || pkg == context.packageName) return
                Notifications.newApp(context, pkg, app.engine.inspector.label(pkg))
            }
            Intent.ACTION_PACKAGE_REMOVED -> {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                app.data.frozen.remove(pkg)
                val s = app.data.settings
                if (pkg in s.frostList.value) s.toggleIn(s.frostList, pkg, false)
                if (pkg in s.exceptions.value) s.toggleIn(s.exceptions, pkg, false)
            }
        }
    }
}

/**
 * Automation API (Tasker, MacroDroid, …). Off by default; enable in Settings → Automation → Allow other apps.
 * Extras: "pkg" (one package) or "pkgs" (comma-separated), "group" (group id), "level" (force_stop/restrict/suspend/deep).
 */
class ApiReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = FrostApp.from(context)
        if (!context.getSharedPreferences("frost_api", Context.MODE_PRIVATE).getBoolean("enabled", false)) return
        val pkgs = (intent.getStringExtra("pkgs")?.split(',') ?: listOfNotNull(intent.getStringExtra("pkg"))).map { it.trim() }.filter { it.isNotEmpty() }
        val level = intent.getStringExtra("level")?.let { Level.of(it) }
        val group = intent.getStringExtra("group")
        val api = Source.API
        when (intent.action?.substringAfterLast('.')) {
            // Possibly long: foreground service (falls back to the app process when Android refuses).
            "BOOST" -> WorkService.start(context, WorkService.BOOST, api)
            "FREEZE_LIST" -> WorkService.start(context, WorkService.FREEZE_LIST, api)
            "UNFREEZE_ALL" -> WorkService.start(context, WorkService.UNFREEZE_ALL, api)
            "FREEZE_GROUP" -> group?.let { WorkService.start(context, WorkService.FREEZE_GROUP, api, it) }
            // Short: run in the app scope without holding the broadcast.
            else -> app.scope.launch {
                runCatching {
                    when (intent.action?.substringAfterLast('.')) {
                        "FREEZE" -> app.engine.freeze(pkgs, level, api)
                        "UNFREEZE" -> app.engine.unfreeze(pkgs, api)
                        "TOGGLE" -> pkgs.forEach { app.engine.toggle(it, api) }
                        "UNFREEZE_GROUP" -> group?.let { Actions.freezeGroup(context, it, api, freeze = false, toast = false) }
                    }
                }
                runCatching { FrostWidget.updateAll(context) }
            }
        }
    }

    companion object {
        fun setEnabled(context: Context, on: Boolean) =
            context.getSharedPreferences("frost_api", Context.MODE_PRIVATE).edit().putBoolean("enabled", on).apply()
        fun isEnabled(context: Context) = context.getSharedPreferences("frost_api", Context.MODE_PRIVATE).getBoolean("enabled", false)
    }
}

/** Opens FrostPro on a page (deep link helper). */
fun openApp(context: Context, open: String? = null) {
    context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply { if (open != null) putExtra(Notifications.EXTRA_OPEN, open) })
}
