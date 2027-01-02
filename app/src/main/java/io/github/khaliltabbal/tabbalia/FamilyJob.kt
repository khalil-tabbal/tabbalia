package io.github.khaliltabbal.tabbalia

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlin.concurrent.thread

/** Exchanges with the family as soon as Android allows the network, and tries again later if it fails. */
class FamilyJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread(name = "family") { jobFinished(params, !reminders.family.sync()) }
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val ID = 1
        private const val FIRST_RETRY_MS = 30_000L

        fun request(context: Context) {
            val job = JobInfo.Builder(ID, ComponentName(context, FamilyJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(FIRST_RETRY_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                .build()
            context.getSystemService(JobScheduler::class.java).schedule(job)
        }
    }
}
