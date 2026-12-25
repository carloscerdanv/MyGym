package com.mygym.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mygym.app.data.AppState
import com.mygym.app.data.Category
import com.mygym.app.data.LogEntry
import com.mygym.app.surfaces.Surfaces
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.max

private val CellShape = RoundedCornerShape(10.dp)

private data class SheetTarget(val key: String, val entry: LogEntry?)

// ------------------------------------------------------------------ stats

private fun datesWithEntries(s: AppState): Set<LocalDate> =
    s.log.filterValues { it.isNotEmpty() }.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

private fun countRange(dates: Set<LocalDate>, from: LocalDate, to: LocalDate): Int =
    dates.count { !it.isBefore(from) && !it.isAfter(to) }

private fun currentStreak(dates: Set<LocalDate>, today: LocalDate): Int {
    var d = if (today in dates) today else today.minusDays(1)
    var n = 0
    while (d in dates) { n++; d = d.minusDays(1) }
    return n
}

private fun bestStreak(dates: Set<LocalDate>): Int {
    var best = 0
    var run = 0
    var prev: LocalDate? = null
    for (d in dates.sorted()) {
        run = if (prev != null && prev.plusDays(1) == d) run + 1 else 1
        best = max(best, run)
        prev = d
    }
    return best
}

@Composable
private fun StatsStrip(state: AppState) {
    val today = LocalDate.now()
    val dates = remember(state.log) { datesWithEntries(state) }
    val monthStart = today.withDayOfMonth(1)
    val mDays = countRange(dates, monthStart, today)
    val prevStart = monthStart.minusMonths(1)
    val prevEnd = prevStart.plusDays((today.dayOfMonth - 1).toLong()).let { if (it.isAfter(prevStart.withDayOfMonth(prevStart.lengthOfMonth()))) prevStart.withDayOfMonth(prevStart.lengthOfMonth()) else it }
    val delta = mDays - countRange(dates, prevStart, prevEnd)
    val yDays = countRange(dates, today.withDayOfYear(1), today)
    val perWeek = mDays / (max(today.dayOfMonth, 7) / 7.0)
    val streak = currentStreak(dates, today)
    val best = max(bestStreak(dates), streak)

    val deltaText = when {
        delta > 0 -> "▲ $delta"
        delta < 0 -> "▼ ${-delta}"
        else -> "= 0"
    }
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(CellShape).background(Palette.Card)
            .border(1.dp, Palette.BorderSoft, CellShape).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun stat(value: String, label: String, sub: String? = null, modifier: Modifier = Modifier) {
            Column(modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.TextMain)
                Text(label, fontSize = 11.sp, color = Palette.TextDim, textAlign = TextAlign.Center)
                Text(sub ?: " ", fontSize = 11.sp, color = Palette.TextDim, textAlign = TextAlign.Center)
            }
        }
        @Composable
        fun divider() = Box(Modifier.width(1.dp).fillMaxHeight().background(Palette.BorderSoft))

        stat("$mDays", "este mes", deltaText, Modifier.weight(1f))
        divider()
        stat("$yDays", "este año", null, Modifier.weight(1f))
        divider()
        stat(String.format(SpanishLocale, "%.1f", perWeek), "días/semana", null, Modifier.weight(1f))
        divider()
        stat("$streak", "racha", "récord $best", Modifier.weight(1f))
    }
}

// ------------------------------------------------------------------ band drawing

/** Polygon of the unit square where x + y >= lo (diagonal band start). */
private fun bandPath(lo: Float, w: Float, h: Float): Path {
    val p = Path()
    if (lo <= 0f) {
        p.moveTo(0f, 0f); p.lineTo(w, 0f); p.lineTo(w, h); p.lineTo(0f, h)
    } else if (lo <= 1f) {
        p.moveTo(lo * w, 0f); p.lineTo(w, 0f); p.lineTo(w, h); p.lineTo(0f, h); p.lineTo(0f, lo * h)
    } else {
        p.moveTo(w, (lo - 1f) * h); p.lineTo(w, h); p.lineTo((lo - 1f) * w, h)
    }
    p.close()
    return p
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    date: LocalDate,
    cats: List<Category>,
    today: LocalDate,
    selected: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val future = date.isAfter(today)
    val ring = when {
        selected -> Palette.Accent to 3.dp
        date == today -> Palette.TextMain to 3.dp
        else -> Palette.BorderSoft to 1.dp
    }
    val desc = buildString {
        append(date.format(DateTimeFormatter.ofPattern("d 'de' MMMM", SpanishLocale)))
        if (date == today) append(", hoy")
        if (cats.isNotEmpty()) append(": " + cats.joinToString(", ") { it.label })
    }
    Box(
        modifier
            .height(54.dp)
            .alpha(if (future) 0.55f else 1f)
            .clip(CellShape)
            .background(Palette.Card)
            .semantics { contentDescription = desc }
            .combinedClickable(enabled = !future, onClick = onSelect, onDoubleClick = onOpen),
    ) {
        if (cats.isNotEmpty()) {
            Canvas(Modifier.fillMaxSize()) {
                val n = cats.size
                cats.forEachIndexed { i, c ->
                    val path = bandPath(2f * i / n, size.width, size.height)
                    drawPath(path, Palette.of(c))
                }
            }
        }
        Box(Modifier.fillMaxSize().border(ring.second, ring.first, CellShape))
        // number pill
        Box(
            Modifier.align(Alignment.TopStart).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Palette.Card)
                .border(1.dp, Palette.Border, RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
        ) {
            Text("${date.dayOfMonth}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.TextMain)
        }
        if (cats.isNotEmpty()) {
            Box(
                Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Palette.Card)
                    .border(1.dp, Palette.Border, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(cats.joinToString("") { it.letter }, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Palette.TextMain)
            }
        }
    }
}

@Composable
private fun MonthGrid(
    ym: YearMonth,
    state: AppState,
    selected: LocalDate,
    onSelect: (LocalDate) -> Unit,
    onOpen: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val lead = ym.atDay(1).dayOfWeek.value - 1
    val total = lead + ym.lengthOfMonth()
    val rows = (total + 6) / 7
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("L", "M", "X", "J", "V", "S", "D").forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.TextDim)
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (c in 0 until 7) {
                    val dayNum = r * 7 + c - lead + 1
                    if (dayNum < 1 || dayNum > ym.lengthOfMonth()) {
                        Spacer(Modifier.weight(1f).height(54.dp))
                    } else {
                        val d = ym.atDay(dayNum)
                        DayCell(
                            date = d, cats = state.categoriesOn(d.toString()), today = today, selected = d == selected,
                            onSelect = { onSelect(d) }, onOpen = { onOpen(d) }, modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMonth(ym: YearMonth, state: AppState, today: LocalDate, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val lead = ym.atDay(1).dayOfWeek.value - 1
    val rows = (lead + ym.lengthOfMonth() + 6) / 7
    val monthDays = (1..ym.lengthOfMonth()).count { state.entriesOn(ym.atDay(it).toString()).isNotEmpty() }
    val name = ym.month.getDisplayName(TextStyle.SHORT, SpanishLocale).trimEnd('.').replaceFirstChar { it.uppercase() }
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
            .semantics { contentDescription = "$name ${ym.year}: $monthDays días" }.padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text("$name $monthDays", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.TextMain, maxLines = 1)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (r in 0 until rows) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (c in 0 until 7) {
                        val n = r * 7 + c - lead + 1
                        if (n < 1 || n > ym.lengthOfMonth()) {
                            Spacer(Modifier.size(11.dp))
                        } else {
                            val d = ym.atDay(n)
                            val cats = state.categoriesOn(d.toString())
                            val shape = RoundedCornerShape(2.dp)
                            val future = d.isAfter(today)
                            Column(
                                Modifier.size(11.dp).clip(shape).background(if (future) Color.Transparent else Palette.Card)
                                    .border(1.dp, if (d == today) Palette.TextMain else if (future) Palette.BorderSoft.copy(alpha = 0.5f) else Palette.BorderSoft, shape),
                            ) {
                                cats.forEach { cat -> Box(Modifier.fillMaxWidth().weight(1f).background(Palette.of(cat))) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearGrid(year: Int, state: AppState, onMonth: (YearMonth) -> Unit) {
    val today = LocalDate.now()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (r in 0 until 4) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (c in 0 until 3) {
                    val ym = YearMonth.of(year, r * 3 + c + 1)
                    MiniMonth(ym, state, today, { onMonth(ym) }, Modifier.weight(1f))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ screen

@Composable
fun CalendarScreen(state: AppState) {
    val context = LocalContext.current
    val today = LocalDate.now()
    var yearView by remember { mutableStateOf(false) }
    var cursor by remember { mutableStateOf(YearMonth.from(today)) }
    var selected by remember { mutableStateOf(today) }
    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    var lastCategory by remember { mutableStateOf(Category.ACTIVITY) }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Calendario", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ToggleBox("Mes", !yearView, { yearView = false })
                ToggleBox("Año", yearView, { yearView = true })
            }
        }

        StatsStrip(state)

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            NavButton("‹", if (yearView) "Año anterior" else "Mes anterior") {
                cursor = if (yearView) cursor.minusYears(1) else cursor.minusMonths(1)
            }
            Text(
                if (yearView) "${cursor.year}"
                else cursor.month.getDisplayName(TextStyle.FULL, SpanishLocale).replaceFirstChar { it.uppercase() } + " ${cursor.year}",
                Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold, fontSize = 18.sp,
            )
            ToggleBox("Hoy", false, { cursor = YearMonth.from(today); selected = today })
            NavButton("›", if (yearView) "Año siguiente" else "Mes siguiente") {
                cursor = if (yearView) cursor.plusYears(1) else cursor.plusMonths(1)
            }
        }

        if (yearView) {
            YearGrid(cursor.year, state) { ym -> cursor = ym; yearView = false }
        } else {
            MonthGrid(
                cursor, state, selected,
                onSelect = { selected = it },
                onOpen = { selected = it; sheet = SheetTarget(it.toString(), null) },
            )
        }

        Legend(state, cursor, yearView)
        DetailCard(
            state = state,
            date = selected,
            onEdit = { e -> sheet = SheetTarget(selected.toString(), e) },
            onDelete = { e -> Surfaces.mutate(context) { it.removeEntry(selected.toString(), e.id) } },
        )
        Spacer(Modifier.height(8.dp))
    }

    sheet?.let { target ->
        ActivitySheet(
            initial = target.entry,
            lastCategory = lastCategory,
            onDismiss = { sheet = null },
            onSave = { entry ->
                sheet = null
                if (!entry.auto) lastCategory = entry.type
                Surfaces.mutate(context) { it.upsertEntry(target.key, entry) }
            },
        )
    }
}

@Composable
private fun NavButton(text: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CellShape).background(Palette.Button).border(1.dp, Palette.Border, CellShape)
            .semantics { contentDescription = description }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.TextMain) }
}

@Composable
private fun Legend(state: AppState, cursor: YearMonth, yearView: Boolean) {
    val counts = remember(state.log, cursor, yearView) {
        val days = state.log.keys.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { if (yearView) it.year == cursor.year else YearMonth.from(it) == cursor }
        Category.entries.associateWith { c -> days.count { d -> c in state.categoriesOn(d.toString()) } }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Category.entries.forEach { c ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CatBadge(c, size = 18.dp)
                Text("${c.label} ${counts[c]}", fontSize = 12.sp, color = Palette.TextMain, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DetailCard(state: AppState, date: LocalDate, onEdit: (LogEntry) -> Unit, onDelete: (LogEntry) -> Unit) {
    val entries = state.entriesOn(date.toString())
    val title = date.format(DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", SpanishLocale)).replaceFirstChar { it.uppercase() }
    Column(
        Modifier.fillMaxWidth().clip(CellShape).background(Palette.Card).border(1.dp, Palette.BorderSoft, CellShape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Palette.TextMain)
        if (entries.isEmpty()) {
            Text("Sin registro este día.", color = Palette.TextDim, fontSize = 14.sp)
        }
        entries.forEach { e ->
            val color = Palette.of(e.type)
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(8.dp)).background(Palette.Elevated),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.width(6.dp).fillMaxHeight().background(color))
                Spacer(Modifier.width(10.dp))
                CatBadge(e.type, size = 24.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Text("${e.name} · ${e.type.label}", fontWeight = FontWeight.Bold, color = Palette.TextMain, fontSize = 14.sp)
                    val meta = if (e.auto) "${e.done}/${e.total} ejercicios" else e.min?.let { "$it min" }
                    if (meta != null) Text(meta, color = Palette.TextDim, fontSize = 13.sp)
                    if (e.note.isNotBlank()) Text(e.note, color = Palette.TextDim, fontSize = 13.sp, fontStyle = FontStyle.Italic)
                }
                IconButton(onClick = { onEdit(e) }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Edit, contentDescription = "Editar ${e.name}", tint = Palette.TextMain)
                }
                IconButton(onClick = { onDelete(e) }, modifier = Modifier.size(44.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Borrar ${e.name}", tint = Palette.TextMain)
                }
            }
        }
    }
}
