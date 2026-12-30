package com.stickly.app.calendar

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import com.stickly.app.SticklyApplication
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Будится, когда в календаре что-то изменилось, даже если приложение закрыто, и раз в полдня — на всякий случай. */
class CalendarJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as SticklyApplication
        work = app.scope.launch {
            // Ждём следующего изменения заново: такая задача одноразовая. Делаем это до работы, чтобы ничего не упустить.
            try { app.calendar.sync() } finally { jobFinished(params, false) }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val CHANGED = 1
        private const val DAILY = 2

        fun schedule(context: Context) = guarded {
            val jobs = context.getSystemService(JobScheduler::class.java)
            val component = ComponentName(context, CalendarJob::class.java)
            jobs.schedule(
                JobInfo.Builder(CHANGED, component)
                    .addTriggerContentUri(JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                    .setTriggerContentUpdateDelay(2_000).setTriggerContentMaxDelay(20_000).build(),
            )
            if (jobs.getPendingJob(DAILY) == null) jobs.schedule(JobInfo.Builder(DAILY, component).setPeriodic(12L * 3_600_000).setPersisted(true).build())
        }

        fun cancel(context: Context) = guarded { context.getSystemService(JobScheduler::class.java).run { cancel(CHANGED); cancel(DAILY) } }

        private inline fun guarded(block: () -> Unit) {
            try { block() } catch (e: RuntimeException) { Log.w("Stickly", "Сверка календаря не назначена", e) }
        }
    }
}
