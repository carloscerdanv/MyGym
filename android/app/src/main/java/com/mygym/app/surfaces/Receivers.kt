package com.mygym.app.surfaces

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mygym.app.data.GymStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Handles the Prev/Next buttons of the notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                when (intent.action) {
                    NotificationHelper.ACTION_PREV -> GymStore.update(app) { it.withPlan { p -> p.shiftDay(-1) } }
                    NotificationHelper.ACTION_NEXT -> GymStore.update(app) { it.withPlan { p -> p.shiftDay(1) } }
                }
                Surfaces.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Re-posts the notification and refreshes the widgets after reboot, app update or date change. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // Re-sync today's auto entries (the day may have changed) and refresh.
                GymStore.update(app) { it.syncAuto(com.mygym.app.data.todayKey()) }
                Surfaces.refresh(app)
            } finally {
                pending.finish()
            }
        }
    }
}
