package com.fazli.vispar.core

enum class AppKind { PLAYER, DOWNLOADER }

/** An app that a film can be handed to. */
class OutsideApp(
    /** The name in the settings. */
    val id: String,
    val name: String,
    val packageName: String,
    val kind: AppKind = AppKind.PLAYER,
    /** Offered on a TV too. */
    val tv: Boolean = false,
    /** It shows the title it is given. */
    val titled: Boolean = false,
)

/** The list of src/external/apps.ts. The manifest names the same packages, or Android hides them from the app. */
val OUTSIDE_APPS = listOf(
    OutsideApp("vlc", "VLC", "org.videolan.vlc", tv = true, titled = true),
    OutsideApp("mx", "MX Player", "com.mxtech.videoplayer.ad", tv = true, titled = true),
    OutsideApp("mxpro", "MX Player Pro", "com.mxtech.videoplayer.pro", tv = true, titled = true),
    OutsideApp("mpv", "mpv", "is.xyz.mpv", tv = true),
    OutsideApp("just", "Just Player", "com.brouken.player", tv = true, titled = true),
    OutsideApp("kodi", "Kodi", "org.xbmc.kodi", tv = true),
    OutsideApp("kmplayer", "KMPlayer", "com.kmplayer"),
    OutsideApp("xplayer", "XPlayer", "video.player.videoplayer"),
    OutsideApp("nplayer", "nPlayer", "com.newin.nplayer.pro"),
    OutsideApp("adm", "ADM", "com.dv.adm", AppKind.DOWNLOADER),
    OutsideApp("admpro", "ADM Pro", "com.dv.adm.pay", AppKind.DOWNLOADER),
    OutsideApp("1dm", "1DM", "idm.internet.download.manager", AppKind.DOWNLOADER),
    OutsideApp("1dmplus", "1DM+", "idm.internet.download.manager.plus", AppKind.DOWNLOADER),
    OutsideApp("fdm", "FDM", "org.freedownloadmanager.fdm", AppKind.DOWNLOADER),
)

/** Those to offer, the installed ones first. */
fun appsFor(kind: AppKind, tv: Boolean, installed: Set<String>): List<OutsideApp> =
    OUTSIDE_APPS.filter { it.kind == kind && (!tv || it.tv) }.sortedBy { it.id !in installed }

/** Who gets a film. */
sealed interface Handler {
    /** The player of the app, or for a download the system. */
    data object Own : Handler
    data object Ask : Handler
    data class App(val app: OutsideApp) : Handler
}

/** `mode` is the setting: "internal" or "system", "ask", or the id of an app. An unknown one, as from a later version, counts as the own. */
fun handlerOf(mode: String, ask: Boolean = false): Handler {
    if (ask || mode == "ask") return Handler.Ask
    return OUTSIDE_APPS.find { it.id == mode }?.let(Handler::App) ?: Handler.Own
}
