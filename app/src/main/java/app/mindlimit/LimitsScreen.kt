package app.mindlimit

import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

@Composable
fun LimitsTab() {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val limits by remember { dao.limits() }.collectAsState(emptyList())
    var usageOk by remember { mutableStateOf(Usage.hasAccess(ctx)) }
    var a11yOk by remember { mutableStateOf(Usage.a11yEnabled(ctx)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val ob = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) { usageOk = Usage.hasAccess(ctx); a11yOk = Usage.a11yEnabled(ctx) }
        }
        owner.lifecycle.addObserver(ob)
        onDispose { owner.lifecycle.removeObserver(ob) }
    }

    var usage by remember { mutableStateOf(emptyMap<String, Long>()) }
    var week by remember { mutableStateOf(List(7) { 0L }) }
    LaunchedEffect(limits, usageOk) {
        while (true) {
            if (usageOk) {
                val pk = limits.map { it.pkg }.toSet()
                usage = withContext(Dispatchers.IO) { limits.associate { it.pkg to Usage.todayMs(ctx, setOf(it.pkg)) } }
                week = withContext(Dispatchers.IO) {
                    (6 downTo 0).map { i ->
                        Usage.ms(ctx, pk, Usage.dayStart(i), if (i == 0) System.currentTimeMillis() else Usage.dayStart(i - 1), null)
                    }
                }
            }
            delay(30_000)
        }
    }

    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun guard(loosen: Boolean, act: () -> Unit) { if (loosen) pending = act else act() }
    var editing by remember { mutableStateOf<AppLimit?>(null) }
    var editingNew by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val minS = stringResource(R.string.min)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.tab_limits), style = MaterialTheme.typography.headlineMedium)

        if (!usageOk) Panel {
            Text(stringResource(R.string.perm_usage_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.perm_usage_text), fontSize = 13.sp)
            Button(onClick = {
                runCatching {
                    ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).setData(Uri.parse("package:${ctx.packageName}")))
                }.onFailure { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            }) { Text(stringResource(R.string.open_settings)) }
        }
        if (!a11yOk) Panel {
            Text(stringResource(R.string.perm_a11y_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.perm_a11y_text), fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text(stringResource(R.string.open_settings)) }
                OutlinedButton(onClick = {
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                }) { Text(stringResource(R.string.app_info)) }
            }
        }

        // group limit
        val groupUsedMin = (limits.filter { it.inGroup }.sumOf { usage[it.pkg] ?: 0L } / 60_000).toInt()
        Panel {
            Text(stringResource(R.string.group_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.group_hint), fontSize = 12.sp)
            Stepper(p.groupLimitMin, 15, 0, 720, minS) { n ->
                guard(p.groupLimitMin > 0 && (n == 0 || n > p.groupLimitMin)) { p.groupLimitMin = n }
            }
            if (p.groupLimitMin > 0) {
                LinearProgressIndicator({ (groupUsedMin / p.groupLimitMin.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
                Text("$groupUsedMin / ${p.groupLimitMin} $minS", fontSize = 12.sp)
            } else Text(stringResource(R.string.off), fontSize = 12.sp)
        }

        // apps
        Text(stringResource(R.string.limited_apps), style = MaterialTheme.typography.titleMedium)
        limits.forEach { l ->
            val used = ((usage[l.pkg] ?: 0L) / 60_000).toInt()
            Panel(Modifier.clickable { editing = l; editingNew = false }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(l.pkg)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.label, fontWeight = FontWeight.Bold)
                        Text(
                            if (l.limitMin > 0) "$used / ${l.limitMin} $minS" else "$used $minS · " + stringResource(R.string.no_personal_limit),
                            fontSize = 12.sp
                        )
                    }
                    Icon(Icons.Filled.Edit, null)
                }
                if (l.limitMin > 0) LinearProgressIndicator({ (used / l.limitMin.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
            }
        }
        OutlinedButton(onClick = { picking = true }, Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add_app))
        }

        // week chart
        Panel {
            Text(stringResource(R.string.week_title), fontWeight = FontWeight.Bold)
            val maxV = (week.maxOrNull() ?: 0L).coerceAtLeast(1L)
            val bar = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxWidth().height(110.dp)) {
                val bw = size.width / 7
                week.forEachIndexed { i, v ->
                    val h = size.height * (v.toFloat() / maxV)
                    drawRect(bar, Offset(i * bw + bw * 0.2f, size.height - h), Size(bw * 0.6f, h))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                for (i in 6 downTo 0) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(LocalDate.now().minusDays(i.toLong()).dayOfWeek.getDisplayName(JTextStyle.SHORT, Locale.getDefault()), fontSize = 10.sp)
                        Text("${week[6 - i] / 60_000}", fontSize = 10.sp)
                    }
                }
            }
        }

        // night mode
        Panel {
            SwitchRow(stringResource(R.string.night_title), p.nightEnabled) { on -> guard(!on && p.nightEnabled) { p.nightEnabled = on } }
            Text(stringResource(R.string.night_hint), fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = {
                    TimePickerDialog(ctx, { _, h, m -> p.nightStart = h * 60 + m }, p.nightStart / 60, p.nightStart % 60, true).show()
                }) { Text(timeText(p.nightStart)) }
                Text("–")
                OutlinedButton(onClick = {
                    TimePickerDialog(ctx, { _, h, m -> p.nightEnd = h * 60 + m }, p.nightEnd / 60, p.nightEnd % 60, true).show()
                }) { Text(timeText(p.nightEnd)) }
            }
        }

        // rules
        Panel {
            Text(stringResource(R.string.rules_title), fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rule_pause), Modifier.weight(1f))
                Stepper(p.pauseSec, 10, 0, 300, stringResource(R.string.sec)) { n -> guard(n < p.pauseSec) { p.pauseSec = n } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rule_ext_min), Modifier.weight(1f))
                Stepper(p.extMin, 5, 0, 60, minS) { n -> guard(n > p.extMin) { p.extMin = n } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.rule_ext_max), Modifier.weight(1f))
                Stepper(p.extMax, 1, 0, 10, "×") { n -> guard(n > p.extMax) { p.extMax = n } }
            }
            SwitchRow(stringResource(R.string.rule_warn), p.warnEnabled) { p.warnEnabled = it }
        }
        Spacer(Modifier.height(8.dp))
    }

    pending?.let { act ->
        DelayedConfirm(
            stringResource(R.string.guard_title), stringResource(R.string.guard_text), p.pauseSec.coerceAtLeast(10),
            onOk = { act(); pending = null }, onCancel = { pending = null }
        )
    }
    if (picking) {
        AppPickerDialog(
            exclude = limits.map { it.pkg }.toSet(),
            onPick = { pkg, label -> picking = false; editing = AppLimit(pkg, label); editingNew = true },
            onDismiss = { picking = false }
        )
    }
    editing?.let { item ->
        LimitDialog(
            item, editingNew,
            onDismiss = { editing = null },
            onSave = { n -> scope.launch { dao.upsertLimit(n) }; editing = null },
            onDelete = { scope.launch { dao.deleteLimit(item.pkg) }; editing = null }
        )
    }
}

@Composable
fun LimitDialog(item: AppLimit, isNew: Boolean, onDismiss: () -> Unit, onSave: (AppLimit) -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    var lim by remember { mutableIntStateOf(item.limitMin) }
    var grp by remember { mutableStateOf(item.inGroup) }
    var night by remember { mutableStateOf(item.nightBlock) }
    var confirmSave by remember { mutableStateOf(false) }
    var confirmDel by remember { mutableStateOf(false) }
    val loosens = !isNew && ((item.limitMin > 0 && (lim == 0 || lim > item.limitMin)) || (item.inGroup && !grp) || (item.nightBlock && !night))
    fun commit() = onSave(item.copy(limitMin = lim, inGroup = grp, nightBlock = night))

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.label) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.personal_limit))
                Stepper(lim, 5, 0, 720, stringResource(R.string.min)) { lim = it }
                Text(stringResource(R.string.zero_hint), fontSize = 12.sp)
                SwitchRow(stringResource(R.string.in_group), grp) { grp = it }
                SwitchRow(stringResource(R.string.night_block), night) { night = it }
            }
        },
        confirmButton = { TextButton(onClick = { if (loosens) confirmSave = true else commit() }) { Text(stringResource(R.string.save)) } },
        dismissButton = {
            Row {
                if (!isNew) TextButton(onClick = { confirmDel = true }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        }
    )
    val secs = p.pauseSec.coerceAtLeast(10)
    if (confirmSave) DelayedConfirm(stringResource(R.string.guard_title), stringResource(R.string.guard_text), secs, { commit() }, { confirmSave = false })
    if (confirmDel) DelayedConfirm(stringResource(R.string.guard_title), stringResource(R.string.guard_text), secs, { onDelete() }, { confirmDel = false })
}

@Composable
fun AppPickerDialog(exclude: Set<String>, onPick: (String, String) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val pm = ctx.packageManager
    val apps = remember {
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            PackageManager.ResolveInfoFlags.of(0)
        ).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != ctx.packageName && it.first !in exclude }
            .sortedBy { it.second.lowercase() }
    }
    var q by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_app)) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, label = { Text(stringResource(R.string.search)) }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.height(360.dp)) {
                    items(apps.filter { it.second.contains(q, ignoreCase = true) }, key = { it.first }) { (pkg, label) ->
                        Row(Modifier.fillMaxWidth().clickable { onPick(pkg, label) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            AppIcon(pkg, 36.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(label)
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
