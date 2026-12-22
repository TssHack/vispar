package com.fazli.vispar.core

import java.math.BigDecimal
import java.math.RoundingMode

/** Numbers as the viewer reads them: Persian digits, or Latin ones when chosen in the settings. */
class Format(private val latin: Boolean = false) {
    fun num(value: String): String {
        if (latin) return value.map { if (it in '۰'..'۹') '0' + (it - '۰') else it }.joinToString("")
        return value.replace(DECIMAL_POINT, "$1٫$2").map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
    }

    fun num(value: Int): String = num(value.toString())

    /** 2.0.0 keeps its dots. */
    fun version(v: String): String {
        val s = if (v.startsWith("v", ignoreCase = true)) v.substring(1) else v
        return if (latin) s else s.map { if (it in '0'..'9') '۰' + (it - '0') else it }.joinToString("")
    }

    /** Seconds as "۱:۰۲:۰۵" or "۰۴:۰۹". */
    fun clock(totalSeconds: Double): String {
        val t = if (totalSeconds.isNaN()) 0L else maxOf(0L, Math.floor(totalSeconds).toLong())
        val pad = { n: Long -> n.toString().padStart(2, '0') }
        val (h, m, s) = Triple(t / 3600, t % 3600 / 60, t % 60)
        return num(if (h > 0) "$h:${pad(m)}:${pad(s)}" else "${pad(m)}:${pad(s)}")
    }

    /** 8.1 as "۸٫۱"; nothing for 0 and for what is not a score. */
    fun score(score: Double): String {
        if (!score.isFinite() || score <= 0) return ""
        // The exact binary value is rounded, as JavaScript's toFixed does.
        return num(BigDecimal(score).setScale(1, RoundingMode.HALF_UP).toPlainString())
    }

    /** How long ago, from milliseconds. */
    fun ago(ms: Long): String {
        val minutes = round(ms / 60_000.0)
        val hours = round(minutes / 60.0)
        return when {
            minutes < 1 -> "همین الان"
            minutes < 60 -> "${num(minutes)} دقیقه پیش"
            hours < 24 -> "${num(hours)} ساعت پیش"
            else -> "${num(round(hours / 24.0))} روز پیش"
        }
    }

    fun year(year: Int): String = if (year > 0) num(year) else ""

    private companion object {
        val DECIMAL_POINT = Regex("([0-9])\\.([0-9])")
    }
}

fun joinMeta(vararg parts: String?): String = parts.filterNot { it.isNullOrEmpty() }.joinToString(" · ")

fun qualityLabel(quality: String): String {
    val q = quality.lower()
    return when {
        "2160" in q || "4k" in q -> "Ultra HD"
        "1080" in q -> "Full HD"
        "720" in q -> "HD"
        "480" in q || "360" in q -> "کم‌حجم"
        else -> quality.ifEmpty { "نامشخص" }
    }
}

/** Short enough for a button: "1080 زیرنویس" is "1080p". Without a resolution the text stays. */
fun shortQuality(quality: String): String {
    val q = quality.jsTrim()
    val rank = qualityRank(q)
    return if (rank > 0) "${rank}p" else q
}
