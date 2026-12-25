package com.mygym.app.data

import android.content.Context
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Cloud backups in the user's own Supabase project (table `mygym_backups`, see supabase/mygym_setup.sql).
 * One row per day with the same JSON as the file backups; the last [KEEP] days are kept.
 *
 * Talks to the Supabase REST/Auth APIs directly (no SDK). Only the project URL and the publishable
 * (anon) key are stored, plus the session of the signed-in user; row-level security restricts every
 * request to that user's own rows. Preferences live in "supabase_cfg", which the Auto Backup rules
 * do not include on purpose (a session must never travel to another phone).
 */
object CloudBackup {
    private const val PREFS = "supabase_cfg"
    private const val KEY_URL = "url"
    private const val KEY_KEY = "key"
    private const val KEY_ACCESS = "access_token"
    private const val KEY_REFRESH = "refresh_token"
    private const val KEY_EXPIRES = "expires_at"
    private const val KEY_USER = "user_id"
    private const val KEY_EMAIL = "email"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_ERROR = "last_error"

    private const val TABLE = "/rest/v1/mygym_backups"
    const val KEEP = 7
    private val DUE_AFTER_MS = TimeUnit.HOURS.toMillis(20)
    private val URL_RE = Regex("""^https://[a-z0-9-]+\.supabase\.co/?$""", RegexOption.IGNORE_CASE)

    data class Status(
        val url: String = "",
        val key: String = "",
        val email: String? = null,
        val lastOk: Long = 0L,
        val lastError: String? = null,
    ) {
        /** Project URL and publishable key saved: only then can the user sign in. */
        val hasConfig: Boolean get() = url.isNotBlank() && key.isNotBlank()

        /** True while a user is signed in: only then do backups run. */
        val configured: Boolean get() = email != null
    }

    sealed interface Outcome {
        data class Ok(val info: String) : Outcome
        data class Failed(val message: String) : Outcome
        data object Skipped : Outcome
    }

    private class ApiException(message: String, val code: Int) : Exception(message)

    private val mutex = Mutex()
    private val _status = MutableStateFlow<Status?>(null)

    fun status(context: Context): StateFlow<Status?> {
        if (_status.value == null) _status.value = load(context.applicationContext)
        return _status
    }

    fun isConfigured(context: Context): Boolean = load(context.applicationContext).configured

    // ------------------------------------------------------------------ account

    /** Validates and saves the project URL and publishable key. Returns an error message, or null when saved. */
    fun saveConfig(context: Context, url: String, key: String): String? {
        val app = context.applicationContext
        val cleanUrl = url.trim()
        val cleanKey = key.trim()
        if (!URL_RE.matches(cleanUrl)) return "La URL debe ser como https://xxxx.supabase.co"
        if (cleanKey.isEmpty()) return "Falta la clave publishable (anon) del proyecto."
        if (cleanKey.startsWith("sb_secret_") || cleanKey.contains("service_role")) {
            return "Esa es una clave secreta. Usa solo la clave publishable (anon)."
        }
        prefs(app).edit().putString(KEY_URL, cleanUrl).putString(KEY_KEY, cleanKey).apply()
        _status.value = load(app)
        return null
    }

    /** Signs in (or creates the account when [signUp]) with the saved project settings. */
    suspend fun signIn(context: Context, email: String, password: String, signUp: Boolean): Outcome =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val app = context.applicationContext
                val cleanEmail = email.trim()
                if (!load(app).hasConfig) return@withLock Outcome.Failed("Primero guarda la URL y la clave en Configuración de la nube.")
                if (cleanEmail.isEmpty() || password.isEmpty()) return@withLock Outcome.Failed("Escribe el email y la contraseña.")

                val sp = prefs(app)
                try {
                    val body = JSONObject().put("email", cleanEmail).put("password", password).toString()
                    val path = if (signUp) "/auth/v1/signup" else "/auth/v1/token?grant_type=password"
                    val r = JSONObject(api(app, path, "POST", body))
                    if (!storeSession(sp, r)) {
                        return@withLock Outcome.Ok("Cuenta creada. Confirma el correo que te ha llegado y después pulsa Entrar.")
                    }
                    sp.edit().remove(KEY_LAST_ERROR).apply()
                    Backup.schedule(app)
                    Outcome.Ok("Sesión iniciada como $cleanEmail.")
                } catch (e: IOException) {
                    Outcome.Failed("Sin conexión con Supabase.")
                } catch (e: Exception) {
                    Outcome.Failed(e.message ?: e.javaClass.simpleName)
                } finally {
                    _status.value = load(app)
                }
            }
        }

    /** Local sign-out; the cloud copies stay where they are. Project URL and key are kept. */
    fun signOut(context: Context) {
        val app = context.applicationContext
        clearSession(prefs(app))
        prefs(app).edit().remove(KEY_LAST_OK).remove(KEY_LAST_ERROR).apply()
        _status.value = load(app)
        if (!Backup.folderConfigured(app)) WorkManager.getInstance(app).cancelUniqueWork(Backup.WORK_NAME)
    }

    // ------------------------------------------------------------------ run

    /** Uploads today's backup. [auto] runs are skipped while the app has no history to protect. */
    suspend fun run(context: Context, auto: Boolean): Outcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            if (!load(app).configured) return@withLock Outcome.Skipped
            var persist = true
            val outcome = try {
                upload(app)
            } catch (e: IOException) {
                persist = false // being offline is not a failure worth a banner; staleness is warned separately
                Outcome.Failed("Sin conexión: no se pudo llegar a Supabase.")
            } catch (e: Exception) {
                Outcome.Failed(e.message ?: e.javaClass.simpleName)
            }
            when (outcome) {
                is Outcome.Ok -> prefs(app).edit().putLong(KEY_LAST_OK, System.currentTimeMillis()).remove(KEY_LAST_ERROR).apply()
                is Outcome.Failed -> if (persist) prefs(app).edit().putString(KEY_LAST_ERROR, outcome.message).apply()
                Outcome.Skipped -> Unit
            }
            _status.value = load(app)
            outcome
        }
    }

    /** Called when the app opens: covers phones that delay background work. */
    suspend fun runIfDue(context: Context) {
        val st = load(context.applicationContext)
        if (st.configured && System.currentTimeMillis() - st.lastOk > DUE_AFTER_MS) run(context, auto = true)
    }

    private fun upload(app: Context): Outcome {
        val state = GymStore.get(app)
        // Never let a fresh install (no history) overwrite a good copy of today.
        if (state.log.isEmpty()) return Outcome.Skipped

        val token = accessToken(app)
        val userId = prefs(app).getString(KEY_USER, null) ?: throw ApiException("Vuelve a iniciar sesión en la nube.", 0)
        val day = LocalDate.now().toString()
        val body = JSONObject()
            .put("user_id", userId)
            .put("day", day)
            .put("data", JSONObject(GymJson.buildExport(state, withHistory = true)))
            .toString()
        api(
            app, "$TABLE?on_conflict=user_id,day", "POST", body, token,
            mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
        )

        // Keep only the last KEEP days. A failure here must not fail the backup itself.
        runCatching {
            val rows = JSONArray(api(app, "$TABLE?select=day&order=day.desc&offset=${KEEP - 1}&limit=1", token = token))
            val cutoff = rows.optJSONObject(0)?.optString("day").orEmpty()
            if (cutoff.isNotEmpty()) api(app, "$TABLE?user_id=eq.$userId&day=lt.$cutoff", "DELETE", token = token)
        }
        return Outcome.Ok("Copia subida a la nube: $day")
    }

    // ------------------------------------------------------------------ restore

    /** Newest cloud backup, `Result.success(null)` when there is none yet. */
    suspend fun readLatest(context: Context): Result<Backup.Found?> = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            val result = runCatching {
                val token = accessToken(app)
                val rows = JSONArray(api(app, "$TABLE?select=day,data&order=day.desc&limit=1", token = token))
                val row = rows.optJSONObject(0)
                row?.let { Backup.Found("nube-${it.getString("day")}", it.getJSONObject("data").toString()) }
            }
            _status.value = load(app) // a failed refresh may have signed the user out
            result
        }
    }

    // ------------------------------------------------------------------ http + session

    private fun api(
        app: Context,
        path: String,
        method: String = "GET",
        body: String? = null,
        token: String? = null,
        extra: Map<String, String> = emptyMap(),
    ): String {
        val sp = prefs(app)
        val base = sp.getString(KEY_URL, "").orEmpty().trim().trimEnd('/')
        val key = sp.getString(KEY_KEY, "").orEmpty()
        if (!URL_RE.matches(base) || key.isBlank()) throw ApiException("Falta la URL del proyecto o la clave.", 0)

        val c = URL(base + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 30_000
            c.setRequestProperty("apikey", key)
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json")
            if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
            extra.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code >= 400) throw ApiException(errorMessage(text, code), code)
            return text
        } finally {
            c.disconnect()
        }
    }

    private fun errorMessage(text: String, code: Int): String {
        val o = runCatching { JSONObject(text) }.getOrNull()
        val msg = listOf("msg", "message", "error_description", "error")
            .firstNotNullOfOrNull { k -> o?.optString(k)?.takeIf { it.isNotBlank() } }
        return when {
            code == 404 -> "No existe la tabla mygym_backups: ejecuta supabase/mygym_setup.sql en Supabase."
            msg != null -> msg
            else -> "HTTP $code"
        }
    }

    /** Valid access token, refreshing it when it is about to expire. */
    private fun accessToken(app: Context): String {
        val sp = prefs(app)
        val refresh = sp.getString(KEY_REFRESH, null) ?: throw ApiException("Inicia sesión en la nube.", 0)
        val access = sp.getString(KEY_ACCESS, null)
        if (access != null && System.currentTimeMillis() < sp.getLong(KEY_EXPIRES, 0L) - 60_000) return access
        val r = try {
            JSONObject(api(app, "/auth/v1/token?grant_type=refresh_token", "POST", JSONObject().put("refresh_token", refresh).toString()))
        } catch (e: ApiException) {
            if (e.code in 400..403) {
                clearSession(sp)
                throw ApiException("La sesión ha caducado. Vuelve a iniciar sesión.", e.code)
            }
            throw e
        }
        if (!storeSession(sp, r)) throw ApiException("No se pudo renovar la sesión.", 0)
        return sp.getString(KEY_ACCESS, null) ?: throw ApiException("No se pudo renovar la sesión.", 0)
    }

    /** Saves the session from an auth response; false when it carries none (e.g. e-mail not confirmed yet). */
    private fun storeSession(sp: android.content.SharedPreferences, r: JSONObject): Boolean {
        val access = r.optString("access_token")
        val refresh = r.optString("refresh_token")
        if (access.isEmpty() || refresh.isEmpty()) return false
        val user = r.optJSONObject("user")
        val ed = sp.edit()
            .putString(KEY_ACCESS, access)
            .putString(KEY_REFRESH, refresh)
            .putLong(KEY_EXPIRES, System.currentTimeMillis() + r.optLong("expires_in", 3600L) * 1000L)
        user?.optString("id")?.takeIf { it.isNotEmpty() }?.let { ed.putString(KEY_USER, it) }
        user?.optString("email")?.takeIf { it.isNotEmpty() }?.let { ed.putString(KEY_EMAIL, it) }
        ed.apply()
        return sp.getString(KEY_USER, null) != null && sp.getString(KEY_EMAIL, null) != null
    }

    private fun clearSession(sp: android.content.SharedPreferences) {
        sp.edit().remove(KEY_ACCESS).remove(KEY_REFRESH).remove(KEY_EXPIRES).remove(KEY_USER).remove(KEY_EMAIL).apply()
    }

    private fun load(ctx: Context): Status {
        val sp = prefs(ctx)
        val signedIn = sp.getString(KEY_REFRESH, null) != null
        return Status(
            url = sp.getString(KEY_URL, "").orEmpty(),
            key = sp.getString(KEY_KEY, "").orEmpty(),
            email = if (signedIn) sp.getString(KEY_EMAIL, null) else null,
            lastOk = sp.getLong(KEY_LAST_OK, 0L),
            lastError = sp.getString(KEY_LAST_ERROR, null),
        )
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
