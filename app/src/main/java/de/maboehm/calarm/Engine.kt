package de.maboehm.calarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.provider.CalendarContract
import android.util.AtomicFile
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Holds the persisted state and keeps exactly one system alarm registered, for the next thing due.
 * The state lives in device-protected storage so alarms survive a reboot before the first unlock.
 */
object Engine {
    private const val TAG = "Calarm"
    private const val HORIZON = 14 * DAY
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val reader = Executors.newCachedThreadPool()
    private var flow: MutableStateFlow<AppState>? = null

    private fun file(ctx: Context) = AtomicFile(File(ctx.createDeviceProtectedStorageContext().filesDir, "state.json"))

    @Synchronized
    private fun mutable(ctx: Context): MutableStateFlow<AppState> = flow ?: MutableStateFlow(
        file(ctx).takeIf { it.baseFile.exists() }?.let { f ->
            runCatching { json.decodeFromString<AppState>(f.readFully().decodeToString()) }
                .onFailure { Log.e(TAG, "state unreadable, starting fresh", it) }.getOrNull()
        } ?: AppState()
    ).also { flow = it }

    fun state(ctx: Context): StateFlow<AppState> = mutable(ctx)

    private fun save(ctx: Context, unsafe: AppState) {
        val state = Planner.hideDetails(unsafe)
        val holder = mutable(ctx)
        if (holder.value == state) return
        val f = file(ctx)
        val out = f.startWrite()
        try {
            out.write(json.encodeToString(state).encodeToByteArray())
            f.finishWrite(out)
        } catch (e: Exception) {
            f.failWrite(out)
            Log.e(TAG, "saving state failed", e)
        }
        holder.value = state
    }

    /** Applies a user change, then brings plan and system alarm in line with it. Call off the main thread. */
    @Synchronized
    fun update(ctx: Context, change: (AppState) -> AppState) {
        save(ctx, change(mutable(ctx).value))
        reconcile(ctx)
    }

    /** Re-reads the calendar. If that is impossible right now, the last known plan stays in force. */
    @Synchronized
    fun reconcile(ctx: Context) {
        val now = System.currentTimeMillis()
        val from = now - DAY
        val settings = mutable(ctx).value.settings
        // Never let a hanging calendar provider hold up an alarm.
        val events = runCatching {
            reader.submit<List<Event>?> { CalendarSource.events(ctx, from, now + HORIZON, settings) }.get(4, TimeUnit.SECONDS)
        }.onFailure { Log.e(TAG, "reading calendar failed", it) }.getOrNull()
        if (events != null) save(ctx, Planner.reconcile(mutable(ctx).value, events, now, from))
        apply(ctx)
        ensureJobs(ctx)
    }

    /** Called when the system alarm goes off. Returns whether something should be ringing. */
    @Synchronized
    fun fire(ctx: Context): Boolean {
        reconcile(ctx)
        save(ctx, Planner.fire(mutable(ctx).value, System.currentTimeMillis()))
        apply(ctx)
        return mutable(ctx).value.ringing.isNotEmpty()
    }

    @Synchronized
    fun snooze(ctx: Context, auto: Boolean = false) {
        save(ctx, Planner.snooze(mutable(ctx).value, System.currentTimeMillis(), auto))
        apply(ctx)
    }

    /** Dismisses what is ringing, or everything that is snoozed. */
    @Synchronized
    fun dismiss(ctx: Context, snoozed: Boolean = false) {
        val s = mutable(ctx).value
        save(ctx, s.copy(active = s.active.filter { it.ringing == snoozed }))
        apply(ctx)
    }

    @Synchronized
    fun scheduleTest(ctx: Context) {
        val now = System.currentTimeMillis()
        val lead = mutable(ctx).value.settings.leadMin
        val begin = now + 5000 + lead * MINUTE
        val test = Planned(TEST_KEY, TEST_KEY, Kind.MAIN, now + 5000, begin, begin + 30 * MINUTE, ctx.getString(R.string.test_alarm))
        save(ctx, mutable(ctx).value.let { s -> s.copy(planned = s.planned.filter { it.key != TEST_KEY } + test) })
        apply(ctx)
    }

    private fun apply(ctx: Context) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val state = mutable(ctx).value
        val now = System.currentTimeMillis()

        fun intent(code: Int) = PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, AlarmReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val next = Planner.nextWake(state)
        if (next == null) am.cancel(intent(0)) else {
            val show = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(maxOf(next, now + 200), show), intent(0))
        }
        // While ringing, check every minute that the ringing service is still alive.
        if (state.ringing.isEmpty()) am.cancel(intent(1))
        else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + MINUTE, intent(1))

        Notifications.updateSnoozed(ctx, state)
    }

    private const val JOB_CHANGE = 1
    private const val JOB_PERIODIC = 2

    /** Watches the calendar for changes, plus a regular refresh because the plan only covers [HORIZON]. */
    fun ensureJobs(ctx: Context, renewWatch: Boolean = false) {
        if (!ctx.getSystemService(UserManager::class.java).isUserUnlocked) return
        val js = ctx.getSystemService(JobScheduler::class.java)
        val service = ComponentName(ctx, SyncJob::class.java)
        if (renewWatch || js.getPendingJob(JOB_CHANGE) == null) js.schedule(
            JobInfo.Builder(JOB_CHANGE, service)
                .addTriggerContentUri(
                    JobInfo.TriggerContentUri(CalendarContract.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS)
                )
                .setTriggerContentUpdateDelay(1000).setTriggerContentMaxDelay(10_000).build()
        )
        if (js.getPendingJob(JOB_PERIODIC) == null) js.schedule(
            JobInfo.Builder(JOB_PERIODIC, service).setPeriodic(6 * 60 * MINUTE).setPersisted(true).build()
        )
    }

    fun isWatchJob(id: Int) = id == JOB_CHANGE
}
