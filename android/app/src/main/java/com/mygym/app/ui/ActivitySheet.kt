package com.mygym.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygym.app.data.Category
import com.mygym.app.data.LogEntry

private const val OTHER = "__other"
private val QUICK_MINUTES = listOf(15, 30, 45, 60, 90)

/** Bottom sheet to add (or edit) an extra activity on a day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitySheet(
    initial: LogEntry?,
    lastCategory: Category,
    onDismiss: () -> Unit,
    onSave: (LogEntry) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var category by remember { mutableStateOf(initial?.type ?: lastCategory) }
    val initialName = initial?.name.orEmpty()
    var activity by remember {
        mutableStateOf(
            when {
                initial == null -> category.activities.first()
                initial.name in initial.type.activities -> initial.name
                else -> OTHER
            },
        )
    }
    var custom by remember { mutableStateOf(if (activity == OTHER) initialName else "") }
    var minutes by remember { mutableStateOf(initial?.min?.toString().orEmpty()) }
    var note by remember { mutableStateOf(initial?.note.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }

    fun pickCategory(c: Category) {
        category = c
        if (activity != OTHER) activity = c.activities.first()
    }

    fun step(delta: Int) {
        val v = ((minutes.toIntOrNull() ?: 0) + delta).coerceIn(0, 999)
        minutes = if (v == 0) "" else v.toString()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = Palette.Page) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                if (initial == null) "Añadir actividad" else "Editar actividad",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            )

            val locked = initial?.auto == true

            if (!locked) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Category.entries.forEach { c ->
                        val sel = c == category
                        val shape = RoundedCornerShape(12.dp)
                        Column(
                            Modifier.weight(1f).heightIn(min = 64.dp)
                                .clip(shape)
                                .background(Palette.Card)
                                .border(if (sel) 3.dp else 1.dp, if (sel) Palette.Accent else Palette.Border, shape)
                                .selectable(selected = sel, role = Role.RadioButton, onClick = { pickCategory(c) })
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                        ) {
                            CatBadge(c, size = 26.dp)
                            Text(
                                (if (sel) "✓ " else "") + c.label,
                                fontSize = 12.sp, color = Palette.TextMain, maxLines = 1,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = if (activity == OTHER) "Otra…" else activity,
                        onValueChange = {}, readOnly = true,
                        label = { Text("Actividad") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        (category.activities + OTHER).forEach { a ->
                            DropdownMenuItem(
                                text = { Text(if (a == OTHER) "Otra…" else a) },
                                onClick = { activity = a; expanded = false },
                            )
                        }
                    }
                }
                if (activity == OTHER) {
                    OutlinedTextField(
                        value = custom, onValueChange = { custom = it.take(40) },
                        label = { Text("Nombre de la actividad") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Text("Duración (min)", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { step(-5) }, modifier = Modifier.size(width = 64.dp, height = 48.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("−5", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = minutes,
                        onValueChange = { minutes = it.filter(Char::isDigit).take(3) },
                        singleLine = true,
                        placeholder = { Text("—", textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) },
                        textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(onClick = { step(5) }, modifier = Modifier.size(width = 64.dp, height = 48.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text("+5", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    QUICK_MINUTES.forEach { m ->
                        val sel = minutes == m.toString()
                        ToggleBox("$m", sel, { minutes = if (sel) "" else m.toString() }, Modifier.weight(1f))
                    }
                }
            }

            OutlinedTextField(
                value = note, onValueChange = { note = it.take(200) },
                label = { Text("Comentario") },
                placeholder = { Text("Ej.: 20 km, ritmo suave") },
                modifier = Modifier.fillMaxWidth(), minLines = 2, maxLines = 4,
            )

            val name = if (activity == OTHER) custom.trim() else activity
            val canSave = locked || name.isNotEmpty()
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Cancelar") }
                Button(
                    enabled = canSave,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    onClick = {
                        val base = initial ?: LogEntry(type = category, name = name)
                        onSave(
                            if (locked) base.copy(note = note.trim())
                            else base.copy(type = category, name = name, min = minutes.toIntOrNull()?.takeIf { it > 0 }, note = note.trim()),
                        )
                    },
                ) { Text(if (initial == null) "Añadir" else "Guardar") }
            }
        }
    }
}
