package com.mygym.app.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygym.app.R
import com.mygym.app.data.AppState
import com.mygym.app.data.Backup
import com.mygym.app.data.CloudBackup
import com.mygym.app.data.Category
import com.mygym.app.data.Exercise
import com.mygym.app.data.GymJson
import com.mygym.app.data.GymStore
import com.mygym.app.data.Prefs
import com.mygym.app.data.Settings
import com.mygym.app.data.WeightMode
import com.mygym.app.data.fmt
import com.mygym.app.data.todayKey
import com.mygym.app.surfaces.Surfaces
import com.mygym.app.surfaces.hasNotificationPermission
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

val SpanishLocale: Locale = Locale("es", "ES")

@Composable
fun GymApp() {
    val state by GymStore.state.collectAsState()
    val context = LocalContext.current
    val prefs by Settings.flow(context).collectAsState()
    val s = state ?: return
    val p = prefs ?: return
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(painterResource(R.drawable.ic_dumbbell), contentDescription = null) },
                    label = { Text("Entreno") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Default.DateRange, contentDescription = null) },
                    label = { Text("Calendario") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (tab == 0) TrainScreen(s, p) else CalendarScreen(s)
        }
    }
}

private enum class DayDialog { NEW, EDIT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainScreen(state: AppState, prefs: Prefs) {
    val context = LocalContext.current
    val plan = state.plan
    val day = plan.currentDay
    val today = todayKey()
    val checked = state.checkedOn(today)
    val done = day.exercises.count { it.id in checked }

    var editing by remember { mutableStateOf<Exercise?>(null) }
    var adding by remember { mutableStateOf(false) }
    var dayDialog by remember { mutableStateOf<DayDialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDeleteDay by remember { mutableStateOf(false) }
    var showTimers by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    val backupStatus by Backup.status(context).collectAsState()
    val cloudStatus by CloudBackup.status(context).collectAsState()
    val backupMessage = backupWarning(backupStatus, cloudStatus, state.log.isNotEmpty())

    fun applyNotification(enabled: Boolean) {
        Settings.update(context) { it.copy(notification = enabled) }
        Surfaces.refreshAsync(context)
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        applyNotification(granted)
    }
    val timerPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun toggleNotification() {
        val enable = !prefs.notification
        if (enable && !hasNotificationPermission(context)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        else applyNotification(enable)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("MyGym") },
                actions = {
                    val on = prefs.notification
                    IconButton(
                        onClick = { toggleNotification() },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (on) Palette.Accent else Palette.Elevated,
                            contentColor = if (on) Color.White else Palette.TextDim,
                        ),
                        modifier = Modifier.semantics { stateDescription = if (on) "Activada" else "Desactivada" },
                    ) {
                        Icon(
                            if (on) AppIcons.Bell else AppIcons.BellOff,
                            contentDescription = "Notificación fija en bloqueo",
                        )
                    }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Más opciones")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Nuevo día de entreno") },
                            onClick = { menuOpen = false; dayDialog = DayDialog.NEW })
                        DropdownMenuItem(text = { Text("Editar este día (nombre y tipo)") },
                            onClick = { menuOpen = false; dayDialog = DayDialog.EDIT })
                        DropdownMenuItem(
                            text = { Text("Eliminar este día") },
                            enabled = plan.days.size > 1,
                            onClick = { menuOpen = false; confirmDeleteDay = true },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Exportar entrenos (JSON)") },
                            onClick = { menuOpen = false; showExport = true })
                        DropdownMenuItem(text = { Text("Importar entrenos (JSON)") },
                            onClick = { menuOpen = false; showImport = true })
                        DropdownMenuItem(
                            text = { Text("Copia de seguridad" + if (backupStatus?.configured == true || cloudStatus?.configured == true) "" else " (sin configurar)") },
                            onClick = { menuOpen = false; showBackup = true })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Temporizadores…") }, onClick = {
                            menuOpen = false
                            if (Build.VERSION.SDK_INT >= 33 && !hasNotificationPermission(context)) {
                                timerPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            showTimers = true
                        })
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Default.Add, contentDescription = "Añadir ejercicio")
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding)) {
            DayTabs(
                labels = plan.days.map { it.name.substringBefore(" - ") },
                selected = plan.safeIndex,
                onSelect = { i -> Surfaces.mutate(context) { it.withPlan { p -> p.select(i) } } },
            )

            LazyColumn(
                contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (backupMessage != null) {
                    item(key = "backup-warning") {
                        BackupBanner(backupMessage, onClick = { showBackup = true })
                    }
                }
                if (day.name.contains(" - ")) {
                    item(key = "title") {
                        Text(day.name, style = MaterialTheme.typography.titleLarge)
                    }
                }
                item(key = "progress") {
                    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", SpanishLocale))
                    Column(Modifier.semantics(mergeDescendants = true) {}) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Hoy · $date", style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.size(8.dp))
                            CatBadge(day.type)
                            Spacer(Modifier.weight(1f))
                            Text(
                                "$done/${day.exercises.size} hechos${if (day.exercises.isNotEmpty() && done == day.exercises.size) " ✓" else ""}",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { if (day.exercises.isEmpty()) 0f else done / day.exercises.size.toFloat() },
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                            color = Palette.Accent,
                            trackColor = Palette.Elevated,
                        )
                    }
                }
                if (day.exercises.isEmpty()) {
                    item(key = "empty") {
                        Text("Este día no tiene ejercicios. Pulsa + para añadir.", color = Palette.TextDim)
                    }
                }
                items(day.exercises, key = { it.id }) { ex ->
                    ExerciseCard(
                        ex = ex,
                        isDone = ex.id in checked,
                        onToggle = { Surfaces.mutate(context) { it.toggleCheck(ex.id, todayKey()) } },
                        onEdit = { editing = ex },
                        onWeight = { delta -> Surfaces.mutate(context) { it.withPlan { p -> p.changeWeight(ex.id, delta) } } },
                    )
                }
            }
        }
    }

    if (adding) {
        ExerciseDialog(
            initial = null,
            onDismiss = { adding = false },
            onSave = { ex -> adding = false; Surfaces.mutate(context) { it.withPlan { p -> p.addExercise(ex) } } },
            onDelete = null,
        )
    }
    editing?.let { current ->
        ExerciseDialog(
            initial = current,
            onDismiss = { editing = null },
            onSave = { ex -> editing = null; Surfaces.mutate(context) { it.withPlan { p -> p.mapExercise(ex.id) { _ -> ex } } } },
            onDelete = { editing = null; Surfaces.mutate(context) { it.withPlan { p -> p.removeExercise(current.id) } } },
        )
    }
    dayDialog?.let { mode ->
        DayEditDialog(
            title = if (mode == DayDialog.NEW) "Nuevo día" else "Editar día",
            initialName = if (mode == DayDialog.NEW) "" else day.name,
            initialType = if (mode == DayDialog.NEW) Category.STRENGTH else day.type,
            onDismiss = { dayDialog = null },
            onSave = { name, type ->
                dayDialog = null
                Surfaces.mutate(context) {
                    it.withPlan { p -> if (mode == DayDialog.NEW) p.addDay(name, type) else p.updateCurrentDay(name, type) }
                }
            },
        )
    }
    if (confirmDeleteDay) {
        AlertDialog(
            onDismissRequest = { confirmDeleteDay = false },
            title = { Text("Eliminar \"${day.name}\"") },
            text = { Text("Se borrarán todos sus ejercicios.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteDay = false
                    Surfaces.mutate(context) { it.withPlan { p -> p.deleteCurrentDay() } }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteDay = false }) { Text("Cancelar") } },
        )
    }
    if (showTimers) {
        TimersDialog(
            prefs = prefs,
            onDismiss = { showTimers = false },
            onSave = { timers, sound, vibe ->
                showTimers = false
                Settings.update(context) { it.copy(timers = timers, sound = sound, vibe = vibe) }
                Surfaces.refreshAsync(context)
            },
        )
    }
    if (showExport) ExportDialog(state = state, onDismiss = { showExport = false })
    if (showBackup) BackupDialog(onDismiss = { showBackup = false })
    if (showImport) {
        ImportDialog(
            onDismiss = { showImport = false },
            onImport = { result, append ->
                showImport = false
                Surfaces.mutate(context) { GymJson.applyImport(it, result, append) }
            },
        )
    }
}

@Composable
private fun ExerciseCard(
    ex: Exercise,
    isDone: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onWeight: (Double) -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Palette.Card),
        border = if (isDone) BorderStroke(2.dp, Palette.Accent) else null,
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(shape)
                        .background(if (isDone) Palette.Accent else Palette.Button)
                        .border(2.dp, if (isDone) Palette.Accent else Palette.Border, shape)
                        .toggleable(value = isDone, role = Role.Checkbox, onValueChange = { onToggle() })
                        .semantics { contentDescription = "Hecho: ${ex.name}" },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isDone) Text("✓", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(ex.name, style = MaterialTheme.typography.titleMedium)
                    val details = listOfNotNull(
                        "${ex.sets} x ${ex.reps}",
                        ex.rest.takeIf { it.isNotBlank() }?.let { "descanso $it" },
                    ).joinToString(" · ")
                    Text(
                        details + if (isDone) " · ✓ Hecho" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.TextDim,
                    )
                }
                IconButton(
                    onClick = onEdit,
                    colors = IconButtonDefaults.iconButtonColors(containerColor = Palette.Button),
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Editar ${ex.name}")
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { onWeight(-0.5) },
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Palette.Button),
                ) { Text("−0.5") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        ex.weightKg?.let { "${it.fmt()} kg" } ?: "Sin peso",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (ex.weightKg != null) {
                        Text(ex.weightMode.caption, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                }
                OutlinedButton(
                    onClick = { onWeight(0.5) },
                    colors = ButtonDefaults.outlinedButtonColors(containerColor = Palette.Button),
                ) { Text("+0.5") }
            }

            if (ex.notes.isNotBlank()) {
                Text(ex.notes, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

private fun String.toKg(): Double? = replace(',', '.').trim().toDoubleOrNull()

@Composable
private fun ExerciseDialog(
    initial: Exercise?,
    onDismiss: () -> Unit,
    onSave: (Exercise) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(initial?.name.orEmpty()) }
    var sets by remember { mutableStateOf(initial?.sets?.toString() ?: "3") }
    var reps by remember { mutableStateOf(initial?.reps ?: "8-10") }
    var rest by remember { mutableStateOf(initial?.rest ?: "90 s") }
    var weight by remember { mutableStateOf(initial?.weightKg?.fmt().orEmpty()) }
    var mode by remember { mutableStateOf(initial?.weightMode ?: WeightMode.TOTAL) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nuevo ejercicio" else "Editar ejercicio") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(sets, { sets = it }, label = { Text("Series") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f))
                    OutlinedTextField(reps, { reps = it }, label = { Text("Reps") }, singleLine = true,
                        modifier = Modifier.weight(1f))
                }
                OutlinedTextField(rest, { rest = it }, label = { Text("Descanso") }, singleLine = true)
                OutlinedTextField(weight, { weight = it }, label = { Text("Peso (kg)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Text("El peso indicado es…", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WeightMode.entries.forEach { m ->
                        ToggleBox(m.chip, mode == m, { mode = m }, Modifier.weight(1f))
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notas") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    val base = initial ?: Exercise(name = "", sets = 1, reps = "")
                    onSave(
                        base.copy(
                            name = name.trim(),
                            sets = sets.toIntOrNull()?.coerceAtLeast(1) ?: 1,
                            reps = reps.trim(),
                            rest = rest.trim(),
                            weightKg = weight.toKg(),
                            weightMode = mode,
                            notes = notes.trim(),
                        ),
                    )
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Eliminar") }
                TextButton(onClick = onDismiss) { Text("Cancelar") }
            }
        },
    )
}

@Composable
private fun DayEditDialog(
    title: String,
    initialName: String,
    initialType: Category,
    onDismiss: () -> Unit,
    onSave: (String, Category) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var type by remember { mutableStateOf(initialType) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                Text("Se registra en el calendario como…", style = MaterialTheme.typography.bodySmall)
                Category.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { c ->
                            ToggleBox(
                                c.label, type == c, { type = c }, Modifier.weight(1f),
                                leading = { CatBadge(c, size = 18.dp) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onSave(name.trim(), type) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
