package com.mygym.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.mygym.app.data.GymStore
import com.mygym.app.surfaces.Surfaces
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

        lifecycleScope.launch { Surfaces.refresh(applicationContext) }

        setContent { GymTheme { GymApp() } }
    }
}
