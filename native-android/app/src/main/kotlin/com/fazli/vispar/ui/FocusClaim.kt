package com.fazli.vispar.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Where the remote starts on a page of a TV: once, at the first item. Lives as long as the window, because a
 * list forgets its items when they scroll away and a page when another tab is opened; later the remote
 * stays where the viewer put it.
 */
class FocusClaim {
    /** The item that asks for the remote when it is there. */
    var next by mutableStateOf<Int?>(0)
        private set

    /** Something on the page has it now. */
    fun claimed() {
        next = null
    }

    /** This item asks next, once: for when the control that has the remote is about to go away. */
    fun handTo(index: Int) {
        next = index
    }
}
