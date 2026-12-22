package com.fazli.vispar.core

/*
 * Leaves out entries with nothing to play. The same rules as `shared/catalog.ts` in the backend and
 * `src/api/playable.ts`: saved progress counts playable episodes only, so all three must agree.
 */

private const val ZW = "[$WS\\u200c]*"
private val PROMO_TITLE = Regex(
    "(به${ZW}روز${ZW}رسانی|بروز${ZW}رسانی|آپدیت|اپدیت|نسخه${ZW}(ی${ZW})?جدید|اطلاعیه|اطلاع${ZW}رسانی|اپلیکیشن|اپلیکیشین|(نصب|دانلود)${ZW}(برنامه|اپ|اپلیکیشن))",
)
private val GREETING = Regex("^(سلام|با${ZW}(عرض${ZW})?سلام|ضمن${ZW}عرض|کاربر(ان)?${ZW}(عزیز|گرامی|محترم)|همراهان${ZW}(عزیز|گرامی)|قابل${ZW}توجه)")
private val FILM_CARD = Regex("نام[$WS]*(اصلی|پارسی|فارسی|فیلم|سریال|انیمیشن)|امتیاز|ژانر|کارگردان")
private val APP_FILE = Regex("\\.(apk|xapk|apks|ipa|exe|zip|rar)$", RegexOption.IGNORE_CASE)
private val WEB_ADDRESS = Regex("^https?://[^$WS]+", RegexOption.IGNORE_CASE)
private val LATIN = Regex("[A-Za-z]")
private val TAG = Regex("<[^>]+>")

private fun playable(s: Source): Boolean = WEB_ADDRESS.containsMatchIn(s.url.jsTrim()) && !isTrailer(s)

/** App-update notices and announcements that the catalogue lists as films. */
private fun isNotice(p: Poster): Boolean {
    val title = p.title.jsTrim()
    if (title.isNotEmpty() && !LATIN.containsMatchIn(title) && PROMO_TITLE.containsMatchIn(title)) return true
    val text = p.description.replace(TAG, " ").jsTrim()
    if (GREETING.containsMatchIn(text) && !FILM_CARD.containsMatchIn(text.take(300))) return true
    return p.sources.any { APP_FILE.containsMatchIn(it.url.jsTrim().substringBefore('?').substringBefore('#')) }
}

/** A series in a list never carries files (its episodes do), so it is kept. */
fun playablePosters(items: List<Poster>): List<Poster> = items.filter { !isNotice(it) && (it.type == ContentType.SERIE || it.sources.any(::playable)) }

fun playableSeasons(seasons: List<Season>): List<Season> =
    seasons.map { s -> s.copy(episodes = s.episodes.filter { e -> e.sources.any(::playable) }) }.filter { it.episodes.isNotEmpty() }
