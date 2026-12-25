package com.mygym.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mygym.app.MainActivity
import com.mygym.app.data.AppState
import com.mygym.app.data.GymStore
import com.mygym.app.data.todayKey
import com.mygym.app.surfaces.Surfaces
import com.mygym.app.ui.Palette

/** Today's workout: tap an exercise to tick it off; ‹ › change the day. */
class TodayWorkoutWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = GymStore.get(context)
        provideContent {
            // Collected inside the composition so a live Glance session recomposes on every change.
            val state by GymStore.state.collectAsState()
            WidgetContent(state ?: initial)
        }
    }
}

class TodayWorkoutWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWorkoutWidget()
}

private fun cp(c: Color) = ColorProvider(c)

private val ExerciseKey = ActionParameters.Key<String>("exercise")

private suspend fun shiftAndRefresh(context: Context, delta: Int) {
    val app = context.applicationContext
    GymStore.update(app) { it.withPlan { p -> p.shiftDay(delta) } }
    Surfaces.refresh(app)
}

class PrevDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        shiftAndRefresh(context, -1)
    }
}

class NextDayAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        shiftAndRefresh(context, 1)
    }
}

class ToggleCheckAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ExerciseKey] ?: return
        val app = context.applicationContext
        GymStore.update(app) { it.toggleCheck(id, todayKey()) }
        Surfaces.refresh(app)
    }
}

@androidx.compose.runtime.Composable
private fun WidgetContent(state: AppState) {
    val plan = state.plan
    val day = plan.currentDay
    val context = LocalContext.current
    val checked = state.checkedOn(todayKey())
    val done = day.exercises.count { it.id in checked }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(cp(Palette.Card))
            .cornerRadius(24.dp)
            .padding(8.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = GlanceModifier
                    .size(width = 48.dp, height = 44.dp)
                    .clickable(actionRunCallback<PrevDayAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Text("‹", style = TextStyle(color = cp(Palette.Accent), fontSize = 28.sp, fontWeight = FontWeight.Bold))
            }
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
            ) {
                Text(
                    text = day.name,
                    maxLines = 1,
                    style = TextStyle(color = cp(Palette.TextMain), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = GlanceModifier
                            .size(18.dp)
                            .cornerRadius(5.dp)
                            .background(cp(Palette.of(day.type))),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(day.type.letter, style = TextStyle(color = cp(Palette.OnCategory), fontSize = 11.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = "$done/${day.exercises.size} hechos · ${plan.safeIndex + 1}/${plan.days.size}",
                        maxLines = 1,
                        style = TextStyle(color = cp(Palette.TextDim), fontSize = 11.sp),
                    )
                }
            }
            Box(
                modifier = GlanceModifier
                    .size(width = 48.dp, height = 44.dp)
                    .clickable(actionRunCallback<NextDayAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Text("›", style = TextStyle(color = cp(Palette.Accent), fontSize = 28.sp, fontWeight = FontWeight.Bold))
            }
        }

        LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
            items(day.exercises, itemId = { it.id.hashCode().toLong() }) { ex ->
                val on = ex.id in checked
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                        .clickable(actionRunCallback<ToggleCheckAction>(actionParametersOf(ExerciseKey to ex.id))),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = GlanceModifier
                            .size(30.dp)
                            .cornerRadius(9.dp)
                            .background(cp(if (on) Palette.Accent else Palette.Button)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Text("✓", style = TextStyle(color = cp(Palette.TextMain), fontSize = 18.sp, fontWeight = FontWeight.Bold))
                    }
                    Spacer(GlanceModifier.width(10.dp))
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text(
                            text = ex.name,
                            maxLines = 1,
                            style = TextStyle(color = cp(Palette.TextMain), fontSize = 13.sp, fontWeight = FontWeight.Medium),
                        )
                        Text(
                            text = ex.summary(),
                            maxLines = 1,
                            style = TextStyle(color = cp(Palette.TextDim), fontSize = 11.sp),
                        )
                    }
                }
            }
        }
    }
}
