package com.miladx79.frostpro

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.miladx79.frostpro.core.Notifications
import com.miladx79.frostpro.core.SelfUpdater
import com.miladx79.frostpro.engine.privileged.ShizukuConnector
import com.miladx79.frostpro.ui.FrostRoot
import com.miladx79.frostpro.ui.FrostUi
import com.miladx79.frostpro.ui.MainTab
import com.miladx79.frostpro.ui.common.LocalApp
import com.miladx79.frostpro.ui.theme.Brand
import com.miladx79.frostpro.ui.theme.FrostAppearance
import com.miladx79.frostpro.ui.theme.FrostTheme
import com.miladx79.frostpro.ui.theme.LocalFrostExtras
import com.miladx79.frostpro.ui.theme.ThemeMode
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private var openRequest by mutableStateOf<String?>(null)
    private var revealed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        // The activity's resources carry FrostPro's language (AppCompat per-app locale) — use it for digits/sizes.
        com.miladx79.frostpro.ui.common.AppLocale.set(resources.configuration)
        val app = FrostApp.from(this)
        val motion = ValueAnimator.areAnimatorsEnabled()
        if (savedInstanceState != null || !motion) revealed = true
        val shownAt = android.os.SystemClock.uptimeMillis()
        splash.setKeepOnScreenCondition { app.apps.apps.value == null && android.os.SystemClock.uptimeMillis() - shownAt < 450 }
        splash.setOnExitAnimationListener { provider ->
            val icon = runCatching { provider.iconView }.getOrNull()
            if (!motion || icon == null) { provider.remove(); revealed = true; return@setOnExitAnimationListener }
            icon.animate().scaleX(1.25f).scaleY(1.25f).alpha(0f).setDuration(220).start()
            provider.view.animate().alpha(0f).setDuration(240).withEndAction { provider.remove() }.start()
            revealed = true
        }
        openRequest = requestOf(intent)

        setContent {
            val s = app.data.settings
            val mode by s.themeMode.flow.collectAsStateWithLifecycle()
            val dynamic by s.dynamicColor.flow.collectAsStateWithLifecycle()
            val amoled by s.amoled.flow.collectAsStateWithLifecycle()
            val themeId by s.themeId.flow.collectAsStateWithLifecycle()
            val contrast by s.contrast.flow.collectAsStateWithLifecycle()
            val motionPref by s.motion.flow.collectAsStateWithLifecycle()
            val font by s.font.flow.collectAsStateWithLifecycle()
            val textScale by s.textScale.flow.collectAsStateWithLifecycle()
            val corners by s.corners.flow.collectAsStateWithLifecycle()
            val density by s.density.flow.collectAsStateWithLifecycle()
            val backdrop by s.backdrop.flow.collectAsStateWithLifecycle()
            val appsLayout by s.appsLayout.flow.collectAsStateWithLifecycle()
            val appearance = remember(mode, dynamic, amoled, themeId, contrast, motionPref, font, textScale, corners, density, backdrop, appsLayout) {
                FrostAppearance(
                    mode = when (mode) { "light" -> ThemeMode.LIGHT; "dark" -> ThemeMode.DARK; else -> ThemeMode.SYSTEM },
                    dynamicColor = dynamic, amoled = amoled, themeId = themeId, contrast = contrast, motion = motionPref,
                    font = font, textScale = textScale, corners = corners, density = density, backdrop = backdrop, appsLayout = appsLayout,
                )
            }
            FrostTheme(appearance) {
                val dark = LocalFrostExtras.current.isDark
                LaunchedEffect(dark) {
                    enableEdgeToEdge(
                        statusBarStyle = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, Brand.PolarNight.toArgb()),
                        navigationBarStyle = if (dark) SystemBarStyle.dark(0) else SystemBarStyle.light(0, Brand.PolarNight.toArgb()),
                    )
                }
                val reveal by animateFloatAsState(if (revealed) 1f else 0f, tween(360, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)), label = "reveal")
                LaunchedEffect(Unit) { kotlinx.coroutines.delay(700); revealed = true }
                val scope = rememberCoroutineScope()
                val start = remember {
                    when (s.startTab.value) { "apps" -> MainTab.APPS; "frozen" -> MainTab.FROZEN; else -> MainTab.HOME }
                }
                val ui = remember { FrostUi(app, scope, this@MainActivity, start) }
                CompositionLocalProvider(LocalApp provides app) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = reveal; translationY = (1f - reveal) * 24.dp.toPx() }) {
                        FrostRoot(ui, openRequest, onOpenConsumed = { openRequest = null })
                    }
                }
            }
        }
        lifecycleScope.launch { runCatching { SelfUpdater.maybeCheck(this@MainActivity) } }
    }

    private var unlockedAt = 0L
    private var prompting = false

    /** Optional fingerprint / face lock (Settings → Freeze engine → Safety). Re-asks after 60 s in the background. */
    private fun maybeLock() {
        val app = FrostApp.from(this)
        if (!app.data.settings.appLock.value || prompting) return
        if (System.currentTimeMillis() - unlockedAt < 60_000) return
        val bm = androidx.biometric.BiometricManager.from(this)
        val auth = androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (bm.canAuthenticate(auth) != androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS) return
        prompting = true
        val prompt = androidx.biometric.BiometricPrompt(this, androidx.core.content.ContextCompat.getMainExecutor(this),
            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                    prompting = false; unlockedAt = System.currentTimeMillis()
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    prompting = false; finish()
                }
            })
        prompt.authenticate(
            androidx.biometric.BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.app_lock_title))
                .setSubtitle(getString(R.string.app_lock_sub))
                .setAllowedAuthenticators(auth)
                .build(),
        )
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && unlockedAt > 0) unlockedAt = System.currentTimeMillis()
    }

    override fun onResume() {
        super.onResume()
        visible = true
        com.miladx79.frostpro.ui.common.AppLocale.set(resources.configuration)
        maybeLock()
        val app = FrostApp.from(this)
        app.apps.refresh(debounceMs = 100)
        // Binder / PackageManager work stays off the main thread.
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { ShizukuConnector.refresh() }
            runCatching { app.engine.reconcile() }
        }
    }

    override fun onPause() {
        super.onPause()
        visible = false
    }

    companion object {
        /** Is FrostPro on screen (results then show as an in-app banner instead of a toast / notification)? */
        @Volatile var visible = false
            private set
    }

    private fun requestOf(i: Intent?): String? = when {
        i?.action == "com.miladx79.frostpro.OPEN_FROZEN" -> "frozen"
        else -> i?.getStringExtra(Notifications.EXTRA_OPEN)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestOf(intent)?.let { openRequest = it }
    }
}
