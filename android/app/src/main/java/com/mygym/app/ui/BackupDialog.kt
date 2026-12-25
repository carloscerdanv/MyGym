package com.mygym.app.ui

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.mygym.app.data.Backup
import com.mygym.app.data.CloudBackup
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
fun backupWarning(st: Backup.Status?, cloud: CloudBackup.Status?, hasHistory: Boolean): String? {
    val file = st?.takeIf { it.configured }
    val net = cloud?.takeIf { it.configured }
    file?.lastError?.let { return "La última copia de seguridad falló. Toca para revisarla." }
    net?.lastError?.let { return "La última copia en la nube falló. Toca para revisarla." }
    if (!hasHistory) return null
    fun stale(lastOk: Long, what: String): String? {
        if (lastOk == 0L) return "Aún no se ha hecho ninguna copia $what. Toca para revisarla."
        val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - lastOk)
        return if (days >= 3) "Sin copia $what desde hace $days días. Toca para revisarla." else null
    }
    return file?.let { stale(it.lastOk, "de seguridad") } ?: net?.let { stale(it.lastOk, "en la nube") }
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
                Text("Carpeta: " + if (st.configured) (st.folderName ?: "elegida") else "sin elegir", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "Última copia: " + if (st.lastOk > 0) stamp(st.lastOk) else "ninguna",
                    style = MaterialTheme.typography.bodyMedium,
                )
                st.lastError?.let {
                    Text("✕ $it", color = Palette.Hiit, style = MaterialTheme.typography.bodyMedium)
                }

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

                CloudSection(
                    busy = busy,
                    setBusy = { busy = it },
                    onMessage = { message = it },
                    onRestore = { found, ok -> restore = found to ok },
                )

                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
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

private fun describeCloud(o: CloudBackup.Outcome): String = when (o) {
    is CloudBackup.Outcome.Ok -> o.info
    is CloudBackup.Outcome.Failed -> "Error: ${o.message}"
    CloudBackup.Outcome.Skipped -> "Aún no hay historial que copiar."
}

/** Backup in the user's own Supabase project: sign in once, then it runs daily like the folder copy. */
@Composable
private fun CloudSection(
    busy: Boolean,
    setBusy: (Boolean) -> Unit,
    onMessage: (String?) -> Unit,
    onRestore: (Backup.Found, GymJson.ImportResult.Ok) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by CloudBackup.status(context).collectAsState()
    val st = status ?: CloudBackup.Status()
    var url by remember(st.url) { mutableStateOf(st.url) }
    var key by remember(st.key) { mutableStateOf(st.key) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // Open the first time (nothing saved yet); collapsed afterwards, like in myAgenda.
    var configOpen by remember { mutableStateOf(!st.hasConfig) }

    /** Shows the result in the status line and, when something went wrong, as a notification. */
    fun report(text: String, error: Boolean) {
        onMessage(text)
        if (error) Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    fun report(o: CloudBackup.Outcome) = report(describeCloud(o), o is CloudBackup.Outcome.Failed)

    Text("Nube (Supabase)", style = MaterialTheme.typography.titleSmall)

    // Collapsible project settings.
    Text(
        (if (configOpen) "▾ " else "▸ ") + "Configuración de la nube" + if (st.hasConfig) " (guardada)" else " (pendiente)",
        modifier = Modifier
            .fillMaxWidth()
            .semantics { role = Role.Button }
            .clickable { configOpen = !configOpen }
            .heightIn(min = 48.dp)
            .padding(vertical = 12.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (configOpen) {
        OutlinedTextField(
            value = url, onValueChange = { url = it }, singleLine = true,
            label = { Text("URL del proyecto") },
            placeholder = { Text("https://xxxx.supabase.co") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = key, onValueChange = { key = it }, singleLine = true,
            label = { Text("Clave publishable / anon") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = {
                val error = CloudBackup.saveConfig(context, url, key)
                if (error != null) report(error, error = true)
                else {
                    report("Configuración guardada. Ya puedes entrar con tu cuenta.", error = false)
                    configOpen = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Guardar configuración") }
    }

    if (!st.configured) {
        OutlinedTextField(
            value = email, onValueChange = { email = it }, singleLine = true,
            label = { Text("Email") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password, onValueChange = { password = it }, singleLine = true,
            label = { Text("Contraseña") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        fun auth(signUp: Boolean) {
            scope.launch {
                setBusy(true)
                val r = CloudBackup.signIn(context, email, password, signUp)
                if (r is CloudBackup.Outcome.Ok) password = ""
                report(r)
                setBusy(false)
                // First copy right after signing in, so the user sees that it works.
                if (r is CloudBackup.Outcome.Ok && CloudBackup.isConfigured(context)) {
                    setBusy(true)
                    report(CloudBackup.run(context, auto = true))
                    setBusy(false)
                }
            }
        }
        Button(
            onClick = { auth(false) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Entrar") }
        OutlinedButton(
            onClick = { auth(true) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Crear cuenta") }
    } else {
        Text("Cuenta: ${st.email}", style = MaterialTheme.typography.bodyMedium)
        Text(
            "Última copia en la nube: " + if (st.lastOk > 0) stamp(st.lastOk) else "ninguna",
            style = MaterialTheme.typography.bodyMedium,
        )
        st.lastError?.let { Text("✕ $it", color = Palette.Hiit, style = MaterialTheme.typography.bodyMedium) }

        Button(
            onClick = {
                scope.launch {
                    setBusy(true)
                    report(CloudBackup.run(context, auto = false))
                    setBusy(false)
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Copiar a la nube ahora") }

        OutlinedButton(
            onClick = {
                scope.launch {
                    setBusy(true)
                    CloudBackup.readLatest(context)
                        .onSuccess { found ->
                            if (found == null) {
                                onMessage("Aún no hay copias en la nube.")
                            } else when (val r = GymJson.parseImport(found.text)) {
                                is GymJson.ImportResult.Ok -> onRestore(found, r)
                                is GymJson.ImportResult.Error -> report("La última copia no es válida: ${r.message}", error = true)
                                GymJson.ImportResult.Empty -> report("La última copia está vacía.", error = true)
                            }
                        }
                        .onFailure {
                            val text = if (it is java.io.IOException) "Sin conexión con Supabase." else (it.message ?: it.javaClass.simpleName)
                            report("Error: $text", error = true)
                        }
                    setBusy(false)
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        ) { Text("Restaurar de la nube…") }

        TextButton(
            onClick = { CloudBackup.signOut(context); onMessage("Sesión cerrada. Las copias de la nube no se borran.") },
            enabled = !busy,
            modifier = Modifier.heightIn(min = 48.dp),
        ) { Text("Cerrar sesión") }
    }
}
