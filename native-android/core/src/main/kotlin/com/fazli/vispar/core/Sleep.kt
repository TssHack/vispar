package com.fazli.vispar.core

/** When the film stops by itself, for someone who falls asleep. */
sealed interface Sleep {
    data object Off : Sleep

    /** With this film or episode: the next one does not start. */
    data object AtEnd : Sleep

    /** `at`: on a clock that only runs forward, in ms. */
    data class After(val minutes: Int, val at: Long) : Sleep {
        /** Started minutes count: the last one is 1, not 0. */
        fun left(now: Long): Int = ((at - now + 59_999) / 60_000).toInt().coerceIn(1, minutes)
    }

    companion object {
        val CHOICES = listOf(15, 30, 45, 60, 90)

        fun after(minutes: Int, now: Long): After = After(minutes, now + minutes * 60_000L)
    }
}
