package com.fazli.vispar

import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.Global
import android.view.animation.AccelerateInterpolator
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fazli.vispar.core.windowLayout
import com.fazli.vispar.ui.Messages
import com.fazli.vispar.ui.Shell
import com.fazli.vispar.ui.StartScreen
import com.fazli.vispar.ui.ToastHost
import com.fazli.vispar.ui.UpdateSheet
import com.fazli.vispar.ui.VisparTheme
import com.fazli.vispar.ui.colors
import kotlinx.coroutines.launch

private const val LINK = "link"

class MainActivity : ComponentActivity() {
    /** A link that opened the app, until its page is there. */
    private var link by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The logo stays until the first page can be drawn in the right theme.
        installSplashScreen().run {
            setKeepOnScreenCondition { (application as VisparApp).theme.value == null }
            setOnExitAnimationListener { logo ->
                logo.view.animate().setDuration(400).alpha(0f).setInterpolator(AccelerateInterpolator()).withEndAction {
                    // The way of the library would also set the icons of the status bar, which are ours by now.
                    if (Build.VERSION.SDK_INT < 31) logo.remove() else (logo.view as SplashScreenView).remove()
                }.start()
            }
        }
        super.onCreate(savedInstanceState)
        (application as VisparApp).start.opens()
        enableEdgeToEdge()
        // Opened again by Android, the pages are kept and the link is an old one. So it is from the list of recent apps.
        if (savedInstanceState == null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) link = intent.data
        // Not followed yet: the start may take a while.
        savedInstanceState?.getString(LINK)?.let { link = Uri.parse(it) }
        setContent { Root(application as VisparApp) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        link?.let { outState.putString(LINK, "$it") }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.let { link = it }
    }

    @Composable
    private fun Root(app: VisparApp) {
        val settings by app.settings.value.collectAsStateWithLifecycle()
        // Nothing is drawn before the theme is known, or the wrong one would flash.
        val theme by app.theme.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            app.settings.load()
            app.library.load()
            app.recent.load()
            app.playback.load()
            app.subtitles.load()
            app.loadTheme()
            app.start.begin()
            app.movies.start()
            app.series.start()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { app.saveNow() }
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { app.connection.watch() }
                app.watch()
            }
        }
        LifecycleEventEffect(Lifecycle.Event.ON_START) {
            app.movies.refresh()
            app.series.refresh()
        }
        val known = theme ?: return
        val size = LocalWindowInfo.current.containerSize
        val layout = with(LocalDensity.current) {
            remember(size, settings.density) { windowLayout(size.width.toDp().value.toInt(), size.height.toDp().value.toInt(), app.isTv, settings.density) }
        }
        val still = deviceStill()
        VisparTheme(known, settings, layout, still) {
            val dark = colors.dark
            // Once for each theme: the player has its own say about the bars while it is open.
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                // The thin veil Android puts behind the three buttons, as in the Expo app.
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = true
            }
            val start by app.start.value.collectAsStateWithLifecycle()
            val outside = remember { Outside(this, app.toaster) }
            var playing by remember { mutableStateOf(false) }
            Box(Modifier.fillMaxSize()) {
                if (start.over) Shell(app, outside, link, { playing = it }) { link = null } else StartScreen(app, outside)
                ToastHost(app.toaster)
            }
            // One that is found while a film plays waits until the player is left.
            if (!start.over || !playing) UpdateSheet(app.updates, outside)
            val update by app.updates.value.collectAsStateWithLifecycle()
            if (start.over && !playing && !update.open) Messages(app) { link = Uri.parse(if (it.startsWith("/")) "vispar:/$it" else it) }
        }
    }

    /** Whether animations are off on the device. Followed, because it can change while the app is open. */
    @Composable
    private fun deviceStill(): Boolean {
        fun read() = Global.getFloat(contentResolver, Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f
        var still by remember { mutableStateOf(read()) }
        DisposableEffect(Unit) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    still = read()
                }
            }
            contentResolver.registerContentObserver(Global.getUriFor(Global.TRANSITION_ANIMATION_SCALE), false, observer)
            onDispose { contentResolver.unregisterContentObserver(observer) }
        }
        return still
    }
}
