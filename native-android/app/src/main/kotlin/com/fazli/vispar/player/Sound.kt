package com.fazli.vispar.player

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/** Takes the sound of the device while a film plays, and tells when another app wants it. */
class Sound(context: Context, private val onPause: () -> Unit, private val onQuiet: (Boolean) -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private var held = false
    private var quiet = false

    private val listener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                held = false
                onPause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> quieter(true)
            AudioManager.AUDIOFOCUS_GAIN -> quieter(false)
        }
    }

    private val request = if (Build.VERSION.SDK_INT < 26) null else {
        val film = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(film).setOnAudioFocusChangeListener(listener).build()
    }

    private fun quieter(on: Boolean) {
        if (quiet == on) return
        quiet = on
        onQuiet(on)
    }

    @Suppress("DEPRECATION")
    fun want(sound: Boolean) {
        if (sound == held) return
        if (sound) {
            val answer = if (Build.VERSION.SDK_INT >= 26) manager.requestAudioFocus(request!!) else manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            held = answer == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            quieter(false)
            // During a call.
            if (!held) onPause()
        } else {
            release()
            quieter(false)
        }
    }

    /** Also after another app took the sound: the device keeps the listener until it is given back. */
    @Suppress("DEPRECATION")
    fun release() {
        held = false
        if (Build.VERSION.SDK_INT >= 26) manager.abandonAudioFocusRequest(request!!) else manager.abandonAudioFocus(listener)
    }
}
