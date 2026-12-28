package de.maboehm.calarm

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings.System as SystemSettings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Makes the noise. Runs exactly as long as the state says something is ringing. */
class RingService : Service() {
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var startId = 0
    private var player: MediaPlayer? = null
    private var tone: ToneGenerator? = null
    private var lock: PowerManager.WakeLock? = null
    private var timeout: Job? = null
    private var timeoutFor: Set<String> = emptySet()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        this.startId = startId
        val state = Engine.state(this).value
        startForeground(
            Notifications.RING_ID, Notifications.ringing(this, state), ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
        )
        if (lock == null) start()
        return START_STICKY
    }

    private fun start() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        timeoutFor = emptySet()
        lock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "calarm:ring").apply { acquire() }
        scope.launch {
            Engine.state(this@RingService).collect { state ->
                if (state.ringing.isEmpty()) return@collect finish()
                if (player == null && tone == null) {
                    startNoise(state.settings)
                    showOverLockScreen()
                }
                startForeground(
                    Notifications.RING_ID, Notifications.ringing(this@RingService, state),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED,
                )
                // Restart the countdown when another alarm joins in.
                val keys = state.ringing.map { it.alarm.key + it.nextRing }.toSet()
                if (keys != timeoutFor) {
                    timeoutFor = keys
                    timeout?.cancel()
                    timeout = scope.launch {
                        delay(state.settings.ringMinutes * MINUTE)
                        launch(Dispatchers.IO) { Engine.snooze(applicationContext, auto = true) }
                    }
                }
            }
        }
    }

    /**
     * Normally the notification opens the alarm screen. Some phones keep withdrawing the permission for that,
     * so with "display over other apps" we open it ourselves. A phone in use only gets the banner either way.
     */
    private fun showOverLockScreen() {
        if (getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) return
        if (!android.provider.Settings.canDrawOverlays(this)) return
        val inUse = getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (!inUse) startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun startNoise(settings: Settings) {
        val chosen = settings.soundUri?.let(Uri::parse)
        for (uri in listOfNotNull(chosen, SystemSettings.DEFAULT_ALARM_ALERT_URI)) {
            player = createPlayer(uri, if (settings.fadeIn) 0.05f else 1f)
            if (player != null) break
        }
        if (player == null) scope.launch {
            // No playable sound at all (e.g. deleted file): beep.
            tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull()
            while (isActive) {
                tone?.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 800)
                delay(1500)
            }
        }
        if (settings.fadeIn) scope.launch {
            for (step in 1..30) {
                delay(1000)
                val v = step / 30f
                player?.setVolume(v * v, v * v)
            }
        }
        if (settings.vibrate) getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 600, 600), 0),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM),
        )
    }

    private fun createPlayer(uri: Uri, volume: Float): MediaPlayer? {
        val p = MediaPlayer()
        return try {
            p.setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
            )
            p.setDataSource(this, uri)
            p.isLooping = true
            p.setVolume(volume, volume)
            p.prepare()
            p.start()
            p
        } catch (e: Exception) {
            Log.w("Calarm", "cannot play $uri", e)
            p.release()
            null
        }
    }

    private fun finish() {
        silence()
        stopForeground(STOP_FOREGROUND_REMOVE)
        // Does nothing if another alarm asked for the service in the meantime.
        stopSelf(startId)
    }

    private fun silence() {
        scope.cancel()
        player?.release()
        player = null
        tone?.release()
        tone = null
        getSystemService(VibratorManager::class.java).defaultVibrator.cancel()
        lock?.takeIf { it.isHeld }?.release()
        lock = null
    }

    override fun onDestroy() {
        silence()
        super.onDestroy()
    }
}
