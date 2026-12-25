package com.mygym.app.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * File backups: one JSON per day (plan + checks + full history) in a folder chosen by the user,
 * through the Storage Access Framework (no storage permission needed). Pick a folder that syncs
 * outside the phone (Google Drive, Syncthing...) so the data survives a lost or stolen phone.
 */
object Backup {
    /** Excluded from Android Auto Backup on purpose (see res/xml/backup_rules.xml). */
    private const val PREFS = "backup_cfg"
    private const val KEY_URI = "folder_uri"
    private const val KEY_LAST_OK = "last_ok"
    private const val KEY_LAST_ERROR = "last_error"
    const val WORK_NAME = "mygym_daily_backup"

    const val KEEP = 7
    private val DUE_AFTER_MS = TimeUnit.HOURS.toMillis(20)
    private val FILE_NAME = Regex("""^mygym-\d{4}-\d{2}-\d{2}\.json$""")

    data class Status(
        val folderUri: String? = null,
        val folderName: String? = null,
        val lastOk: Long = 0L,
        val lastError: String? = null,
    ) {
        val configured: Boolean get() = folderUri != null
    }

    sealed interface Outcome {
        data class Ok(val fileName: String) : Outcome
        data class Failed(val message: String) : Outcome
        data object Skipped : Outcome
    }

    class Found(val fileName: String, val text: String)

    private val mutex = Mutex()
    private val _status = MutableStateFlow<Status?>(null)

    fun status(context: Context): StateFlow<Status?> {
        if (_status.value == null) _status.value = load(context.applicationContext)
        return _status
    }

    // ------------------------------------------------------------------ configuration

    fun setFolder(context: Context, uri: Uri) {
        val app = context.applicationContext
        prefs(app).edit().putString(KEY_URI, uri.toString()).remove(KEY_LAST_ERROR).apply()
        _status.value = load(app)
        schedule(app)
    }

    fun clearFolder(context: Context) {
        val app = context.applicationContext
        prefs(app).edit().clear().apply()
        _status.value = load(app)
        if (!CloudBackup.isConfigured(app)) WorkManager.getInstance(app).cancelUniqueWork(WORK_NAME)
    }

    fun folderConfigured(context: Context): Boolean = load(context.applicationContext).configured

    /** Idempotent: keeps the existing schedule if it is already registered. Runs for the folder and/or the cloud. */
    fun schedule(context: Context) {
        val app = context.applicationContext
        if (!load(app).configured && !CloudBackup.isConfigured(app)) return
        val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).build()
        WorkManager.getInstance(app)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    // ------------------------------------------------------------------ run

    /** Writes today's backup. [auto] runs are skipped while the app has no history to protect. */
    suspend fun run(context: Context, auto: Boolean): Outcome = withContext(Dispatchers.IO) {
        mutex.withLock {
            val app = context.applicationContext
            if (!load(app).configured) return@withLock Outcome.Skipped // only the cloud may be in use
            val outcome = try {
                write(app, auto)
            } catch (e: Exception) {
                Outcome.Failed(e.message ?: e.javaClass.simpleName)
            }
            when (outcome) {
                is Outcome.Ok -> prefs(app).edit().putLong(KEY_LAST_OK, System.currentTimeMillis()).remove(KEY_LAST_ERROR).apply()
                is Outcome.Failed -> prefs(app).edit().putString(KEY_LAST_ERROR, outcome.message).apply()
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

    private fun write(ctx: Context, auto: Boolean): Outcome {
        val dir = folder(ctx) ?: return Outcome.Failed("No hay carpeta elegida o ya no se puede acceder a ella. Vuelve a elegirla.")
        val state = GymStore.get(ctx)
        val hasHistory = state.log.isNotEmpty()
        // Never let a fresh install (no history) overwrite or rotate away an older phone's backups.
        if (!hasHistory && auto) return Outcome.Skipped

        val name = "mygym-${LocalDate.now()}.json"
        val existing = dir.findFile(name)
        if (existing != null && !hasHistory) {
            return Outcome.Failed("Ya existe una copia de hoy y esta instalación no tiene historial. Restáurala primero.")
        }
        val target = existing ?: dir.createFile("application/json", name)
            ?: return Outcome.Failed("No se pudo crear el archivo en la carpeta.")

        val json = GymJson.buildExport(state, withHistory = true)
        val resolver = ctx.contentResolver
        (resolver.openOutputStream(target.uri, "wt") ?: return Outcome.Failed("No se pudo escribir el archivo."))
            .use { it.write(json.toByteArray(Charsets.UTF_8)) }

        // Read it back: a corrupt copy is worse than none. If the provider cannot read yet, trust the write.
        val back = runCatching {
            resolver.openInputStream(target.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull()
        if (back != null && GymJson.parseImport(back) !is GymJson.ImportResult.Ok) {
            return Outcome.Failed("La copia escrita no se pudo verificar.")
        }

        if (hasHistory) rotate(dir)
        return Outcome.Ok(target.name ?: name)
    }

    private fun rotate(dir: DocumentFile) {
        dir.listFiles()
            .filter { it.isFile && FILE_NAME.matches(it.name.orEmpty()) }
            .sortedByDescending { it.name }
            .drop(KEEP)
            .forEach { it.delete() }
    }

    // ------------------------------------------------------------------ restore

    /** Newest backup file found in the chosen folder, or null. */
    suspend fun readLatest(context: Context): Found? = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val dir = folder(app) ?: return@withContext null
        val newest = dir.listFiles()
            .filter { it.isFile && FILE_NAME.matches(it.name.orEmpty()) }
            .maxByOrNull { it.name.orEmpty() } ?: return@withContext null
        val text = runCatching {
            app.contentResolver.openInputStream(newest.uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
        }.getOrNull() ?: return@withContext null
        Found(newest.name.orEmpty(), text)
    }

    // ------------------------------------------------------------------ helpers

    private fun folder(ctx: Context): DocumentFile? {
        val uri = prefs(ctx).getString(KEY_URI, null) ?: return null
        val dir = DocumentFile.fromTreeUri(ctx, Uri.parse(uri)) ?: return null
        return dir.takeIf { it.exists() && it.canWrite() }
    }

    private fun load(ctx: Context): Status {
        val sp = prefs(ctx)
        val uri = sp.getString(KEY_URI, null)
        val name = uri?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }.getOrNull() }
        return Status(uri, name, sp.getLong(KEY_LAST_OK, 0L), sp.getString(KEY_LAST_ERROR, null))
    }

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Failures are recorded in Backup.status and shown in the app; the next daily run tries again.
        Backup.run(applicationContext, auto = true)
        CloudBackup.run(applicationContext, auto = true)
        return Result.success()
    }
}
