package com.fazli.vispar

import android.database.ContentObserver
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.Global
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.windowLayout
import com.fazli.vispar.ui.BottomNav
import com.fazli.vispar.ui.CatalogScreen
import com.fazli.vispar.ui.FocusClaim
import com.fazli.vispar.ui.HomeActions
import com.fazli.vispar.ui.HomeScreen
import com.fazli.vispar.ui.SideRail
import com.fazli.vispar.ui.Tab
import com.fazli.vispar.ui.TopNav
import com.fazli.vispar.ui.Txt
import com.fazli.vispar.ui.VisparTheme
import com.fazli.vispar.ui.colors
import com.fazli.vispar.ui.window as sizes

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root(application as VisparApp) }
    }

    @Composable
    private fun Root(app: VisparApp) {
        val settings by app.settings.value.collectAsStateWithLifecycle()
        // Nothing is drawn before the theme is known, or the wrong one would flash.
        var theme by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) {
            app.settings.load()
            app.library.load()
            theme = app.themePreference()
            app.movies.start()
            app.series.start()
        }
        LifecycleEventEffect(Lifecycle.Event.ON_STOP) { app.saveNow() }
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
            SideEffect {
                val style = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                // The thin veil Android puts behind the three buttons, as in the Expo app.
                if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = true
            }
            Shell(app)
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

    @Composable
    private fun Shell(app: VisparApp) {
        var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
        val select = { next: Tab -> tab = next }
        // Back leads to the home page first, as in the Expo app.
        BackHandler(tab != Tab.HOME) { tab = Tab.HOME }
        val kept = rememberSaveableStateHolder()
        val claims = remember { Tab.entries.associateWith { FocusClaim() } }
        // A genre chosen on another page, on its way to the list.
        var asked by remember { mutableStateOf<String?>(null) }
        val toGenre = { genre: String ->
            asked = genre
            tab = Tab.MOVIES
        }
        // One page that moves: turning a tablet or a phone puts it in another frame, with its filters and its place.
        val page = remember {
            movableContentOf {
                kept.SaveableStateProvider(tab) {
                    val claim = claims.getValue(tab)
                    when (tab) {
                        Tab.HOME -> HomeScreen(app, HomeActions(open = {}, play = {}, resume = {}, select = select, genre = toGenre, claim = claim))
                        Tab.MOVIES -> CatalogScreen(app, ContentType.MOVIE, tab.longLabel, claim, asked, { asked = null }, onOpen = {})
                        Tab.SERIES -> CatalogScreen(app, ContentType.SERIE, tab.longLabel, claim, null, {}, onOpen = {})
                        // The other pages follow in the order of docs/android-native.md.
                        else -> Box(Modifier.fillMaxSize().background(colors.bg), contentAlignment = Alignment.Center) { Txt(tab.longLabel, size = 18f, weight = 800, align = TextAlign.Center) }
                    }
                }
            }
        }
        when {
            sizes.isTv -> Row(Modifier.fillMaxSize().background(colors.bg)) {
                SideRail(tab, select)
                Box(Modifier.weight(1f)) { page() }
            }
            sizes.isWide -> Column(Modifier.fillMaxSize().background(colors.bg)) {
                TopNav(tab, select, Modifier.statusBarsPadding())
                Box(Modifier.weight(1f)) { page() }
            }
            else -> Column(Modifier.fillMaxSize().background(colors.bg)) {
                Box(Modifier.weight(1f)) { page() }
                BottomNav(tab, select)
            }
        }
    }
}
