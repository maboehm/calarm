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
        nm.createNotificationChannels(
            listOf(
                // Silent channel: the ringing service plays the sound itself, on the alarm volume.
                NotificationChannel(RING_CHANNEL, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                },
                NotificationChannel(SNOOZED_CHANNEL, "Snoozed alarms", NotificationManager.IMPORTANCE_LOW),
            )
        )
        return nm
    }

    private fun action(ctx: Context, name: String) = PendingIntent.getBroadcast(
        ctx, 0, Intent(ctx, ActionReceiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE,
    )

    fun ringing(ctx: Context, state: AppState): Notification {
        manager(ctx)
        val now = System.currentTimeMillis()
        val open = PendingIntent.getActivity(
            ctx, 1, Intent(ctx, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
        )
        val alarms = state.ringing.map { it.alarm }.sortedBy { it.begin }
        return Notification.Builder(ctx, RING_CHANNEL)
            .setSmallIcon(R.drawable.ic_alarm)
            .setContentTitle(alarms.joinToString(", ") { it.title }.ifEmpty { "Alarm" })
            .setContentText(alarms.firstOrNull()?.let { "${startsIn(it.begin, now)}. Tap to dismiss" })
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
                    null, "Snooze ${duration(Planner.snoozeMillis(state, now))}", action(ctx, ActionReceiver.SNOOZE),
                ).build()
            )
            .build()
    }

    fun updateSnoozed(ctx: Context, state: AppState) {
        val nm = manager(ctx)
        val snoozed = state.active.filter { !it.ringing }
        if (snoozed.isEmpty()) return nm.cancel(SNOOZED_ID)
        nm.notify(
            SNOOZED_ID,
            Notification.Builder(ctx, SNOOZED_CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(snoozed.joinToString(", ") { it.alarm.title })
                .setContentText("Snoozed until ${clock(ctx, snoozed.minOf { it.nextRing }, seconds = true)}")
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, "Dismiss", action(ctx, ActionReceiver.DISMISS_SNOOZED)).build())
                .build(),
        )
    }
}
