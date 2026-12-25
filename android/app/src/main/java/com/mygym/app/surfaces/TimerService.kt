package com.mygym.app.surfaces

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mygym.app.R
import com.mygym.app.data.Settings
import com.mygym.app.data.Vibe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Sound + vibration played when a rest timer ends (also used by "Probar aviso"). */
object Alerts {
    suspend fun fire(context: Context, sound: Boolean, vibe: Vibe) {
        val app = context.applicationContext
        if (vibe != Vibe.NONE) vibrate(app, if (vibe == Vibe.LONG) 1000L else 250L)
        if (sound) {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90) }.getOrNull()
            if (tone != null) {
                repeat(3) {
                    tone.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
                    delay(350)
                }
                tone.release()
            }
        } else if (vibe == Vibe.LONG) {
            delay(1000)
        }
    }

    private fun vibrate(context: Context, ms: Long) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }
}

/**
 * Rest timer. Runs as a foreground service so the countdown notification keeps ticking
 * on its own (chronometer) and the alert fires on time. On Android 16 the ongoing, chronometer
 * notification is requested as a "Live Update" (status-bar chip / Samsung Now Bar).
 */
class TimerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTimer()
            return START_NOT_STICKY
        }
        val sec = (intent?.getIntExtra(EXTRA_SEC, 60) ?: 60).coerceIn(Settings.MIN_TIMER, Settings.MAX_TIMER)
        startTimer(sec)
        return START_NOT_STICKY
    }

    private fun startTimer(sec: Int) {
        job?.cancel()
        ensureChannels(this)
        val endWall = System.currentTimeMillis() + sec * 1000L
        val notification = runningNotification(sec, endWall)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)

        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mygym:timer")
            .apply { acquire(sec * 1000L + 10_000L) }

        job = scope.launch {
            delay(sec * 1000L)
            finish()
        }
    }

    private suspend fun finish() {
        val prefs = Settings.get(this)
        // Replace the countdown by a dismissable "done" notification, then play the alert.
        stopForeground(STOP_FOREGROUND_DETACH)
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, doneNotification())
        Alerts.fire(this, prefs.sound, prefs.vibe)
        releaseLock()
        stopSelf()
    }

    private fun stopTimer() {
        job?.cancel()
        releaseLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        scope.cancel()
        releaseLock()
        super.onDestroy()
    }

    private fun runningNotification(sec: Int, endWall: Long): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_dumbbell)
            .setContentTitle("Descanso · $sec s")
            .setContentText("Cuenta atrás")
            .setWhen(endWall)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(NotificationHelper.openAppIntent(this))
            .addAction(0, "■ Parar", stop)
        // Android 16 "Live Update" request (ignored by older versions).
        b.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        return b.build()
    }

    private fun doneNotification(): Notification = NotificationCompat.Builder(this, CHANNEL_DONE)
        .setSmallIcon(R.drawable.ic_dumbbell)
        .setContentTitle("✓ ¡Descanso terminado!")
        .setContentText("A por la siguiente serie")
        .setAutoCancel(true)
        .setTimeoutAfter(8_000)
        .setCategory(NotificationCompat.CATEGORY_ALARM)
        .setPriority(NotificationCompat.PRIORITY_HIGH)
        .setSilent(true)
        .setContentIntent(NotificationHelper.openAppIntent(this))
        .build()

    companion object {
        const val ACTION_START = "com.mygym.app.TIMER_START"
        const val ACTION_STOP = "com.mygym.app.TIMER_STOP"
        const val EXTRA_SEC = "sec"
        private const val NOTIFICATION_ID = 2
        private const val CHANNEL_RUNNING = "rest_timer"
        private const val CHANNEL_DONE = "rest_timer_done"

        /** One distinct intent per duration, so every widget button gets its own PendingIntent. */
        fun startIntent(context: Context, sec: Int): Intent =
            Intent(context, TimerService::class.java)
                .setAction(ACTION_START)
                .setData(Uri.parse("mygym://timer/$sec"))
                .putExtra(EXTRA_SEC, sec)

        private fun ensureChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL_RUNNING) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_RUNNING, "Temporizador de descanso", NotificationManager.IMPORTANCE_LOW).apply {
                        description = "Cuenta atrás del descanso entre series"
                        setShowBadge(false)
                    },
                )
            }
            if (nm.getNotificationChannel(CHANNEL_DONE) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_DONE, "Aviso de descanso terminado", NotificationManager.IMPORTANCE_HIGH).apply {
                        description = "Aviso emergente cuando termina el descanso"
                        setSound(null, null)
                        enableVibration(false)
                        setShowBadge(false)
                    },
                )
            }
        }
    }
}
