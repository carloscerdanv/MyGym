package com.mygym.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.io.File

/** Local JSON persistence shared by the app, the widgets and the notification. */
object GymStore {
    private const val FILE = "state.json"
    private const val OLD_FILE = "plan.json" // v1: plan only

    private val _state = MutableStateFlow<AppState?>(null)
    val state: StateFlow<AppState?> = _state

    @Synchronized
    fun get(context: Context): AppState {
        _state.value?.let { return it }
        val dir = context.applicationContext.filesDir
        val file = File(dir, FILE)
        val old = File(dir, OLD_FILE)
        val loaded: AppState? = runCatching {
            when {
                file.exists() -> GymJson.stateFromJson(file.readText())
                old.exists() -> AppState(GymJson.planFromJson(JSONObject(old.readText())))
                else -> null
            }
        }.getOrNull()?.takeIf { it.plan.days.isNotEmpty() }
        val result = (loaded ?: AppState(DefaultPlan.create())).syncAuto(todayKey())
        if (loaded == null || !file.exists()) write(context, result)
        _state.value = result
        return result
    }

    @Synchronized
    fun update(context: Context, transform: (AppState) -> AppState): AppState {
        val next = transform(get(context))
        write(context, next)
        _state.value = next
        return next
    }

    private fun write(context: Context, state: AppState) {
        val file = File(context.applicationContext.filesDir, FILE)
        val tmp = File(file.parentFile, "$FILE.tmp")
        tmp.writeText(GymJson.stateToJson(state))
        if (!tmp.renameTo(file)) file.writeText(tmp.readText())
    }
}
