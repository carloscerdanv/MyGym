package com.mygym.app.surfaces

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.glance.appwidget.updateAll
import com.mygym.app.MainActivity
import com.mygym.app.R
import com.mygym.app.data.AppState
import com.mygym.app.data.GymStore
import com.mygym.app.data.Settings
import com.mygym.app.data.todayKey
import com.mygym.app.widget.TimerWidget
import com.mygym.app.widget.TodayWorkoutWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Keeps the widgets and the (optional) notification in sync with the stored state. */
object Surfaces {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Applies [transform] to the stored state and refreshes every surface. */
    fun mutate(context: Context, transform: (AppState) -> AppState) {
        val app = context.applicationContext
        scope.launch {
            GymStore.update(app, transform)
            refresh(app)
        }
    }

    fun refreshAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { refresh(app) }
    }

    suspend fun refresh(context: Context) {
        val app = context.applicationContext
        TodayWorkoutWidget().updateAll(app)
        TimerWidget().updateAll(app)
        NotificationHelper.post(app)
    }
}

fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

/** The optional "today's workout" notification with Prev/Next buttons. */
object NotificationHelper {
    private const val CHANNEL_ID = "workout_today"
    private const val NOTIFICATION_ID = 1

    const val ACTION_PREV = "com.mygym.app.PREV"
    const val ACTION_NEXT = "com.mygym.app.NEXT"

    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    @android.annotation.SuppressLint("MissingPermission") // checked via hasNotificationPermission below
    fun post(context: Context) {
        if (!Settings.notificationEnabled(context)) {
            cancel(context)
            return
        }
        if (!hasNotificationPermission(context)) return

        ensureChannel(context)

        val state = GymStore.get(context)
        val plan = state.plan
        val day = plan.currentDay
        val checked = state.checkedOn(todayKey())
        val done = day.exercises.count { it.id in checked }
        val body = day.exercises.joinToString("\n") { e ->
            "${if (e.id in checked) "✓" else "•"} ${e.name} · ${e.summary()}"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_dumbbell)
            .setContentTitle("${day.name} (${plan.safeIndex + 1}/${plan.days.size})")
            .setContentText("$done/${day.exercises.size} hechos hoy")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "‹ Anterior", broadcast(context, ACTION_PREV))
            .addAction(0, "Siguiente ›", broadcast(context, ACTION_NEXT))
            .build()

        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID, "Entreno de hoy", NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Muestra el cuadro de entreno del día en la pantalla de bloqueo"
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(),
        Intent(context, NotificationActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
