package com.mygym.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class Vibe(val key: String, val label: String) {
    NONE("none", "Ninguna"), SHORT("short", "Corta"), LONG("long", "Larga");

    companion object {
        fun fromKey(key: String?): Vibe = entries.firstOrNull { it.key == key } ?: SHORT
    }
}

data class Prefs(
    val notification: Boolean = false,
    val timers: List<Int> = Settings.DEFAULT_TIMERS,
    val sound: Boolean = true,
    val vibe: Vibe = Vibe.SHORT,
)

/** User settings: lock-screen notification (off by default) and rest-timer options. */
object Settings {
    val DEFAULT_TIMERS = listOf(30, 45, 60, 90)
    const val MIN_TIMER = 5
    const val MAX_TIMER = 3600

    private const val PREFS = "settings"
    private const val KEY_NOTIFICATION = "notification_enabled"
    private const val KEY_TIMERS = "timers"
    private const val KEY_SOUND = "timer_sound"
    private const val KEY_VIBE = "timer_vibe"

    private val _prefs = MutableStateFlow<Prefs?>(null)

    fun flow(context: Context): StateFlow<Prefs?> {
        get(context)
        return _prefs
    }

    @Synchronized
    fun get(context: Context): Prefs {
        _prefs.value?.let { return it }
        val sp = prefs(context)
        val timers = sp.getString(KEY_TIMERS, null)
            ?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 4 } ?: DEFAULT_TIMERS
        val loaded = Prefs(
            notification = sp.getBoolean(KEY_NOTIFICATION, false),
            timers = timers.map { it.coerceIn(MIN_TIMER, MAX_TIMER) },
            sound = sp.getBoolean(KEY_SOUND, true),
            vibe = Vibe.fromKey(sp.getString(KEY_VIBE, null)),
        )
        _prefs.value = loaded
        return loaded
    }

    @Synchronized
    fun update(context: Context, transform: (Prefs) -> Prefs): Prefs {
        val next = transform(get(context))
        prefs(context).edit()
            .putBoolean(KEY_NOTIFICATION, next.notification)
            .putString(KEY_TIMERS, next.timers.joinToString(","))
            .putBoolean(KEY_SOUND, next.sound)
            .putString(KEY_VIBE, next.vibe.key)
            .apply()
        _prefs.value = next
        return next
    }

    fun notificationEnabled(context: Context): Boolean = get(context).notification

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
