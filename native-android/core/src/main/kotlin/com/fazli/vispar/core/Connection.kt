package com.fazli.vispar.core

import kotlinx.serialization.Serializable

/** `OFFLINE`: no internet at all. `SERVER`: the internet works, but no catalogue server does. */
enum class NetStatus { CHECKING, ONLINE, OFFLINE, SERVER }

/** Which step of a check is running. */
enum class NetPhase { INTERNET, SERVER, DONE }

/** What the catalogue servers said: one answered properly, the best was a server error, or nothing came back. */
enum class ServerAnswer { UP, DOWN, SILENT }

/**
 * The result of one check. A server that answers is all the app needs, whatever the probes say: on some
 * networks their addresses are blocked. Even an error from a server proves that there is internet.
 */
fun statusFor(internet: Boolean, server: ServerAnswer): NetStatus = when {
    server == ServerAnswer.UP -> NetStatus.ONLINE
    internet || server == ServerAnswer.DOWN -> NetStatus.SERVER
    else -> NetStatus.OFFLINE
}

/** Whether the app is cut off, for the strip above it, which stays while a check is running. */
fun isCutOff(before: Boolean, status: NetStatus): Boolean = if (status == NetStatus.CHECKING) before else status != NetStatus.ONLINE

private const val REPORT_GAP_MS = 10_000L

/** Whether a request that failed should start a check: only while online, and not one after the other. */
fun shouldProbe(status: NetStatus, now: Long, last: Long): Boolean = status == NetStatus.ONLINE && now - last >= REPORT_GAP_MS

enum class UpdateCheck { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, ERROR }

/** With the server back, the start waits at most this long for the check for updates, counted from the launch. */
const val START_UPDATE_WAIT_MS = 4000L

/** While the server is down, GitHub is asked again now and then, but it does not like to be asked often. */
private const val UPDATE_RECHECK_MS = 60_000L

/**
 * Whether to look for an update now: once at the start, as soon as there is internet, because a new version may
 * know another address of the server. And again while the server is down and the last check failed.
 */
fun looksForUpdate(net: NetStatus, phase: NetPhase, checked: Boolean, update: UpdateCheck, last: Long, now: Long): Boolean = when {
    net == NetStatus.OFFLINE || net == NetStatus.CHECKING && phase == NetPhase.INTERNET -> false
    update == UpdateCheck.CHECKING || update == UpdateCheck.AVAILABLE -> false
    !checked -> true
    else -> net == NetStatus.SERVER && update == UpdateCheck.ERROR && now - last >= UPDATE_RECHECK_MS
}

/** Whether the start stays a little longer, for a check for updates that is still running. */
fun waitsForUpdate(net: NetStatus, update: UpdateCheck, waited: Boolean): Boolean =
    net == NetStatus.ONLINE && !waited && (update == UpdateCheck.IDLE || update == UpdateCheck.CHECKING)

enum class StepState { WAIT, RUN, DONE, WARN }

@Serializable
data class StartStep(val label: String, val state: StepState, val highlight: Boolean = false)

/** The lines of the start screen. `version`: of the update that was found. */
fun startSteps(phase: NetPhase, net: NetStatus, update: UpdateCheck, version: String): List<StartStep> {
    val early = phase == NetPhase.INTERNET
    val found = !early && update == UpdateCheck.AVAILABLE
    return listOf(
        StartStep("بررسی اینترنت", if (early) StepState.RUN else StepState.DONE),
        StartStep(
            when {
                !found -> "بررسی به‌روزرسانی"
                version.isEmpty() -> "نسخه‌ی جدید آماده است"
                else -> "نسخه‌ی جدید $version آماده است"
            },
            when {
                early -> StepState.WAIT
                update == UpdateCheck.IDLE || update == UpdateCheck.CHECKING -> StepState.RUN
                update == UpdateCheck.ERROR -> StepState.WARN
                else -> StepState.DONE
            },
            found,
        ),
        StartStep(
            "اتصال به سرور محتوا",
            when {
                early -> StepState.WAIT
                phase == NetPhase.SERVER -> StepState.RUN
                net == NetStatus.SERVER -> StepState.WARN
                else -> StepState.DONE
            },
        ),
    )
}
