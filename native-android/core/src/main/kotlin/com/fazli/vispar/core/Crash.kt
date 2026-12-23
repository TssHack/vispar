package com.fazli.vispar.core

private const val MAX_MESSAGE = 600
private const val MAX_LINES = 8

/** Plain text about a crash that the viewer can paste into a report. `system`: the version of Android and the device. */
fun describeCrash(error: Throwable, version: String, system: String): String {
    // The first cause says what went wrong, the others only where it was noticed.
    val cause = generateSequence(error) { it.cause }.take(10).last()
    return buildList {
        add("Vispar $version ($system)")
        add("${cause.javaClass.name}: ${cause.message.orEmpty().trim().take(MAX_MESSAGE).ifEmpty { "(no message)" }}")
        if (cause.stackTrace.isNotEmpty()) add("")
        cause.stackTrace.take(MAX_LINES).forEach { add("at $it") }
    }.joinToString("\n")
}
