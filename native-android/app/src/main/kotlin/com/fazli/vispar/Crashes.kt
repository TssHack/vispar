package com.fazli.vispar

import android.content.Context
import android.os.Build
import com.fazli.vispar.core.describeCrash
import java.io.File

/** What ended the app the last time, kept for the next start: a page cannot be shown by an app that is going down. */
class Crashes(context: Context) {
    private val file = File(context.filesDir, "crash.txt")

    fun watch() {
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file.writeText(describeCrash(error, BuildConfig.VERSION_NAME, "android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")) }
            system?.uncaughtException(thread, error)
        }
    }

    /** Told once: if that page fails too, the next start goes on without it. */
    fun take(): String? = runCatching { file.takeIf { it.exists() }?.run { readText().also { delete() } } }.getOrNull()?.ifEmpty { null }
}
