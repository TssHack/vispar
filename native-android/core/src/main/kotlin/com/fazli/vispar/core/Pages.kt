package com.fazli.vispar.core

import kotlinx.serialization.Serializable

private val WEB = Regex("^https?://", RegexOption.IGNORE_CASE)

enum class Tab(val label: String, val longLabel: String = label) {
    HOME("خانه"),
    MOVIES("فیلم", "فیلم‌ها"),
    SERIES("سریال", "سریال‌ها"),
    SEARCH("جستجو"),
    LIBRARY("کتابخانه"),
    SETTINGS("تنظیمات"),
}

@Serializable
sealed interface Page {
    /** Pages opened later have higher numbers. */
    val id: Int

    /** The tabs. `asked`: a genre chosen on another page, or words to search for, on their way to the list. */
    @Serializable
    data class Tabs(override val id: Int, val tab: Tab = Tab.HOME, val asked: String? = null) : Page

    /** `name`: Android may end the app while it is out of sight, and with it all that the lists have read. */
    @Serializable
    data class Title(override val id: Int, val kind: ContentType, val title: Long, val name: String = "") : Page {
        val key get() = TitleKey(kind, title, name)
    }

    /** The player. `title` is 0 for a file that belongs to none. Without an `url` the usual file is taken once they are known. `episodeId`: finds the episode after the catalogue has moved it. */
    @Serializable
    data class Player(
        override val id: Int,
        val kind: ContentType,
        val title: Long,
        val name: String = "",
        val season: Int? = null,
        val episode: Int? = null,
        val episodeId: Long? = null,
        val url: String? = null,
        val quality: String = "",
    ) : Page {
        val key get() = TitleKey(kind, title, name)
    }
}

/** The pages on top of each other. The tabs lie at the bottom, and once more on top when a genre is opened from a title. */
@Serializable
data class Pages(val stack: List<Page> = listOf(Page.Tabs(0)), private val count: Int = 1) {
    val top: Page get() = stack.last()

    /** Whether "back" stays in the app. */
    val canGoBack: Boolean get() = stack.size > 1 || (top as? Page.Tabs)?.tab != Tab.HOME

    fun find(id: Int): Page? = stack.find { it.id == id }

    private fun push(page: (Int) -> Page) = Pages(stack + page(count), count + 1)

    private fun change(id: Int, run: (Page.Tabs) -> Page.Tabs) = copy(stack = stack.map { if (it is Page.Tabs && it.id == id) run(it) else it })

    fun select(id: Int, tab: Tab) = change(id) { it.copy(tab = tab, asked = null) }

    fun open(type: ContentType, title: Long, name: String = ""): Pages {
        val now = top
        // A second tap while the page is on its way.
        return if (now is Page.Title && now.kind == type && now.title == title) this else push { Page.Title(it, type, title, name) }
    }

    /** Plays a title. An open player goes on with the other one on the same page, so "back" leads to where it was opened. */
    fun play(what: PlayContext, file: Source? = null, episodeId: Long? = null): Pages {
        fun page(id: Int) = Page.Player(id, what.type, what.id, what.title, what.season, what.episode, episodeId, file?.url, file?.quality.orEmpty())
        val now = top
        return if (now is Page.Player) copy(stack = stack.dropLast(1) + page(now.id)) else push(::page)
    }

    /** A link such as vispar://movie/5, in its parts, or null when it leads nowhere. Anyone can write one. */
    fun follow(path: List<String>, query: (String) -> String?): Pages? {
        val type = when (path.firstOrNull()) {
            "movie" -> ContentType.MOVIE
            "series" -> ContentType.SERIE
            else -> null
        }
        // The list of all series has the name of the pages of one.
        if (type == ContentType.SERIE && path.size == 1) return show(Tab.SERIES, query("genre")?.takeIf { it.isNotEmpty() })
        if (type != null) return path.getOrNull(1)?.toLongOrNull()?.takeIf { it > 0 }?.let { open(type, it) }
        val tab = when (path.firstOrNull()) {
            "" -> Tab.HOME
            "movies" -> Tab.MOVIES
            "search" -> Tab.SEARCH
            "library" -> Tab.LIBRARY
            "settings" -> Tab.SETTINGS
            else -> null
        }
        if (tab == Tab.SEARCH) return query("q")?.let(::search) ?: show(tab, null)
        if (tab != null) return show(tab, query("genre")?.takeIf { it.isNotEmpty() && tab == Tab.MOVIES })
        if (path.firstOrNull() != "player") return null
        val url = query("url")?.takeIf { WEB.containsMatchIn(it) }
        // Without a title there is only the file.
        val title = ContentType.of(query("type").orEmpty())?.let { kind -> query("id")?.toLongOrNull()?.takeIf { it > 0 }?.let { kind to it } }
        if (url == null && title == null) return null
        val what = PlayContext(title?.first ?: ContentType.MOVIE, title?.second ?: 0, query("title").orEmpty(), query("s")?.toIntOrNull(), query("e")?.toIntOrNull())
        return play(what, url?.let { Source(0, query("q").orEmpty(), "", it) }, query("ep")?.toLongOrNull())
    }

    /** The list of one genre: films from a film, series from a series. */
    fun genre(type: ContentType, genre: String): Pages = show(if (type == ContentType.SERIE) Tab.SERIES else Tab.MOVIES, genre)

    /** The search page with these words, which may be none. */
    fun search(words: String): Pages = show(Tab.SEARCH, words)

    /** On the tabs that are open, or else on new ones. */
    private fun show(tab: Tab, asked: String?): Pages {
        val now = top
        return if (now is Page.Tabs) change(now.id) { it.copy(tab = tab, asked = asked) } else push { Page.Tabs(it, tab, asked) }
    }

    /** The list has it now. */
    fun taken(id: Int) = change(id) { it.copy(asked = null) }

    /** From a title that does not exist. */
    fun home() = Pages(stack.dropLast(1) + Page.Tabs(count), count + 1)

    /** From another tab first to the home tab, then to the page below. */
    fun back(): Pages {
        val now = top
        return when {
            now is Page.Tabs && now.tab != Tab.HOME -> select(now.id, Tab.HOME)
            stack.size > 1 -> copy(stack = stack.dropLast(1))
            else -> this
        }
    }
}
