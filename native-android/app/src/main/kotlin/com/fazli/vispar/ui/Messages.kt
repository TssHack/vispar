package com.fazli.vispar.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp
import kotlinx.coroutines.delay

/** The question about notifications is closed like a message of the owner, under this name. */
private const val QUESTION = "app-notifications"

/** The viewer first sees where they are. */
private const val QUESTION_AFTER_MS = 2500L

/** What opens over the pages by itself: a message of the owner, or else the question about notifications. */
@Composable
fun Messages(app: VisparApp, follow: (String) -> Unit) {
    val feed by app.notices.feed.collectAsStateWithLifecycle()
    val seen by app.notices.seen.value.collectAsStateWithLifecycle()
    val message = app.notices.live(feed).find { it.popup && it.id !in seen.closed }
    if (message == null) return NotificationsQuestion(app)
    val close = { app.notices.close(message.id) }
    MessageWindow(message.title, message.body, close) {
        val url = message.url
        if (url != null) {
            Button({
                close()
                follow(url)
            }, Modifier.takesFocus().fillMaxWidth(), text = message.button ?: "مشاهده", large = true)
        }
        Button(close, (if (url == null) Modifier.takesFocus() else Modifier).fillMaxWidth(), text = if (url == null) "متوجه شدم" else "بستن", look = ButtonLook.SURFACE, large = url == null)
    }
}

/** Since Android 13 an app has to ask before its first notification. Asked once; later there are the settings. */
@Composable
private fun NotificationsQuestion(app: VisparApp) {
    if (app.isTv || Build.VERSION.SDK_INT < 33) return
    var asks by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(QUESTION_AFTER_MS)
        // Unknown, it could have been answered long ago.
        if (!app.notices.seen.load() || !app.settings.load()) return@LaunchedEffect
        val s = app.settings.value.value
        asks = !app.notifier.allowed && QUESTION !in app.notices.seen.value.value.closed && (s.notifyNotices || s.notifyEpisodes || s.notifyNewContent)
    }
    if (!asks) return
    val done = {
        app.notices.close(QUESTION)
        asks = false
    }
    val ask = askForNotifications(app, done) {
        done()
        app.toaster.show("اعلان‌ها فعال شد", Icons.BELL)
    }
    MessageWindow("از قسمت‌های جدید باخبر شوید", "وقتی سریال‌های لیست شما قسمت تازه‌ای داشته باشند یا خبر مهمی باشد، ویسپار خبرتان می‌کند. نوع اعلان‌ها را از تنظیمات انتخاب می‌کنید.", done) {
        Button(ask, Modifier.fillMaxWidth(), text = "روشن کردن اعلان‌ها", icon = Icons.BELL, large = true)
        Button(done, Modifier.fillMaxWidth(), text = "فعلاً نه", look = ButtonLook.GHOST)
    }
}

/**
 * Asks Android for the permission, and goes on with `then` once it is there. When Android no longer asks, or
 * never did, its settings of the app open instead.
 */
@Composable
fun askForNotifications(app: VisparApp, refused: () -> Unit = {}, then: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val go by rememberUpdatedState(then)
    val stop by rememberUpdatedState(refused)
    var askedAt by remember { mutableStateOf(0L) }
    fun answered() {
        if (app.notifier.allowed) return go()
        // Nobody can read and answer that fast: Android has not shown its question.
        if (System.currentTimeMillis() - askedAt < 400) openNotificationSettings(context)
        else app.toaster.show("اجازه‌ی اعلان داده نشد. از تنظیمات دستگاه فعالش کنید.", Icons.ALERT)
        stop()
    }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answered() }
    return {
        if (app.notifier.allowed) go()
        else if (Build.VERSION.SDK_INT < 33) openNotificationSettings(context)
        else {
            askedAt = System.currentTimeMillis()
            question.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

fun openNotificationSettings(context: Context) {
    val page = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(page) }
}

/** A few words in the middle of the screen, with what can be done about them. */
@Composable
private fun MessageWindow(title: String, body: String, onClose: () -> Unit, actions: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    SheetWindow(onClose, fade = true, veil = 0.72f) {
        val shape = RoundedCornerShape(28.dp)
        Column(
            Modifier
                .scrollsPastControls(scroll, 150.dp)
                .align(Alignment.Center)
                .padding(24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(max = (window.height * 0.86f).dp)
                .background(colors.surface, shape)
                .outline(colors.line, shape)
                // A tap beside a button must not reach the veil.
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(60.dp).background(colors.accent.copy(alpha = 0.16f), CircleShape), Alignment.Center) { Icon(Icons.BELL, 28, colors.accentText) }
            // Only this part gives way on a short screen: the buttons always stay in view.
            Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), Arrangement.spacedBy(8.dp)) {
                Txt(title, Modifier.fillMaxWidth().semantics { heading() }, size = 19f, weight = 800, align = TextAlign.Center)
                Txt(body, Modifier.fillMaxWidth(), size = 14f, color = colors.text2, line = 1.9f, align = TextAlign.Center)
            }
            Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { actions() }
        }
    }
}
