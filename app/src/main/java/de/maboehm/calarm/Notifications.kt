package de.maboehm.calarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notifications {
    const val RING_ID = 1
    private const val SNOOZED_ID = 2
    const val RING_CHANNEL = "ring"
    private const val SNOOZED_CHANNEL = "snoozed"

    private fun manager(ctx: Context): NotificationManager {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val res = ctx.resources
        nm.createNotificationChannels(
            listOf(
                // Silent channel: the ringing service plays the sound itself, on the alarm volume.
                NotificationChannel(RING_CHANNEL, res.getString(R.string.channel_ringing), NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(SNOOZED_CHANNEL, res.getString(R.string.channel_snoozed), NotificationManager.IMPORTANCE_LOW),
            )
        )
        return nm
    }

    private fun action(ctx: Context, name: String) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, ActionReceiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE,
    )

    fun ringing(ctx: Context, state: AppState): Notification {
        manager(ctx)
        val res = ctx.resources
        val now = System.currentTimeMillis()
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val alarms = state.ringing.map { it.alarm }.sortedBy { it.begin }
        return Notification.Builder(ctx, RING_CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(alarms.map { alarmTitle(res, it) }.distinct().joinToString(", ").ifEmpty { res.getString(R.string.alarm) })
            .setContentText(alarms.firstOrNull()?.let { res.getString(R.string.tap_to_open, startsIn(res, it.begin, now)) })
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            // Android lets people swipe this away, which would leave a ringing phone without controls.
            .setDeleteIntent(action(ctx, ActionReceiver.SHOW_AGAIN))
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(
                Notification.Action.Builder(
                    null, res.getString(R.string.snooze_for, duration(res, Planner.snoozeMillis(state, now))),
                    action(ctx, ActionReceiver.SNOOZE),
                ).build()
            )
            .build()
    }

    fun updateSnoozed(ctx: Context, state: AppState) {
        val nm = manager(ctx)
        val res = ctx.resources
        val snoozed = state.active.filter { !it.ringing }
        if (snoozed.isEmpty()) return nm.cancel(SNOOZED_ID)
        nm.notify(
            SNOOZED_ID,
            Notification.Builder(ctx, SNOOZED_CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(snoozed.map { alarmTitle(res, it.alarm) }.distinct().joinToString(", "))
                .setContentText(res.getString(R.string.snoozed_until, clock(ctx, snoozed.minOf { it.nextRing }, seconds = true)))
                .setOngoing(true)
                .addAction(
                    Notification.Action.Builder(null, res.getString(R.string.dismiss), action(ctx, ActionReceiver.DISMISS_SNOOZED)).build()
                )
                .build(),
        )
    }
}
