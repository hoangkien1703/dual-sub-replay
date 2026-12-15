package com.kienhoang.dualsubreplay

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.kienhoang.dualsubreplay.data.CrashReports
import com.kienhoang.dualsubreplay.data.ProblemLog
import com.kienhoang.dualsubreplay.ui.AppLanguageSettings
import com.kienhoang.dualsubreplay.ui.AppOpenHost
import com.kienhoang.dualsubreplay.ui.AppViewModel
import com.kienhoang.dualsubreplay.ui.GAME_CONTROLLER_SEEN_PREFERENCE
import com.kienhoang.dualsubreplay.ui.GameControllerKeys
import com.kienhoang.dualsubreplay.ui.LearningPlayerRoot
import com.kienhoang.dualsubreplay.ui.SetupLinkInbox
import com.kienhoang.dualsubreplay.ui.TvRemoteKeys
import com.kienhoang.dualsubreplay.ui.dropLeftoverFullscreenRotation
import com.kienhoang.dualsubreplay.ui.markGameControllerSeen
import com.kienhoang.dualsubreplay.ui.playAppOpenOnSplash
import com.kienhoang.dualsubreplay.ui.startAppOpen
import com.kienhoang.dualsubreplay.ui.theme.DualSubTheme
import com.kienhoang.dualsubreplay.update.AppUpdater
import com.kienhoang.dualsubreplay.update.REMOTE_SWITCH_CHECK_MS
import com.kienhoang.dualsubreplay.update.RemoteSwitchFetcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageSettings.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReports.install(this, BuildConfig.VERSION_NAME)
        ProblemLog.init(cacheDir)
        enableEdgeToEdge()
        allowContentInDisplayCutout()
        updateImmersiveMode(resources.configuration)
        dropLeftoverFullscreenRotation()
        // A cold start (not a rotation) gets the app-open animation once the first page is ready (AppOpenMotion.kt):
        // on Android 12+ it moves the system's own splash view, before that the app draws the logo itself.
        val openStyle = if (savedInstanceState == null) startAppOpen(this) else null
        val systemSplash = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        if (openStyle != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) playAppOpenOnSplash(openStyle)
        // The app theme wraps everything once, here: a dialog or overlay added anywhere below can't
        // fall back to Material's default purple (owner screenshot, 2026-12-12). AppThemeRootTest checks it.
        setContent { DualSubTheme { AppOpenHost(openStyle, drawLogo = !systemSplash) { LearningPlayerRoot(viewModel) } } }
        // The first controller button lists Settings → Game controller from then on.
        if (!getSharedPreferences("dual_sub_preferences", 0).getBoolean(GAME_CONTROLLER_SEEN_PREFERENCE, false)) {
            GameControllerKeys.onSeen = { markGameControllerSeen(applicationContext) }
        }
        handleIntent(intent)
        // Opening the app checks the switches and messages (at most hourly); this keeps checking every hour
        // while it stays open, and stops while it is in the background (owner request 2026-12-08).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    delay(REMOTE_SWITCH_CHECK_MS)
                    RemoteSwitchFetcher.onAppStarted(this@MainActivity)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        AppUpdater.onAppStarted(this)
        RemoteSwitchFetcher.onAppStarted(this)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) AppUpdater.onAppStopped(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    // The TV layout's remote keys come first; elsewhere TvRemoteKeys takes nothing. Then a game controller's
    // buttons on a phone layout. androidx.core marks its ComponentActivity override restricted, but
    // overriding Activity.dispatchKeyEvent is public API.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        TvRemoteKeys.dispatch(event, currentFocus) || GameControllerKeys.dispatch(event) || super.dispatchKeyEvent(event)

    // A controller whose D-pad moves hat axes: read before the YouTube page could take them.
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        GameControllerKeys.dispatchMotion(event) || super.dispatchGenericMotionEvent(event)

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateImmersiveMode(newConfig)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) updateImmersiveMode(resources.configuration)
    }

    private fun allowContentInDisplayCutout() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        window.attributes =
            window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
    }

    private fun updateImmersiveMode(configuration: Configuration) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE

        // Keep the top status bar out of the video experience in every orientation.
        controller.hide(WindowInsetsCompat.Type.statusBars())

        // Landscape keeps the existing fully immersive behavior. Portrait keeps the navigation
        // bar available while still removing the battery/time/status row from the top.
        if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            controller.hide(WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }
    }

    private fun handleIntent(intent: Intent?) {
        val sharedText =
            when (intent?.action) {
                Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                Intent.ACTION_VIEW -> intent.dataString
                else -> null
            }
        if (sharedText.isNullOrBlank()) return
        // A shared setup link (Settings → Backup & sharing) asks before it changes any setting.
        if (SetupLinkInbox.offer(sharedText)) return
        viewModel.acceptSharedText(sharedText)
    }
}
