package com.mygym.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.mygym.app.data.Backup
import com.mygym.app.data.GymJson
import com.mygym.app.surfaces.Surfaces
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

private val StampFormat = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", SpanishLocale)

private fun stamp(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(StampFormat)

/** One-line warning for the home screen, or null when backups are fine (or not in use). */
fun backupWarning(st: Backup.Status?, hasHistory: Boolean): String? {
    if (st == null || !st.configured) return null
    if (st.lastError != null) return "La última copia de seguridad falló. Toca para revisarla."
    if (!hasHistory) return null
    if (st.lastOk == 0L) return "Aún no se ha hecho ninguna copia de seguridad. Toca para revisarla."
    val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - st.lastOk)
    return if (days >= 3) "Sin copia de seguridad desde hace $days días. Toca para revisarla." else null
}

@Composable
fun BackupBanner(message: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Text(
        "⚠ $message",
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Card)
            .border(2.dp, Palette.Activity, shape)
            .semantics { role = Role.Button }
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(12.dp),
        color = Palette.TextMain,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
fun BackupDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by Backup.status(context).collectAsState()
    val st = status ?: Backup.Status()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var restore by remember { mutableStateOf<Pair<Backup.Found, GymJson.ImportResult.Ok>?>(null) }

    fun describe(o: Backup.Outcome): String = when (o) {
        is Backup.Outcome.Ok -> "Copia guardada: ${o.fileName}"
        is Backup.Outcome.Failed -> "Error: ${o.message}"
        Backup.Outcome.Skipped -> "Carpeta guardada. Aún no hay historial que copiar."
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            .onSuccess {
                Backup.setFolder(context, uri)
                scope.launch {
                    busy = true
                    message = describe(Backup.run(context, auto = true))
                    busy = false
                }
            }
            .onFailure { message = "Error: no se pudo conservar el acceso a esa carpeta." }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Copia de seguridad") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cada día se guarda un archivo con tu plan e historial en la carpeta que elijas " +
                        "(se conservan las últimas ${Backup.KEEP}). Elige una carpeta que se sincronice " +
                        "fuera del móvil, como Google Drive o Syncthing, para no perder nada si pierdes el móvil.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text("Carpeta: " + if (st.configured) (st.folderName ?: "elegida") else "sin elegir", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Última copia: " + if (st.lastOk > 0) stamp(st.lastOk) else "ninguna",
                    style = MaterialTheme.typography.bodyMedium,
                )
                st.lastError?.let {
                    Text("✕ $it", color = Palette.Hiit, style = MaterialTheme.typography.bodyMedium)
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }

                Button(
                    onClick = { picker.launch(null) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text(if (st.configured) "Cambiar carpeta…" else "Elegir carpeta…") }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            message = describe(Backup.run(context, auto = false))
                            busy = false
                        }
                    },
                    enabled = st.configured && !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Copiar ahora") }

                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            val found = Backup.readLatest(context)
                            if (found == null) {
                                message = "No hay copias en la carpeta o no se pueden leer."
                            } else when (val r = GymJson.parseImport(found.text)) {
                                is GymJson.ImportResult.Ok -> restore = found to r
                                is GymJson.ImportResult.Error -> message = "La última copia no es válida: ${r.message}"
                                GymJson.ImportResult.Empty -> message = "La última copia está vacía."
                            }
                            busy = false
                        }
                    },
                    enabled = st.configured && !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Restaurar la última copia…") }

                if (st.configured) {
                    TextButton(
                        onClick = { Backup.clearFolder(context); message = "Copias automáticas desactivadas." },
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text("Desactivar copias automáticas") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )

    restore?.let { (found, ok) ->
        val daysWithLog = ok.history?.first?.count { it.value.isNotEmpty() } ?: 0
        AlertDialog(
            onDismissRequest = { restore = null },
            title = { Text("Restaurar copia") },
            text = {
                Text(
                    "Se reemplazará el plan y todo el historial actual por el de ${found.fileName}: " +
                        "${ok.days.size} días de entreno, ${ok.exerciseCount} ejercicios y " +
                        "$daysWithLog días con registro. Esta acción no se puede deshacer.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restore = null
                    Surfaces.mutate(context) { GymJson.applyImport(it, ok, append = false) }
                    message = "Copia restaurada."
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { restore = null }) { Text("Cancelar") } },
        )
    }
}
