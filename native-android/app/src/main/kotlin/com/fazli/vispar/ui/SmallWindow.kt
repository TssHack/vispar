package com.fazli.vispar.ui

import android.app.Activity
import android.app.AppOpsManager
import android.app.PictureInPictureParams
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Process
import android.util.Rational
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import kotlin.math.roundToInt

/** The limits of Android for the shape of the window. */
private const val WIDEST = 2.39f

/** Whether the app is drawn in a small window over other apps now. */
@Composable
fun inSmallWindow(): Boolean {
    val activity = LocalActivity.current as? ComponentActivity ?: return false
    var small by remember { mutableStateOf(activity.isInPictureInPictureMode) }
    DisposableEffect(activity) {
        val listener = Consumer<PictureInPictureModeChangedInfo> { small = it.isInPictureInPictureMode }
        activity.addOnPictureInPictureModeChangedListener(listener)
        onDispose { activity.removeOnPictureInPictureModeChangedListener(listener) }
    }
    return small
}

/** Whether the device knows small windows that take the shape of a film. */
fun knowsSmallWindow(context: Context): Boolean = Build.VERSION.SDK_INT >= 26 && context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

/** Whether the viewer has left it on for this app. */
fun allowsSmallWindow(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < 26) return false
    val ops = context.getSystemService(AppOpsManager::class.java)
    val answer = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), context.packageName)
    else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_PICTURE_IN_PICTURE, Process.myUid(), context.packageName)
    return answer == AppOpsManager.MODE_ALLOWED
}

/** `ratio`: width by height, 0 while nobody knows. `auto`: Android opens it when the viewer leaves the app, from version 12 on. */
@RequiresApi(26)
private fun shape(ratio: Float, auto: Boolean, picture: View?): PictureInPictureParams {
    val params = PictureInPictureParams.Builder()
    if (ratio > 0) params.setAspectRatio(Rational((ratio.coerceIn(1 / WIDEST, WIDEST) * 1000).roundToInt().coerceIn(419, 2389), 1000))
    // The window grows out of the picture.
    val place = Rect()
    if (picture?.getGlobalVisibleRect(place) == true) params.setSourceRectHint(place)
    if (Build.VERSION.SDK_INT >= 31) params.setAutoEnterEnabled(auto)
    return params.build()
}

/** Told before the viewer leaves. */
fun Activity.prepareSmallWindow(ratio: Float, auto: Boolean, picture: View?) {
    // Some devices say they know it and then refuse.
    if (Build.VERSION.SDK_INT >= 26) runCatching { setPictureInPictureParams(shape(ratio, auto, picture)) }
}

/** False when Android refuses, as when the viewer has turned it off for this app. */
fun Activity.openSmallWindow(ratio: Float, auto: Boolean, picture: View?): Boolean =
    Build.VERSION.SDK_INT >= 26 && runCatching { enterPictureInPictureMode(shape(ratio, auto, picture)) }.getOrDefault(false)
