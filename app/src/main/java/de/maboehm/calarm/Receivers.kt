package de.maboehm.calarm

import android.app.job.JobParameters
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import kotlin.concurrent.thread

/** Runs work off the main thread while keeping the broadcast, and the CPU, alive. */
private fun BroadcastReceiver.async(ctx: Context, work: (Context) -> Unit) {
    val app = ctx.applicationContext
    val pending = goAsync()
    val lock = app.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "calarm:work").apply { acquire(30_000) }
    thread {
        try {
            work(app)
        } catch (e: Exception) {
            Log.e("Calarm", "background work failed", e)
        } finally {
            if (lock.isHeld) lock.release()
            pending.finish()
        }
    }
}

/** The system alarm went off. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = async(ctx) {
        if (Engine.fire(it)) it.startForegroundService(Intent(it, RingService::class.java))
    }
}

/** Reboot, app update, clock or time zone change, calendar change: rebuild the plan. */
class RefreshReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = async(ctx) {
        applyTheme(it, Engine.state(it).value.settings.theme)
        Engine.reconcile(it)
        // A reboot or update silenced a ringing alarm: carry on right away.
        if (Engine.state(it).value.ringing.isNotEmpty()) it.startForegroundService(Intent(it, RingService::class.java))
    }
}

/** Buttons in the notifications. */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) = async(ctx) {
        when (intent.action) {
            SNOOZE -> Engine.snooze(it)
            SHOW_AGAIN -> if (Engine.state(it).value.ringing.isNotEmpty())
                it.startForegroundService(Intent(it, RingService::class.java))
            DISMISS_SNOOZED -> Engine.dismiss(it, snoozed = true)
        }
    }

    companion object {
        const val SNOOZE = "de.maboehm.calarm.SNOOZE"
        const val SHOW_AGAIN = "de.maboehm.calarm.SHOW_AGAIN"
        const val DISMISS_SNOOZED = "de.maboehm.calarm.DISMISS_SNOOZED"
    }
}

class SyncJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            runCatching { Engine.reconcile(applicationContext) }
            jobFinished(params, false)
            // A content watch is one-shot, so set it up again.
            if (Engine.isWatchJob(params.jobId)) Engine.ensureJobs(applicationContext, renewWatch = true)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = true
}
