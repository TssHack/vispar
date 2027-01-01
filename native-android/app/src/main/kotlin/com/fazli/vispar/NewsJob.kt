package com.fazli.vispar

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val ID = 1
private const val EVERY = 3 * 60 * 60_000L

/** Looks for what is new while the app is closed. Android chooses the moment, together with the jobs of other apps. */
class NewsJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as VisparApp
        if (!app.notifier.allowed) return false
        work = app.scope.launch {
            try {
                app.lookWhileClosed()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // The next time tries again.
            }
            app.connection.hangUp()
            jobFinished(params, false)
        }
        return true
    }

    /** Out of time, or the network is gone. The next turn comes as planned. */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }

    companion object {
        /** Planned once: doing it again would start the wait over. */
        fun plan(app: VisparApp) {
            // Some devices refuse jobs. Then the app looks while it is open, as ever.
            runCatching {
                val jobs = app.getSystemService(JobScheduler::class.java)
                if (jobs.getPendingJob(ID)?.intervalMillis == EVERY) return
                jobs.schedule(
                    JobInfo.Builder(ID, ComponentName(app, NewsJob::class.java))
                        .setPeriodic(EVERY)
                        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                        // Also after the device was off.
                        .setPersisted(true)
                        .build(),
                )
            }
        }
    }
}
