package app.mindlimit

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle as JTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
fun StatsTab() {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val dao = remember { AppDb.get(ctx).dao() }
    val entries by remember { dao.entries() }.collectAsState(emptyList())
    val acts by remember { dao.activitiesFlow() }.collectAsState(emptyList())
    var days by remember { mutableIntStateOf(30) }
    var month by remember { mutableStateOf(YearMonth.now()) }
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now()

    val byDay = remember(entries) { entries.groupBy { Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate() } }
    val avgDay = remember(byDay) { byDay.mapValues { (_, l) -> l.map { it.mood }.average() } }
    val from = today.minusDays(days - 1L)
    val period = remember(entries, days) {
        entries.filter { !Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate().isBefore(from) }
    }
    val streak = remember(byDay) {
        var s = 0
        var d = if (byDay.containsKey(today)) today else today.minusDays(1)
        while (byDay.containsKey(d)) { s++; d = d.minusDays(1) }
        s
    }
    val avg = if (period.isEmpty()) 0.0 else period.map { it.mood }.average()
    val sd = if (period.size < 2) 0.0 else sqrt(period.map { (it.mood - avg) * (it.mood - avg) }.average())

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.tab_stats), style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(7, 30, 90).forEach { n ->
                FilterChip(selected = days == n, onClick = { days = n }, label = { Text(stringResource(R.string.days_n, n)) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(stringResource(R.string.avg_mood), if (period.isEmpty()) "–" else "%.1f".format(avg), Modifier.weight(1f))
            Tile(stringResource(R.string.entries_count), "${period.size}", Modifier.weight(1f))
            Tile(stringResource(R.string.streak), "$streak", Modifier.weight(1f))
        }
        if (period.size >= 2) {
            Panel {
                Text(stringResource(R.string.swings, "%.2f".format(sd)))
                val imps = period.mapNotNull { it.impulsivity }
                if (imps.isNotEmpty()) Text(stringResource(R.string.avg_imp, "%.1f".format(imps.average())))
                val sl = period.mapNotNull { it.sleepHours }
                if (sl.isNotEmpty()) Text(stringResource(R.string.avg_sleep, "%.1f".format(sl.average())))
            }
        }
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Filled.ChevronLeft, null) }
                Text(
                    month.month.getDisplayName(JTextStyle.FULL_STANDALONE, Locale.getDefault()) + " " + month.year,
                    Modifier.weight(1f), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold
                )
                IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Filled.ChevronRight, null) }
            }
            Row(Modifier.fillMaxWidth()) {
                for (i in 1..7) {
                    Text(
                        DayOfWeek.of(i).getDisplayName(JTextStyle.SHORT, Locale.getDefault()),
                        Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp
                    )
                }
            }
            val first = month.atDay(1).dayOfWeek.value - 1
            val len = month.lengthOfMonth()
            val rows = (first + len + 6) / 7
            for (r in 0 until rows) {
                Row(Modifier.fillMaxWidth()) {
                    for (c in 0..6) {
                        val day = r * 7 + c - first + 1
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (day in 1..len) {
                                val v = avgDay[month.atDay(day)]
                                Box(
                                    Modifier.fillMaxSize().clip(CircleShape)
                                        .background(if (v != null) p.moodColor(v.roundToInt().coerceIn(1, 5)) else Color.Transparent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "$day", fontSize = 12.sp,
                                        color = if (v != null) Color.Black.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        Panel {
            Text(stringResource(R.string.chart_title), fontWeight = FontWeight.Bold)
            val pts = (0 until days).mapNotNull { i -> avgDay[from.plusDays(i.toLong())]?.let { i to it } }
            val line = MaterialTheme.colorScheme.primary
            val grid = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                val pad = 12f
                val w = size.width - 2 * pad
                val h = size.height - 2 * pad
                for (v in 1..5) {
                    val y = pad + h * (1 - (v - 1) / 4f)
                    drawLine(grid, Offset(pad, y), Offset(pad + w, y), 1f)
                }
                fun px(i: Int) = pad + if (days <= 1) w / 2 else i.toFloat() / (days - 1) * w
                fun py(v: Double) = (pad + h * (1 - (v - 1) / 4.0)).toFloat()
                for (k in 0 until pts.size - 1) {
                    drawLine(line, Offset(px(pts[k].first), py(pts[k].second)), Offset(px(pts[k + 1].first), py(pts[k + 1].second)), 4f)
                }
                pts.forEach { (i, v) -> drawCircle(p.moodColor(v.roundToInt().coerceIn(1, 5)), 8f, Offset(px(i), py(v))) }
            }
        }
        val rowsCorr = remember(period, acts) {
            val overall = period.map { it.mood }.average()
            acts.filter { !it.archived }.mapNotNull { a ->
                val w = period.filter { e -> a.id in e.actIds() }
                if (w.size < 3) null else Triple(a, w.size, w.map { it.mood }.average() - overall)
            }.sortedByDescending { it.third }
        }
        Panel {
            Text(stringResource(R.string.corr_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.corr_hint), fontSize = 12.sp)
            if (rowsCorr.isEmpty()) Text(stringResource(R.string.corr_empty))
            rowsCorr.forEach { (a, n, delta) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { ActIcon(a.icon, 24.dp) }
                    Text("${actName(ctx, a)} ($n)", Modifier.weight(1f), fontSize = 14.sp)
                    val col = if (delta >= 0) Color(0xFF43A047) else Color(0xFFE53935)
                    Box(Modifier.width((abs(delta) * 40).coerceIn(2.0, 60.0).dp).height(8.dp).clip(CircleShape).background(col))
                    Text((if (delta >= 0) "+" else "") + "%.1f".format(delta), Modifier.width(44.dp), textAlign = TextAlign.End, color = col)
                }
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, modifier: Modifier) {
    Panel(modifier) {
        Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 11.sp)
    }
}
