package com.mygym.app.surfaces

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.os.VibrationAttributes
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
        if (vibe != Vibe.NONE) vibrate(app, vibe == Vibe.LONG)
        if (sound) {
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, 100) }.getOrNull()
            if (tone != null) {
                repeat(3) {
                    tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400)
                    delay(600)
                }
                tone.release()
            }
        } else if (vibe == Vibe.LONG) {
            delay(1000)
        }
    }

    private fun vibrate(context: Context, long: Boolean) {
        val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        val pattern = if (long) longArrayOf(0, 600, 200, 600, 200, 600) else longArrayOf(0, 300, 150, 300)
        val effect = VibrationEffect.createWaveform(pattern, -1)
        // Declared as an alarm: Android drops untagged vibrations from background apps.
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator?.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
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
    private var ticker: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopTimer()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_DONE) {
            // The alarm may arrive after the process was killed, so re-enter the foreground first.
            goForeground(runningNotification(0, System.currentTimeMillis()))
            job?.cancel()
            job = scope.launch { finish() }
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
        goForeground(notification)

        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mygym:timer")
            .apply { acquire(sec * 1000L + 10_000L) }

        // Re-post once per second so the remaining time can be the notification's title.
        val endElapsed = SystemClock.elapsedRealtime() + sec * 1000L
        ticker?.cancel()
        ticker = scope.launch {
            val nm = getSystemService(NotificationManager::class.java)
            while (true) {
                val leftMs = endElapsed - SystemClock.elapsedRealtime()
                if (leftMs <= 0) break
                nm.notify(NOTIFICATION_ID, runningNotification(sec, endWall, (leftMs / 1000).toInt()))
                // Round down like Android's own countdown, and wake just after each second changes.
                delay(leftMs % 1000 + 1)
            }
        }

        // An exact alarm fires on time even if the phone dozes; a coroutine delay can drift.
        val alarms = getSystemService(AlarmManager::class.java)
        if (Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + sec * 1000L,
                doneIntent(),
            )
        } else {
            job = scope.launch {
                delay(sec * 1000L)
                finish()
            }
        }
    }

    private fun goForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    private fun doneIntent(): PendingIntent {
        val intent = Intent(this, TimerService::class.java).setAction(ACTION_DONE)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        return if (Build.VERSION.SDK_INT >= 26) {
            PendingIntent.getForegroundService(this, 2, intent, flags)
        } else {
            PendingIntent.getService(this, 2, intent, flags)
        }
    }

    private suspend fun finish() {
        ticker?.cancel()
        val prefs = Settings.get(this)
        // Replace the countdown by a dismissable "done" notification, then play the alert.
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, doneNotification())
        // Alert while still in the foreground; only then detach the notification.
        Alerts.fire(this, prefs.sound, prefs.vibe)
        stopForeground(STOP_FOREGROUND_DETACH)
        releaseLock()
        stopSelf()
    }

    private fun stopTimer() {
        job?.cancel()
        ticker?.cancel()
        getSystemService(AlarmManager::class.java).cancel(doneIntent())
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

    private fun runningNotification(sec: Int, endWall: Long, left: Int = sec): Notification {
        val stop = PendingIntent.getService(
            this, 1, Intent(this, TimerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val clock = "%d:%02d".format(left / 60, left % 60)
        // Title = countdown (the big white number on the lock screen). The content text is what the
        // expanded notification shows; shortCriticalText stays unset because the Now Bar would show
        // it again as a grey line under the big title.
        val b = NotificationCompat.Builder(this, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_dumbbell)
            .setContentTitle(clock)
            .setContentText("Descanso de $sec s")
            .setShowWhen(false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(NotificationHelper.openAppIntent(this))
            .addAction(0, "■ Parar", stop)
        // Android 16 "Live Update" request (ignored by older versions).
        b.addExtras(android.os.Bundle().apply {
            putBoolean("android.requestPromotedOngoing", true)
        })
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
        private const val ACTION_DONE = "com.mygym.app.TIMER_DONE"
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
