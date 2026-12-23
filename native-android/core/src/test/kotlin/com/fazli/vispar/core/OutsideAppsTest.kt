package com.fazli.vispar.core

import org.junit.Assert.assertEquals
import org.junit.Test

class OutsideAppsTest {
    @Test
    fun `installed apps come first, in the order of the list`() {
        assertEquals(listOf("mpv", "nplayer", "vlc", "mx"), appsFor(AppKind.PLAYER, false, setOf("nplayer", "mpv", "adm")).map { it.id }.take(4))
        assertEquals("fdm", appsFor(AppKind.DOWNLOADER, false, setOf("fdm")).first().id)
    }

    @Test
    fun `a TV is offered only what works with a remote`() {
        assertEquals(listOf("vlc", "mx", "mxpro", "mpv", "just", "kodi"), appsFor(AppKind.PLAYER, true, emptySet()).map { it.id })
    }

    @Test
    fun `the setting says who gets a film`() {
        assertEquals(Handler.Own, handlerOf("internal"))
        assertEquals(Handler.Own, handlerOf("system"))
        assertEquals(Handler.Ask, handlerOf("ask"))
        assertEquals(Handler.Ask, handlerOf("vlc", ask = true))
        assertEquals("org.videolan.vlc", (handlerOf("vlc") as Handler.App).app.packageName)
        assertEquals(Handler.Own, handlerOf("an app of a later version"))
    }
}
