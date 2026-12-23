package com.fazli.vispar

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.net.Uri
import com.fazli.vispar.core.AppKind
import com.fazli.vispar.core.OUTSIDE_APPS
import com.fazli.vispar.core.OutsideApp
import com.fazli.vispar.ui.Icons
import com.fazli.vispar.ui.Toaster

/** Hands films and links to other apps. */
class Outside(private val context: Context, private val toaster: Toaster) {
    /** What `installed` found last, for a list that must not change under the finger. */
    @Volatile
    var known: Map<String, Drawable> = emptyMap()
        private set

    /** The installed ones of the list with their pictures. It asks the system, so not on the main thread. */
    fun installed(): Map<String, Drawable> = buildMap {
        for (app in OUTSIDE_APPS) runCatching { context.packageManager.getApplicationIcon(app.packageName) }.onSuccess { put(app.id, it) }
    }.also { known = it }

    private fun isInstalled(app: OutsideApp) = runCatching { context.packageManager.getApplicationInfo(app.packageName, 0) }.isSuccess

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        // It is there but does not let others in.
        false
    }

    private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    /** A page of its own in the list of recent apps, not one of Vispar's. */
    private fun page(url: String) = view(url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    private fun film(url: String) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")

    /** Opens the page to install the app where it is missing. */
    fun open(app: OutsideApp, url: String, title: String) {
        val intent = (if (app.kind == AppKind.PLAYER) film(url) else view(url)).setPackage(app.packageName)
        if (app.titled) intent.putExtra("title", title)
        if (start(intent)) return
        if (isInstalled(app)) {
            // Not every app takes every link. The store would only show what the viewer already has.
            toaster.show("${app.name} این لینک را باز نکرد؛ با برنامه‌ی دیگری باز می‌شود", Icons.ALERT)
            return if (app.kind == AppKind.PLAYER) play(url, title) else download(url)
        }
        toaster.show("${app.name} نصب نیست؛ صفحه‌ی دانلودش باز می‌شود", Icons.DOWNLOAD)
        if (!start(page("market://details?id=${app.packageName}"))) start(page("https://play.google.com/store/apps/details?id=${app.packageName}"))
    }

    /** Lets Android ask which player it should be. */
    fun play(url: String, title: String) {
        if (!start(film(url).putExtra("title", title)) && !start(page(url))) toaster.show("برنامه‌ای برای باز کردن این لینک پیدا نشد", Icons.ALERT)
    }

    /** The browser, or whatever takes links on this device. */
    fun download(url: String) {
        if (!start(page(url))) toaster.show("باز کردن لینک ممکن نشد", Icons.ALERT)
    }

    /** A web address. Some TV boxes have no browser: the address is shown instead, long enough to type it on another device. */
    fun browse(url: String): Boolean = start(page(url)).also {
        if (!it) toaster.show("مرورگری پیدا نشد. این نشانی را در دستگاه دیگری باز کنید:\n${url.removePrefix("https://")}", Icons.ALERT, 12_000)
    }

    fun share(url: String, title: String) {
        start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title), null))
    }

    fun copy(url: String) {
        if (copy(context, url)) toaster.show("لینک کپی شد", Icons.CHECK) else toaster.show("کپی لینک ممکن نشد", Icons.ALERT)
    }
}

fun copy(context: Context, text: String): Boolean = runCatching {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
}.isSuccess

/** The text on the clipboard, which an app may read only while it is in front; null when that is refused. */
fun paste(context: Context): String? = try {
    context.getSystemService(ClipboardManager::class.java).primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
} catch (_: SecurityException) {
    null
}
