package com.mygym.app

import android.Manifest
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.mygym.app.data.Backup
import com.mygym.app.data.CloudBackup
import com.mygym.app.data.GymStore
import com.mygym.app.surfaces.Surfaces
import com.mygym.app.surfaces.hasNotificationPermission
import com.mygym.app.ui.GymApp
import com.mygym.app.ui.GymTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        GymStore.get(this)

        // Without this permission the countdown, its "Parar" button and the Now Bar stay hidden.
        if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission(this)) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }

        lifecycleScope.launch { Surfaces.refresh(applicationContext) }

        Backup.schedule(applicationContext)

        setContent { GymTheme { GymApp() } }
    }

    override fun onStart() {
        super.onStart()
        // Some phones delay background work: if the daily copy is overdue, make it now.
        lifecycleScope.launch {
            Backup.runIfDue(applicationContext)
            CloudBackup.runIfDue(applicationContext)
        }
    }
}
