package com.fazli.vispar

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.atomic.AtomicInteger

private const val AMBER = 0xFFF2B544.toInt()

/** What a notification is about, each with a channel that the viewer can set in Android. `pops`: it shows itself on the screen. */
enum class Kind(val channel: String, val title: String, val pops: Boolean) {
    /** The channel of the Expo app: what the viewer has set for it in Android stays. */
    NEWS("news", "تازه‌های ویسپار", false),
    EPISODES("episodes", "قسمت‌های جدید سریال‌های من", true),
    MESSAGES("messages", "پیام‌های ویسپار", true),
}

/** The notifications of the app, all sent by itself. A TV has no place for them. */
class Notifier(private val context: Context, private val tv: Boolean) {
    private val manager = NotificationManagerCompat.from(context)
    private val last = AtomicInteger((System.currentTimeMillis() / 1000).toInt())

    val allowed: Boolean get() = !tv && manager.areNotificationsEnabled()

    private fun set(kind: Kind) = manager.getNotificationChannelCompat(kind.channel)?.importance

    /** What the viewer has set for the channel, or what it starts with. */
    private fun importance(kind: Kind): Int = set(kind) ?: when {
        !kind.pops -> NotificationManagerCompat.IMPORTANCE_DEFAULT
        // The Expo app sent everything through one channel: who has silenced it stays undisturbed.
        else -> set(Kind.NEWS)?.takeIf { it < NotificationManagerCompat.IMPORTANCE_DEFAULT } ?: NotificationManagerCompat.IMPORTANCE_HIGH
    }

    /** Whether the viewer has turned this kind off in Android. */
    fun blocked(kind: Kind) = importance(kind) == NotificationManagerCompat.IMPORTANCE_NONE

    /** Whether the channel may be used. */
    private fun open(kind: Kind): Boolean {
        if (set(kind) == null) manager.createNotificationChannel(NotificationChannelCompat.Builder(kind.channel, importance(kind)).setName(kind.title).setLightColor(AMBER).build())
        return !blocked(kind)
    }

    /**
     * `url`: a page of the app, or an https address, that a tap opens. `quiet`: only a line in the list, as one
     * of several. Returns whether it was sent.
     */
    @SuppressLint("MissingPermission")
    fun show(kind: Kind, title: String, body: String, url: String = "/", quiet: Boolean = false): Boolean {
        if (!allowed) return false
        val number = last.incrementAndGet()
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(if (url.startsWith("/")) "vispar:/$url" else url))
        val silent = quiet || !kind.pops
        return runCatching {
            if (!open(kind)) return false
            manager.notify(
                number,
                NotificationCompat.Builder(context, kind.channel)
                    .setSmallIcon(R.drawable.icon_notification)
                    .setColor(AMBER)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    // Android 7 has no channels. There these two make it show itself.
                    .setPriority(if (silent) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(if (silent) 0 else NotificationCompat.DEFAULT_ALL)
                    .setSilent(silent)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, number, open, PendingIntent.FLAG_IMMUTABLE))
                    .build(),
            )
        }.isSuccess
    }
}
