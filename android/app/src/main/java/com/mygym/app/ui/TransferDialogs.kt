package com.mygym.app.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import com.mygym.app.data.AppState
import com.mygym.app.data.GymJson
import com.mygym.app.data.GymJson.ImportResult
import com.mygym.app.data.Prefs
import com.mygym.app.data.Settings
import com.mygym.app.data.Vibe
import com.mygym.app.surfaces.Alerts
import kotlinx.coroutines.launch

private fun toast(context: android.content.Context, msg: String) =
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

@Composable
fun TimersDialog(
    prefs: Prefs,
    onDismiss: () -> Unit,
    onSave: (List<Int>, Boolean, Vibe) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val timers = remember { mutableStateListOf(*prefs.timers.map { it.toString() }.toTypedArray()) }
    var sound by remember { mutableStateOf(prefs.sound) }
    var vibe by remember { mutableStateOf(prefs.vibe) }

    fun swap(i: Int, j: Int) {
        if (j !in timers.indices) return
        val t = timers[i]; timers[i] = timers[j]; timers[j] = t
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Temporizadores") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Aviso al terminar la cuenta atrás y tiempos del widget.", style = MaterialTheme.typography.bodySmall)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = sound, role = Role.Checkbox, onValueChange = { sound = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = sound, onCheckedChange = null)
                    Text("Sonido", modifier = Modifier.padding(start = 8.dp))
                }
                Text("Vibración", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Vibe.entries.forEach { v -> ToggleBox(v.label, vibe == v, { vibe = v }, Modifier.weight(1f)) }
                }
                OutlinedButton(onClick = {
                    if (!sound && vibe == Vibe.NONE) toast(context, "Sin sonido ni vibración")
                    scope.launch { Alerts.fire(context, sound, vibe) }
                }) { Text("▶ Probar aviso") }

                Text("Tiempos y orden en el widget (de izquierda a derecha):", style = MaterialTheme.typography.bodySmall)
                timers.forEachIndexed { i, value ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedTextField(
                            value = value,
                            onValueChange = { timers[i] = it.filter(Char::isDigit).take(4) },
                            label = { Text("Temporizador ${i + 1} (segundos)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { swap(i, i - 1) }, enabled = i > 0, modifier = Modifier.size(44.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("▲") }
                        TextButton(onClick = { swap(i, i + 1) }, enabled = i < timers.lastIndex, modifier = Modifier.size(44.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) { Text("▼") }
                    }
                }
                TextButton(onClick = {
                    Settings.DEFAULT_TIMERS.forEachIndexed { i, v -> timers[i] = v.toString() }
                }) { Text("Valores por defecto") }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsed = timers.mapIndexed { i, s ->
                    (s.toIntOrNull() ?: prefs.timers[i]).coerceIn(Settings.MIN_TIMER, Settings.MAX_TIMER)
                }
                onSave(parsed, sound, vibe)
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ExportDialog(state: AppState, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var withHistory by remember { mutableStateOf(false) }
    val json = remember(withHistory, state) { GymJson.buildExport(state, withHistory) }

    fun copy(text: String, msg: String) {
        clipboard.setText(AnnotatedString(text))
        toast(context, msg)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar entrenos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Copia el JSON, pásalo a una IA para modificarlo y vuelve a importarlo.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp)
                        .toggleable(value = withHistory, role = Role.Checkbox, onValueChange = { withHistory = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = withHistory, onCheckedChange = null)
                    Text("Incluir historial y checks (copia de seguridad)", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedTextField(
                    value = json, onValueChange = {}, readOnly = true,
                    modifier = Modifier.fillMaxWidth(), minLines = 6, maxLines = 10,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                )
                Button(
                    onClick = { copy(GymJson.AI_PROMPT + "\n" + json, "Prompt + JSON copiados") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Copiar con prompt para IA") }
                OutlinedButton(onClick = { copy(json, "JSON copiado") }, modifier = Modifier.fillMaxWidth()) { Text("Copiar JSON") }
                OutlinedButton(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, json)
                        context.startActivity(Intent.createChooser(send, "Compartir plan"))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Compartir…") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

@Composable
fun ImportDialog(onDismiss: () -> Unit, onImport: (ImportResult.Ok, Boolean) -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var text by remember { mutableStateOf("") }
    var append by remember { mutableStateOf(false) }
    val result = remember(text) { GymJson.parseImport(text) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.onSuccess { if (it != null) text = it }
                .onFailure { toast(context, "No se pudo leer el archivo") }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Importar entrenos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pega el JSON que te devuelva la IA o elige un archivo.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    label = { Text("JSON") },
                    modifier = Modifier.fillMaxWidth(), minLines = 5, maxLines = 8,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { clipboard.getText()?.text?.let { text = it } ?: toast(context, "Portapapeles vacío") },
                        modifier = Modifier.weight(1f),
                    ) { Text("Pegar") }
                    OutlinedButton(
                        onClick = { picker.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Archivo…") }
                }
                when (result) {
                    is ImportResult.Empty -> Text("Pega un JSON o elige un archivo .json.", style = MaterialTheme.typography.bodySmall)
                    is ImportResult.Error -> Text("✕ ${result.message}", color = Palette.Hiit, style = MaterialTheme.typography.bodyMedium)
                    is ImportResult.Ok -> Text(
                        "✓ Válido: ${result.days.size} días, ${result.exerciseCount} ejercicios" +
                            if (result.history != null) " · incluye historial" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text("Qué hacer con el plan actual", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ToggleBox("Reemplazar todo", !append, { append = false }, Modifier.weight(1f))
                    ToggleBox("Añadir días", append, { append = true }, Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = result is ImportResult.Ok,
                onClick = { (result as? ImportResult.Ok)?.let { onImport(it, append) } },
            ) { Text("Importar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
