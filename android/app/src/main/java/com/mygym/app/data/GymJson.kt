package com.mygym.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** JSON (de)serialisation for storage and for the export/import feature. */
object GymJson {
    private fun JSONObject.str(key: String): String =
        if (!has(key) || isNull(key)) "" else get(key).toString()

    // ---- exercises & days ----

    private fun exerciseToJson(e: Exercise) = JSONObject().apply {
        put("id", e.id)
        put("name", e.name)
        put("sets", e.sets)
        put("reps", e.reps)
        put("rir", e.rir)
        put("rest", e.rest)
        put("weightKg", e.weightKg ?: JSONObject.NULL)
        put("weightMode", e.weightMode.key)
        put("notes", e.notes)
    }

    fun daysToJson(days: List<WorkoutDay>): JSONArray = JSONArray().also { arr ->
        days.forEach { d ->
            arr.put(JSONObject().apply {
                put("id", d.id)
                put("name", d.name)
                put("type", d.type.key)
                put("exercises", JSONArray().also { ea -> d.exercises.forEach { ea.put(exerciseToJson(it)) } })
            })
        }
    }

    private fun daysFromJson(arr: JSONArray): List<WorkoutDay> = (0 until arr.length()).map { i ->
        val d = arr.getJSONObject(i)
        val ea = d.getJSONArray("exercises")
        WorkoutDay(
            id = d.getString("id"),
            name = d.getString("name").replace(" · ", " - "),
            type = Category.fromKey(d.str("type")),
            exercises = (0 until ea.length()).map { j ->
                val e = ea.getJSONObject(j)
                Exercise(
                    id = e.getString("id"),
                    name = e.getString("name"),
                    sets = e.optInt("sets", 1),
                    reps = e.str("reps"),
                    rir = e.str("rir"),
                    rest = e.str("rest"),
                    weightKg = if (e.has("weightKg") && !e.isNull("weightKg")) e.getDouble("weightKg") else null,
                    weightMode = WeightMode.fromKey(e.str("weightMode")),
                    notes = e.str("notes"),
                )
            },
        )
    }

    // ---- log & checks ----

    fun logToJson(log: Map<String, List<LogEntry>>): JSONObject = JSONObject().also { o ->
        log.forEach { (key, list) ->
            o.put(key, JSONArray().also { arr ->
                list.forEach { e ->
                    arr.put(JSONObject().apply {
                        put("id", e.id)
                        put("type", e.type.key)
                        put("name", e.name)
                        e.min?.let { put("min", it) }
                        if (e.note.isNotBlank()) put("note", e.note)
                        if (e.auto) {
                            put("auto", true)
                            put("dayId", e.dayId ?: "")
                            put("done", e.done)
                            put("total", e.total)
                        }
                    })
                }
            })
        }
    }

    fun logFromJson(o: JSONObject): Map<String, List<LogEntry>> {
        val out = LinkedHashMap<String, List<LogEntry>>()
        for (key in o.keys()) {
            val arr = o.optJSONArray(key) ?: continue
            val list = (0 until arr.length()).mapNotNull { i ->
                val e = arr.optJSONObject(i) ?: return@mapNotNull null
                LogEntry(
                    id = e.str("id").ifBlank { newId() },
                    type = Category.fromKey(e.str("type")),
                    name = e.str("name").ifBlank { "Actividad" },
                    min = if (e.has("min") && !e.isNull("min")) e.optInt("min").takeIf { it > 0 } else null,
                    note = e.str("note"),
                    auto = e.optBoolean("auto", false),
                    dayId = e.str("dayId").ifBlank { null },
                    done = e.optInt("done", 0),
                    total = e.optInt("total", 0),
                )
            }
            if (list.isNotEmpty()) out[key] = list
        }
        return out
    }

    fun checksToJson(checks: Map<String, Set<String>>): JSONObject = JSONObject().also { o ->
        checks.forEach { (k, ids) -> o.put(k, JSONArray(ids.toList())) }
    }

    fun checksFromJson(o: JSONObject): Map<String, Set<String>> {
        val out = LinkedHashMap<String, Set<String>>()
        for (key in o.keys()) {
            val arr = o.optJSONArray(key) ?: continue
            val ids = (0 until arr.length()).map { arr.getString(it) }.toSet()
            if (ids.isNotEmpty()) out[key] = ids
        }
        return out
    }

    // ---- whole state (storage) ----

    fun stateToJson(s: AppState): String = JSONObject().apply {
        put("plan", JSONObject().apply {
            put("currentIndex", s.plan.currentIndex)
            put("days", daysToJson(s.plan.days))
        })
        put("checks", checksToJson(s.checks))
        put("log", logToJson(s.log))
    }.toString()

    fun stateFromJson(text: String): AppState {
        val root = JSONObject(text)
        val plan = planFromJson(root.getJSONObject("plan"))
        return AppState(
            plan = plan,
            checks = root.optJSONObject("checks")?.let { checksFromJson(it) }.orEmpty(),
            log = root.optJSONObject("log")?.let { logFromJson(it) }.orEmpty(),
        )
    }

    /** Also reads the old v1 file (a bare plan without types). */
    fun planFromJson(o: JSONObject): Plan =
        Plan(days = daysFromJson(o.getJSONArray("days")), currentIndex = o.optInt("currentIndex", 0))

    // ---- export / import of the training plan ----

    const val AI_PROMPT = "Eres mi entrenador. Te paso mi plan de entreno en JSON (app MyGym). " +
        "Modifícalo según lo que te pida y devuélveme ÚNICAMENTE el JSON completo y válido, sin texto adicional ni bloques de código.\n" +
        "\n" +
        "Reglas del formato:\n" +
        "- Conserva el \"id\" de los días y ejercicios que ya existen. A los nuevos ponles un id único y corto (por ejemplo \"n1\", \"n2\").\n" +
        "- Cada día tiene un \"type\" que indica cómo se registra en el calendario: \"strength\" (fuerza), \"cardio\", \"hiit\" o \"activity\" (actividad). Si no lo cambio, déjalo igual.\n" +
        "- \"sets\" es un número entero mayor o igual que 1.\n" +
        "- \"reps\", \"rir\", \"rest\" y \"notes\" son texto (por ejemplo \"8-10\", \"2\", \"90 s\").\n" +
        "- \"weightKg\" es un número en kg o null si no lleva peso.\n" +
        "- \"weightMode\" solo puede ser \"total\", \"side\" (por lado) o \"dumbbell\" (por mancuerna).\n" +
        "- No cambies la estructura ni añadas campos nuevos.\n" +
        "\n" +
        "Cambios que quiero:\n" +
        "<escribe aquí lo que quieres cambiar>\n" +
        "\n" +
        "Mi plan actual:"

    fun buildExport(state: AppState, withHistory: Boolean): String {
        val o = JSONObject().apply {
            put("app", "MyGym")
            put("version", 2)
            put("exportedAt", Instant.now().toString())
            put("plan", JSONObject().put("days", daysToJson(state.plan.days)))
            if (withHistory) {
                put("history", JSONObject().apply {
                    put("log", logToJson(state.log))
                    put("checks", checksToJson(state.checks))
                })
            }
        }
        // Android's org.json escapes "/" as "\/"; undo it so the text reads well for an AI.
        return o.toString(2).replace("\\/", "/")
    }

    sealed interface ImportResult {
        data object Empty : ImportResult
        data class Error(val message: String) : ImportResult
        data class Ok(
            val days: List<WorkoutDay>,
            val exerciseCount: Int,
            val history: Pair<Map<String, List<LogEntry>>, Map<String, Set<String>>>?,
        ) : ImportResult
    }

    fun parseImport(raw: String): ImportResult {
        var text = raw.trim()
        if (text.isEmpty()) return ImportResult.Empty
        text = text.replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "").replace(Regex("```\\s*$"), "")
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return ImportResult.Error("JSON no válido: ${e.message}")
        }
        val daysArr = (root.optJSONObject("plan") ?: root).optJSONArray("days")
        if (daysArr == null || daysArr.length() == 0) return ImportResult.Error("Falta la lista \"plan.days\" o está vacía.")

        val seen = HashSet<String>()
        val days = ArrayList<WorkoutDay>()
        var total = 0
        for (i in 0 until daysArr.length()) {
            val d = daysArr.optJSONObject(i)
            val dayName = d?.str("name")?.trim().orEmpty()
            if (d == null || dayName.isEmpty()) return ImportResult.Error("Día ${i + 1}: falta \"name\".")
            val exArr = d.optJSONArray("exercises") ?: return ImportResult.Error("Día \"$dayName\": falta la lista \"exercises\".")
            val exercises = ArrayList<Exercise>()
            for (j in 0 until exArr.length()) {
                val e = exArr.optJSONObject(j)
                val name = e?.str("name")?.trim().orEmpty()
                if (e == null || name.isEmpty()) return ImportResult.Error("Día \"$dayName\", ejercicio ${j + 1}: falta \"name\".")
                val weight: Double? = if (!e.has("weightKg") || e.isNull("weightKg") || e.str("weightKg").isBlank()) null
                else e.str("weightKg").replace(',', '.').toDoubleOrNull()
                    ?: return ImportResult.Error("\"$name\": \"weightKg\" debe ser un número o null.")
                var id = e.str("id")
                if (id.isBlank() || !seen.add(id)) { id = newId(); seen.add(id) }
                exercises += Exercise(
                    id = id, name = name,
                    sets = (e.str("sets").toDoubleOrNull()?.toInt() ?: 1).coerceAtLeast(1),
                    reps = e.str("reps"), rir = e.str("rir"), rest = e.str("rest"),
                    weightKg = weight, weightMode = WeightMode.fromKey(e.str("weightMode")), notes = e.str("notes"),
                )
            }
            total += exercises.size
            days += WorkoutDay(
                id = d.str("id").ifBlank { newId() }, name = dayName,
                type = Category.fromKey(d.str("type")), exercises = exercises,
            )
        }
        val h = root.optJSONObject("history")
        val history = h?.optJSONObject("log")?.let { lg ->
            logFromJson(lg) to (h.optJSONObject("checks")?.let { checksFromJson(it) } ?: emptyMap())
        }
        return ImportResult.Ok(days, total, history)
    }

    fun applyImport(state: AppState, r: ImportResult.Ok, append: Boolean): AppState {
        val next = if (append) {
            val used = state.plan.days.flatMap { d -> listOf(d.id) + d.exercises.map { it.id } }.toHashSet()
            val fixed = r.days.map { d ->
                d.copy(
                    id = if (d.id in used) newId() else d.id,
                    exercises = d.exercises.map { e -> if (e.id in used) e.copy(id = newId()) else e },
                )
            }
            state.copy(plan = Plan(state.plan.days + fixed, state.plan.days.size))
        } else {
            state.copy(
                plan = Plan(r.days, 0),
                log = r.history?.first ?: state.log,
                checks = r.history?.second ?: state.checks,
            )
        }
        return next.syncAuto(todayKey())
    }
}
