package com.milad.frostpro.ui.setup

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.milad.frostpro.R
import com.milad.frostpro.engine.BackendId
import com.milad.frostpro.engine.DhizukuState
import com.milad.frostpro.engine.FreezeEngine
import com.milad.frostpro.engine.Method
import com.milad.frostpro.engine.PolicyBackend
import com.milad.frostpro.engine.a11y.FrostAccessibilityService
import com.milad.frostpro.engine.owner.FrostAdminReceiver
import com.milad.frostpro.engine.privileged.RootConnector
import com.milad.frostpro.engine.privileged.ShizukuConnector
import com.milad.frostpro.ui.LocalUi
import com.milad.frostpro.ui.Route
import com.milad.frostpro.ui.common.LocalApp
import com.milad.frostpro.ui.common.RouteHeader
import com.milad.frostpro.ui.common.backendColor
import com.milad.frostpro.ui.common.backendDesc
import com.milad.frostpro.ui.common.backendIcon
import com.milad.frostpro.ui.common.backendTitle
import com.milad.frostpro.ui.common.methodTitle
import com.milad.frostpro.ui.components.IconTile
import com.milad.frostpro.ui.components.NoticeCard
import com.milad.frostpro.ui.components.SectionCard
import com.milad.frostpro.ui.components.SegmentedChoice
import com.milad.frostpro.ui.components.StatusPill
import com.milad.frostpro.ui.components.SwitchRow
import com.milad.frostpro.ui.components.groupShape
import com.milad.frostpro.ui.components.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Re-read status whenever the screen resumes (coming back from Shizuku / system settings). */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { tick++; onPauseOrDispose { } }
    return tick
}

@Composable
fun rememberBackendStatus(): List<FreezeEngine.BackendStatus>? {
    val app = LocalApp.current
    val tick = rememberResumeTick()
    val shizuku by ShizukuConnector.status.collectAsState()
    val a11y by FrostAccessibilityService.connected.collectAsState()
    val root by RootConnector.granted.collectAsState()
    val changes by app.engine.changes.collectAsState()
    return produceState<List<FreezeEngine.BackendStatus>?>(null, tick, shizuku, a11y, root, changes) { value = app.engine.backendStatus() }.value
}

/** All freeze methods, their status, and which one FrostPro tries first. */
@Composable
fun BackendsScreen() {
    val app = LocalApp.current
    val ui = LocalUi.current
    val status = rememberBackendStatus()
    val preferred by app.data.settings.preferredBackend.flow.collectAsState()
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(R.string.backends_title), { ui.pop() }, subtitle = stringResource(R.string.backends_sub))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            NoticeCard(R.drawable.ms_lightbulb, stringResource(R.string.backends_explain), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.secondary)
            val list = BackendId.entries
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                list.forEachIndexed { i, b ->
                    val st = status?.firstOrNull { it.id == b }
                    BackendRow(b, st?.methods, preferred == b.key, groupShape(i, list.size)) { ui.push(Route.Setup(b)) }
                }
            }
            SectionCard(stringResource(R.string.preferred_backend), icon = R.drawable.ms_swap_vert, subtitle = stringResource(R.string.preferred_backend_sub)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.milad.frostpro.ui.common.FrostChip(stringResource(R.string.auto), preferred == "auto", { app.data.settings.preferredBackend.value = "auto" }, icon = R.drawable.ms_auto_awesome)
                    list.forEach { b ->
                        com.milad.frostpro.ui.common.FrostChip(stringResource(backendTitle(b)), preferred == b.key, { app.data.settings.preferredBackend.value = b.key }, icon = backendIcon(b))
                    }
                }
            }
        }
    }
}

@Composable
private fun BackendRow(b: BackendId, methods: Set<Method>?, preferred: Boolean, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val col = backendColor(b)
    val interaction = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().pressScale(interaction).clip(shape).background(c.surfaceContainerLow)
            .clickable(interaction, ripple(), onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(backendIcon(b), col.copy(alpha = 0.16f), col, 52.dp, 28.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(backendTitle(b)), style = MaterialTheme.typography.titleMedium)
                if (preferred) { Spacer(Modifier.width(6.dp)); Icon(painterResource(R.drawable.ms_star), null, tint = col, modifier = Modifier.size(16.dp)) }
            }
            Text(stringResource(backendDesc(b)), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 2)
            Spacer(Modifier.height(6.dp))
            when {
                methods == null -> StatusPill(stringResource(R.string.checking), c.surfaceContainerHighest, c.onSurfaceVariant)
                methods.isEmpty() -> StatusPill(stringResource(R.string.status_not_ready), c.surfaceContainerHighest, c.onSurfaceVariant, icon = R.drawable.ms_close)
                else -> StatusPill(methods.sortedBy { it.ordinal }.map { m -> stringResource(com.milad.frostpro.ui.common.methodShort(m)) }.joinToString(" · "),
                    Color(0xFF00A383).copy(alpha = 0.15f), Color(0xFF00805F), icon = R.drawable.ms_check)
            }
        }
        Icon(painterResource(R.drawable.ms_chevron_right), null, tint = c.onSurfaceVariant)
    }
}

@Composable
fun SetupScreen(b: BackendId) {
    val ui = LocalUi.current
    Column(Modifier.fillMaxSize()) {
        RouteHeader(stringResource(backendTitle(b)), { ui.pop() }, subtitle = stringResource(backendDesc(b)))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CapabilityCard(b)
            when (b) {
                BackendId.SHIZUKU -> ShizukuSetup()
                BackendId.ROOT -> RootSetup()
                BackendId.ACCESSIBILITY -> AccessibilitySetup()
                BackendId.OWNER -> OwnerSetup()
                BackendId.DHIZUKU -> DhizukuSetup()
            }
        }
    }
}

@Composable
private fun CapabilityCard(b: BackendId) {
    val c = MaterialTheme.colorScheme
    val all = listOf(Method.FORCE_STOP, Method.RESTRICT, Method.SUSPEND, Method.DISABLE, Method.HIDE)
    val can: Set<Method> = when (b) {
        BackendId.SHIZUKU -> setOf(Method.FORCE_STOP, Method.RESTRICT, Method.SUSPEND, Method.DISABLE, Method.HIDE)
        BackendId.ROOT -> all.toSet()
        BackendId.OWNER, BackendId.DHIZUKU -> setOf(Method.SUSPEND, Method.HIDE)
        BackendId.ACCESSIBILITY -> setOf(Method.FORCE_STOP)
    }
    SectionCard(stringResource(R.string.can_do), icon = R.drawable.ms_fact_check) {
        all.forEach { m ->
            val ok = m in can
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(if (ok) R.drawable.ms_check else R.drawable.ms_close), null, tint = if (ok) Color(0xFF00A383) else c.outline, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(methodTitle(m)), style = MaterialTheme.typography.bodyMedium, color = if (ok) c.onSurface else c.onSurfaceVariant)
                if (b == BackendId.SHIZUKU && m == Method.HIDE) Text("  " + stringResource(R.string.root_mode_only), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun StepCard(n: Int, title: String, body: String, done: Boolean = false, action: (@Composable () -> Unit)? = null) {
    val c = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(c.surfaceContainerLow).padding(16.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(if (done) Color(0xFF00A383) else c.primaryContainer), contentAlignment = Alignment.Center) {
            if (done) Icon(painterResource(R.drawable.ms_check), null, tint = Color.White, modifier = Modifier.size(18.dp))
            else Text(n.toString(), style = MaterialTheme.typography.labelLarge, color = c.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            if (action != null) { Spacer(Modifier.height(8.dp)); action() }
        }
    }
}

private fun open(context: Context, intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
private fun openUrl(context: Context, url: String) = open(context, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
fun openAppInfo(context: Context) = open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
fun openA11ySettings(context: Context) = open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

@Composable
private fun ShizukuSetup() {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    rememberResumeTick()
    val st by ShizukuConnector.status.collectAsState()
    val rootMode by ShizukuConnector.rootMode.collectAsState()
    val c = MaterialTheme.colorScheme
    val (label, col) = when (st) {
        ShizukuConnector.Status.READY -> stringResource(if (rootMode) R.string.shizuku_ready_root else R.string.shizuku_ready) to Color(0xFF00A383)
        ShizukuConnector.Status.NO_PERMISSION -> stringResource(R.string.shizuku_no_permission) to Color(0xFFF59E0B)
        ShizukuConnector.Status.NOT_RUNNING -> stringResource(R.string.shizuku_not_running) to Color(0xFFF59E0B)
        ShizukuConnector.Status.NOT_INSTALLED -> stringResource(R.string.shizuku_not_installed) to c.error
        ShizukuConnector.Status.UNSUPPORTED -> stringResource(R.string.shizuku_unsupported) to c.error
    }
    SectionCard(stringResource(R.string.status), icon = R.drawable.ms_bolt) {
        StatusPill(label, col.copy(alpha = 0.16f), col)
    }
    StepCard(1, stringResource(R.string.shizuku_step1), stringResource(R.string.shizuku_step1_body), done = st != ShizukuConnector.Status.NOT_INSTALLED) {
        if (st == ShizukuConnector.Status.NOT_INSTALLED) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { openUrl(ctx, "https://play.google.com/store/apps/details?id=moe.shizuku.privileged.api") }, shape = CircleShape) { Text("Google Play") }
            OutlinedButton(onClick = { openUrl(ctx, "https://github.com/RikkaApps/Shizuku/releases") }, shape = CircleShape) { Text("GitHub") }
        }
    }
    StepCard(2, stringResource(R.string.shizuku_step2), stringResource(R.string.shizuku_step2_body),
        done = st == ShizukuConnector.Status.READY || st == ShizukuConnector.Status.NO_PERMISSION) {
        if (st == ShizukuConnector.Status.NOT_RUNNING) FilledTonalButton(onClick = { ShizukuConnector.openManager(ctx) }, shape = CircleShape) { Text(stringResource(R.string.open_shizuku)) }
    }
    StepCard(3, stringResource(R.string.shizuku_step3), stringResource(R.string.shizuku_step3_body), done = st == ShizukuConnector.Status.READY) {
        if (st == ShizukuConnector.Status.NO_PERMISSION) Button(onClick = { ShizukuConnector.requestPermission() }, shape = CircleShape) { Text(stringResource(R.string.grant)) }
    }
    if (st == ShizukuConnector.Status.READY) PrivilegedExtras { ShizukuConnector.ops() }
    if (ShizukuConnector.isXiaomiLike()) NoticeCard(R.drawable.ms_info, stringResource(R.string.shizuku_xiaomi_hint), c.tertiaryContainer, c.tertiary)
}

/** Things a ready privileged channel can set up for the user. */
@Composable
private fun PrivilegedExtras(provider: suspend () -> com.milad.frostpro.engine.privileged.PrivilegedOps?) {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    SectionCard(stringResource(R.string.one_tap_setup), icon = R.drawable.ms_auto_awesome, subtitle = stringResource(R.string.one_tap_setup_sub)) {
        com.milad.frostpro.ui.components.ClickRow(stringResource(R.string.enable_a11y_auto), stringResource(R.string.enable_a11y_auto_sub), R.drawable.ms_touch_app) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val ops = provider() ?: return@withContext false
                    ops.allowRestrictedSettings(ctx.packageName, app.engine.inspector.userId)
                    ops.enableAccessibility(FrostAccessibilityService.component(ctx).flattenToString())
                }
                Toast.makeText(ctx, if (ok) R.string.done_ok else R.string.failed, Toast.LENGTH_SHORT).show()
            }
        }
        com.milad.frostpro.ui.components.ClickRow(stringResource(R.string.grant_usage_auto), stringResource(R.string.grant_usage_auto_sub), R.drawable.ms_data_usage) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { provider()?.grantUsageAccess(ctx.packageName, app.engine.inspector.userId) == true }
                Toast.makeText(ctx, if (ok) R.string.done_ok else R.string.failed, Toast.LENGTH_SHORT).show()
                app.apps.refresh()
            }
        }
    }
}

@Composable
private fun RootSetup() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val enabled by app.data.settings.rootEnabled.flow.collectAsState()
    val granted by RootConnector.granted.collectAsState()
    var asking by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme
    SectionCard(stringResource(R.string.backend_root), icon = R.drawable.ms_terminal) {
        SwitchRow(stringResource(R.string.use_root), stringResource(R.string.use_root_sub), enabled, { on ->
            if (!on) { app.data.settings.rootEnabled.value = false; return@SwitchRow }
            asking = true
            scope.launch {
                val ok = withContext(Dispatchers.IO) { RootConnector.request() }
                asking = false
                app.data.settings.rootEnabled.value = ok
                if (!ok) Toast.makeText(ctx, R.string.root_denied, Toast.LENGTH_LONG).show()
                app.engine.notifyChanged()
            }
        }, enabled = !asking)
        Spacer(Modifier.height(6.dp))
        val (t, col) = when {
            asking -> stringResource(R.string.root_asking) to Color(0xFFF59E0B)
            enabled && granted == true -> stringResource(R.string.root_ready) to Color(0xFF00A383)
            granted == false -> stringResource(R.string.root_denied) to c.error
            else -> stringResource(R.string.status_not_ready) to c.outline
        }
        StatusPill(t, col.copy(alpha = 0.16f), col)
    }
    NoticeCard(R.drawable.ms_info, stringResource(R.string.root_explain), c.secondaryContainer, c.secondary)
    if (enabled && granted == true) PrivilegedExtras { RootConnector.ops(ctx) }
}

@Composable
private fun AccessibilitySetup() {
    val app = LocalApp.current
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val connected by FrostAccessibilityService.connected.collectAsState()
    val accepted by app.data.settings.a11yDisclosureAccepted.flow.collectAsState()
    val enabledInSettings = remember(tick, connected) { FrostAccessibilityService.isEnabled(ctx) }
    var agree by remember { mutableStateOf(accepted) }
    val c = MaterialTheme.colorScheme
    A11yDisclosure()
    if (!accepted) {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { agree = !agree }.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = agree, onCheckedChange = { agree = it })
            Text(stringResource(R.string.a11y_agree), style = MaterialTheme.typography.bodyMedium)
        }
        Button(onClick = { app.data.settings.a11yDisclosureAccepted.value = true }, enabled = agree, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            Text(stringResource(R.string.a11y_continue))
        }
        return
    }
    SectionCard(stringResource(R.string.status), icon = R.drawable.ms_touch_app) {
        val (t, col) = when {
            connected -> stringResource(R.string.a11y_on) to Color(0xFF00A383)
            enabledInSettings -> stringResource(R.string.a11y_connecting) to Color(0xFFF59E0B)
            else -> stringResource(R.string.a11y_off) to c.outline
        }
        StatusPill(t, col.copy(alpha = 0.16f), col)
    }
    if (Build.VERSION.SDK_INT >= 33) {
        StepCard(1, stringResource(R.string.a11y_step_restricted), stringResource(R.string.a11y_step_restricted_body), done = connected) {
            FilledTonalButton(onClick = { openAppInfo(ctx) }, shape = CircleShape) { Text(stringResource(R.string.open_app_info)) }
        }
    }
    StepCard(if (Build.VERSION.SDK_INT >= 33) 2 else 1, stringResource(R.string.a11y_step_enable), stringResource(R.string.a11y_step_enable_body), done = connected) {
        Button(onClick = { openA11ySettings(ctx) }, shape = CircleShape) { Text(stringResource(R.string.open_a11y_settings)) }
    }
    if (ShizukuConnector.isReady) NoticeCard(R.drawable.ms_auto_awesome, stringResource(R.string.a11y_shizuku_shortcut), c.tertiaryContainer, c.tertiary) {
        val scope = rememberCoroutineScope()
        TextButton(onClick = {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val ops = ShizukuConnector.ops() ?: return@withContext false
                    ops.allowRestrictedSettings(ctx.packageName, app.engine.inspector.userId)
                    ops.enableAccessibility(FrostAccessibilityService.component(ctx).flattenToString())
                }
                Toast.makeText(ctx, if (ok) R.string.done_ok else R.string.failed, Toast.LENGTH_SHORT).show()
            }
        }) { Text(stringResource(R.string.enable_a11y_auto)) }
    }
    // 1.3.0: keep the service alive (WRITE_SECURE_SETTINGS, granted once)
    com.milad.frostpro.ui.common.SelfHealCard()
    OemChecklist()
    SectionCard(stringResource(R.string.a11y_options), icon = R.drawable.ms_tune) {
        val overlay by app.data.settings.a11yOverlay.flow.collectAsState()
        val speed by app.data.settings.a11ySpeed.flow.collectAsState()
        val finish by app.data.settings.a11yFinish.flow.collectAsState()
        SwitchRow(stringResource(R.string.a11y_overlay), stringResource(R.string.a11y_overlay_sub), overlay, { app.data.settings.a11yOverlay.value = it })
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.a11y_speed), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("careful" to stringResource(R.string.speed_careful), "normal" to stringResource(R.string.speed_normal), "fast" to stringResource(R.string.speed_fast)),
            speed, { app.data.settings.a11ySpeed.value = it })
        Spacer(Modifier.height(12.dp))
        Text(stringResource(R.string.a11y_finish), style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(6.dp))
        SegmentedChoice(listOf("back" to stringResource(R.string.finish_back), "home" to stringResource(R.string.finish_home)), finish, { app.data.settings.a11yFinish.value = it })
    }
    NoticeCard(R.drawable.ms_info, stringResource(R.string.a11y_limits), c.surfaceContainerHigh, c.onSurfaceVariant)
    NoticeCard(R.drawable.ms_call, stringResource(R.string.call_guard_note), c.surfaceContainerHigh, c.onSurfaceVariant)
}

/** The prominent disclosure shown before the user turns the accessibility service on. */
@Composable
fun A11yDisclosure() {
    val c = MaterialTheme.colorScheme
    SectionCard(stringResource(R.string.a11y_disclosure_title), icon = R.drawable.ms_privacy_tip) {
        Text(stringResource(R.string.a11y_disclosure_body), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(10.dp))
        listOf(R.string.a11y_does_1, R.string.a11y_does_2, R.string.a11y_does_3).forEach {
            Row(Modifier.padding(vertical = 3.dp)) {
                Icon(painterResource(R.drawable.ms_check), null, tint = Color(0xFF00A383), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp)); Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
            }
        }
        listOf(R.string.a11y_never_1, R.string.a11y_never_2, R.string.a11y_never_3).forEach {
            Row(Modifier.padding(vertical = 3.dp)) {
                Icon(painterResource(R.drawable.ms_close), null, tint = c.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp)); Text(stringResource(it), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun OwnerSetup() {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val tick = rememberResumeTick()
    val c = MaterialTheme.colorScheme
    var confirmRemove by remember { mutableStateOf(false) }
    val owner by produceState(false, tick) { value = withContext(Dispatchers.IO) { (app.engine.backends[BackendId.OWNER] as PolicyBackend).ready() } }
    val cmd = "adb shell dpm set-device-owner ${ctx.packageName}/${FrostAdminReceiver::class.java.name}"
    SectionCard(stringResource(R.string.status), icon = R.drawable.ms_policy) {
        StatusPill(stringResource(if (owner) R.string.owner_active else R.string.owner_inactive),
            (if (owner) Color(0xFF00A383) else c.outline).copy(alpha = 0.16f), if (owner) Color(0xFF00A383) else c.outline)
    }
    NoticeCard(R.drawable.ms_warning, stringResource(R.string.owner_warning), c.errorContainer, c.error)
    StepCard(1, stringResource(R.string.owner_step1), stringResource(R.string.owner_step1_body))
    StepCard(2, stringResource(R.string.owner_step2), stringResource(R.string.owner_step2_body), done = owner) {
        CommandBox(cmd)
    }
    if (owner) FilledTonalButton(onClick = { confirmRemove = true }, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text(stringResource(R.string.owner_remove))
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text(stringResource(R.string.owner_remove)) },
        text = { Text(stringResource(R.string.owner_remove_body)) },
        confirmButton = { TextButton(onClick = { (app.engine.backends[BackendId.OWNER] as PolicyBackend).clearOwner(); confirmRemove = false; app.engine.notifyChanged() }) { Text(stringResource(R.string.remove)) } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun CommandBox(cmd: String) {
    val ctx = LocalContext.current
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(c.surfaceContainerHighest).border(1.dp, c.outlineVariant, MaterialTheme.shapes.medium).padding(12.dp)) {
        SelectionContainer {
            Text(cmd, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
        }
        TextButton(onClick = {
            ctx.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("adb", cmd))
            Toast.makeText(ctx, R.string.copied, Toast.LENGTH_SHORT).show()
        }, modifier = Modifier.align(Alignment.End)) {
            Icon(painterResource(R.drawable.ms_content_copy), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.copy))
        }
    }
}

@Composable
private fun DhizukuSetup() {
    val ctx = LocalContext.current
    val app = LocalApp.current
    val tick = rememberResumeTick()
    var reqTick by remember { mutableIntStateOf(0) }
    val c = MaterialTheme.colorScheme
    val installed by produceState(DhizukuState.installed(ctx), tick) { value = withContext(Dispatchers.IO) { DhizukuState.installed(ctx) } }
    val granted by produceState(false, tick, reqTick) { value = withContext(Dispatchers.IO) { DhizukuState.granted(ctx) } }
    val delegated by produceState(false, tick, reqTick) { value = withContext(Dispatchers.IO) { DhizukuState.delegated(ctx) } }
    SectionCard(stringResource(R.string.status), icon = R.drawable.ms_shield_lock) {
        val (t, col) = when {
            delegated -> stringResource(R.string.dhizuku_ready) to Color(0xFF00A383)
            granted -> stringResource(R.string.dhizuku_granted) to Color(0xFFF59E0B)
            installed -> stringResource(R.string.dhizuku_installed) to Color(0xFFF59E0B)
            else -> stringResource(R.string.dhizuku_missing) to c.outline
        }
        StatusPill(t, col.copy(alpha = 0.16f), col)
    }
    StepCard(1, stringResource(R.string.dhizuku_step1), stringResource(R.string.dhizuku_step1_body), done = installed) {
        if (!installed) FilledTonalButton(onClick = { openUrl(ctx, "https://github.com/iamr0s/Dhizuku/releases") }, shape = CircleShape) { Text("GitHub") }
    }
    StepCard(2, stringResource(R.string.dhizuku_step2), stringResource(R.string.dhizuku_step2_body), done = delegated) {
        if (installed && !delegated) Button(onClick = {
            DhizukuState.requestPermission(ctx) { ok -> reqTick++; app.engine.notifyChanged(); if (!ok) android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(ctx, R.string.failed, Toast.LENGTH_SHORT).show() } }
        }, shape = CircleShape) { Text(stringResource(R.string.grant)) }
    }
}
