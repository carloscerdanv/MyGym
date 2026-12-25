package com.mygym.app.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartService
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mygym.app.data.Settings
import com.mygym.app.surfaces.TimerService
import com.mygym.app.ui.Palette

/** Four rest-timer buttons. Tapping one starts the countdown notification. */
class TimerWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = Settings.get(context)
        val flow = Settings.flow(context)
        provideContent {
            val prefs by flow.collectAsState()
            TimerContent((prefs ?: initial).timers)
        }
    }
}

class TimerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TimerWidget()
}

private fun label(s: Int): String = when {
    s <= 120 -> "$s s"
    s % 60 == 0 -> "${s / 60} min"
    else -> "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}

@androidx.compose.runtime.Composable
private fun TimerContent(timers: List<Int>) {
    val context = LocalContext.current
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ColorProvider(Palette.Card))
            .cornerRadius(24.dp)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(modifier = GlanceModifier.fillMaxSize()) {
            timers.forEachIndexed { i, sec ->
                if (i > 0) Spacer(GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .defaultWeight()
                        .fillMaxHeight()
                        .cornerRadius(14.dp)
                        .background(ColorProvider(Palette.Button))
                        .clickable(actionStartService(TimerService.startIntent(context, sec), isForegroundService = true)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(sec),
                        maxLines = 1,
                        style = TextStyle(color = ColorProvider(Palette.TextMain), fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}
