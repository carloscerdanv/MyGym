package com.mygym.app.data

import java.time.LocalDate
import java.util.UUID
import kotlin.math.roundToInt

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(8)

/** Date key used everywhere (yyyy-MM-dd). */
fun todayKey(): String = LocalDate.now().toString()

/** Clarifies what the stored weight refers to. */
enum class WeightMode(val key: String, val chip: String, val caption: String, val suffix: String) {
    TOTAL("total", "Total", "peso total", ""),
    PER_SIDE("side", "Por lado", "por lado", "/lado"),
    PER_DUMBBELL("dumbbell", "Mancuerna", "por mancuerna", "/manc.");

    companion object {
        fun fromKey(key: String?): WeightMode = entries.firstOrNull { it.key == key } ?: TOTAL
    }
}

/** What a training day (or an extra activity) counts as in the calendar. */
enum class Category(val key: String, val label: String, val letter: String, val activities: List<String>) {
    STRENGTH("strength", "Fuerza", "F", listOf("Fuerza", "Calistenia")),
    CARDIO("cardio", "Cardio", "C", listOf("Correr", "Natación", "Remo", "Elíptica", "Cinta")),
    HIIT("hiit", "HIIT", "H", listOf("HIIT", "Tabata", "Circuito", "CrossFit")),
    ACTIVITY("activity", "Actividad", "A", listOf("Bici", "Esquí", "Paseo", "Senderismo", "Pádel", "Fútbol"));

    companion object {
        fun fromKey(key: String?): Category = entries.firstOrNull { it.key == key } ?: STRENGTH
    }
}

data class Exercise(
    val id: String = newId(),
    val name: String,
    val sets: Int,
    val reps: String,
    val rir: String = "",
    val rest: String = "",
    val weightKg: Double? = null,
    val weightMode: WeightMode = WeightMode.TOTAL,
    val notes: String = "",
) {
    /** Short one-line summary, e.g. "4x5 · 27.5 kg/lado". */
    fun summary(): String = buildString {
        append("${sets}x$reps")
        weightKg?.let { append(" · ${it.fmt()} kg${weightMode.suffix}") }
    }
}

data class WorkoutDay(
    val id: String = newId(),
    val name: String,
    val type: Category = Category.STRENGTH,
    val exercises: List<Exercise> = emptyList(),
)

data class Plan(
    val days: List<WorkoutDay>,
    val currentIndex: Int = 0,
) {
    val safeIndex: Int get() = currentIndex.coerceIn(0, days.lastIndex.coerceAtLeast(0))
    val currentDay: WorkoutDay get() = days[safeIndex]

    fun select(index: Int): Plan = copy(currentIndex = index.coerceIn(0, days.lastIndex))

    fun shiftDay(delta: Int): Plan =
        copy(currentIndex = Math.floorMod(safeIndex + delta, days.size))

    fun mapCurrentDay(t: (WorkoutDay) -> WorkoutDay): Plan =
        copy(days = days.mapIndexed { i, d -> if (i == safeIndex) t(d) else d })

    fun mapExercise(id: String, t: (Exercise) -> Exercise): Plan =
        copy(days = days.map { d ->
            d.copy(exercises = d.exercises.map { if (it.id == id) t(it) else it })
        })

    fun dayOfExercise(id: String): WorkoutDay? = days.firstOrNull { d -> d.exercises.any { it.id == id } }

    fun changeWeight(exerciseId: String, delta: Double): Plan =
        mapExercise(exerciseId) {
            val next = ((it.weightKg ?: 0.0) + delta).coerceAtLeast(0.0)
            it.copy(weightKg = (next * 10).roundToInt() / 10.0)
        }

    fun addExercise(ex: Exercise): Plan = mapCurrentDay { it.copy(exercises = it.exercises + ex) }

    fun removeExercise(id: String): Plan =
        mapCurrentDay { it.copy(exercises = it.exercises.filterNot { e -> e.id == id }) }

    fun addDay(name: String, type: Category): Plan {
        val updated = days + WorkoutDay(name = name, type = type)
        return copy(days = updated, currentIndex = updated.lastIndex)
    }

    fun updateCurrentDay(name: String, type: Category): Plan = mapCurrentDay { it.copy(name = name, type = type) }

    fun deleteCurrentDay(): Plan {
        if (days.size <= 1) return this
        val idx = safeIndex
        val updated = days.filterIndexed { i, _ -> i != idx }
        return copy(days = updated, currentIndex = idx.coerceAtMost(updated.lastIndex))
    }
}

/** One thing done on a given day. [auto] entries come from the per-exercise checks. */
data class LogEntry(
    val id: String = newId(),
    val type: Category,
    val name: String,
    val min: Int? = null,
    val note: String = "",
    val auto: Boolean = false,
    val dayId: String? = null,
    val done: Int = 0,
    val total: Int = 0,
)

/** Everything that is persisted: plan, per-day checks and the workout log. */
data class AppState(
    val plan: Plan,
    val checks: Map<String, Set<String>> = emptyMap(),
    val log: Map<String, List<LogEntry>> = emptyMap(),
) {
    fun checkedOn(key: String): Set<String> = checks[key].orEmpty()
    fun entriesOn(key: String): List<LogEntry> = log[key].orEmpty()
    fun categoriesOn(key: String): List<Category> {
        val present = entriesOn(key).map { it.type }.toSet()
        return Category.entries.filter { it in present }
    }

    fun toggleCheck(exerciseId: String, key: String = todayKey()): AppState {
        val cur = checkedOn(key)
        val next = if (exerciseId in cur) cur - exerciseId else cur + exerciseId
        val checks2 = if (next.isEmpty()) checks - key else checks + (key to next)
        return copy(checks = checks2).syncAuto(key)
    }

    fun withPlan(key: String = todayKey(), t: (Plan) -> Plan): AppState = copy(plan = t(plan)).syncAuto(key)

    /** Keeps one automatic log entry per training day with checks, typed after that day. */
    fun syncAuto(key: String): AppState {
        val groups = LinkedHashMap<String, Int>()
        for (id in checkedOn(key)) plan.dayOfExercise(id)?.let { groups[it.id] = (groups[it.id] ?: 0) + 1 }
        val list = entriesOn(key).filter { !it.auto || it.dayId in groups }.toMutableList()
        for ((dayId, n) in groups) {
            val day = plan.days.first { it.id == dayId }
            val i = list.indexOfFirst { it.auto && it.dayId == dayId }
            val base = if (i >= 0) list[i] else LogEntry(type = day.type, name = day.name)
            val entry = base.copy(type = day.type, name = day.name, auto = true, dayId = dayId, done = n, total = day.exercises.size)
            if (i >= 0) list[i] = entry else list.add(0, entry)
        }
        return copy(log = if (list.isEmpty()) log - key else log + (key to list))
    }

    fun upsertEntry(key: String, entry: LogEntry): AppState {
        val list = entriesOn(key).toMutableList()
        val i = list.indexOfFirst { it.id == entry.id }
        if (i >= 0) list[i] = entry else list.add(entry)
        return copy(log = log + (key to list))
    }

    fun removeEntry(key: String, id: String): AppState {
        val removed = entriesOn(key).firstOrNull { it.id == id } ?: return this
        val list = entriesOn(key).filter { it.id != id }
        var next = copy(log = if (list.isEmpty()) log - key else log + (key to list))
        if (removed.auto) {
            val kept = checkedOn(key).filter { plan.dayOfExercise(it)?.id != removed.dayId }.toSet()
            next = next.copy(checks = if (kept.isEmpty()) next.checks - key else next.checks + (key to kept))
        }
        return next
    }
}

fun Double.fmt(): String = if (this % 1.0 == 0.0) toInt().toString() else toString()
