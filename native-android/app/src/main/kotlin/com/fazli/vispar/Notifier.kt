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

/** The channel of the Expo app: what the viewer has set for it in Android stays. */
private const val CHANNEL = "news"
private const val AMBER = 0xFFF2B544.toInt()

/** The notifications of the app, all sent by itself. A TV has no place for them. */
class Notifier(private val context: Context, private val tv: Boolean) {
    private val manager = NotificationManagerCompat.from(context)
    private val last = AtomicInteger((System.currentTimeMillis() / 1000).toInt())

    val allowed: Boolean get() = !tv && manager.areNotificationsEnabled()

    /** `url`: a page of the app, or an https address, that a tap opens. Returns whether it was sent. */
    @SuppressLint("MissingPermission")
    fun show(title: String, body: String, url: String = "/"): Boolean {
        if (!allowed) return false
        val number = last.incrementAndGet()
        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_VIEW).setData(Uri.parse(if (url.startsWith("/")) "vispar:/$url" else url))
        return runCatching {
            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_DEFAULT).setName("تازه‌های ویسپار").setLightColor(AMBER).build(),
            )
            manager.notify(
                number,
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.icon_notification)
                    .setColor(AMBER)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    // They only come while the app is open: news, not an alarm.
                    .setSilent(true)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, number, open, PendingIntent.FLAG_IMMUTABLE))
                    .build(),
            )
        }.isSuccess
    }
}
