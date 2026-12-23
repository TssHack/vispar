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
    /** The installed ones of the list with their pictures. It asks the system, so not on the main thread. */
    fun installed(): Map<String, Drawable> = buildMap {
        for (app in OUTSIDE_APPS) runCatching { context.packageManager.getApplicationIcon(app.packageName) }.onSuccess { put(app.id, it) }
    }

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
    private fun film(url: String) = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(url), "video/*")

    /** Opens the page to install the app where it is missing. */
    fun open(app: OutsideApp, url: String, title: String) {
        val intent = (if (app.kind == AppKind.PLAYER) film(url) else view(url)).setPackage(app.packageName)
        if (app.titled) intent.putExtra("title", title)
        if (start(intent)) return
        toaster.show("${app.name} نصب نیست؛ صفحه‌ی دانلودش باز می‌شود", Icons.DOWNLOAD)
        if (!start(view("market://details?id=${app.packageName}"))) start(view("https://play.google.com/store/apps/details?id=${app.packageName}"))
    }

    /** Lets Android ask which player it should be. */
    fun play(url: String, title: String) {
        if (!start(film(url).putExtra("title", title)) && !start(view(url))) toaster.show("برنامه‌ای برای باز کردن این لینک پیدا نشد", Icons.ALERT)
    }

    /** The browser, or whatever takes links on this device. */
    fun download(url: String) {
        if (!start(view(url))) toaster.show("باز کردن لینک ممکن نشد", Icons.ALERT)
    }

    fun share(url: String, title: String) {
        start(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), title))
    }

    fun copy(url: String) {
        if (copy(context, url)) toaster.show("لینک کپی شد", Icons.CHECK) else toaster.show("کپی لینک ممکن نشد", Icons.ALERT)
    }
}

fun copy(context: Context, text: String): Boolean = runCatching {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, text))
}.isSuccess
