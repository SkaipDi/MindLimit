package app.mindlimit

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

@Composable
fun MoodTab() {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val entries by remember { dao.entries() }.collectAsState(emptyList())
    val allActs by remember { dao.activitiesFlow() }.collectAsState(emptyList())
    val actMap = remember(allActs) { allActs.associateBy { it.id } }
    val active = remember(allActs) { allActs.filter { !it.archived } }
    var editing by remember { mutableStateOf<MoodEntry?>(null) }
    var showActs by remember { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ed = editing

    if (showActs) {
        ActivitiesManager { showActs = false }
    } else if (ed != null) {
        EntryEditor(
            ed, active,
            onBack = { editing = null },
            onDelete = { scope.launch { dao.deleteEntry(ed); editing = null } },
            onSave = { e ->
                scope.launch {
                    dao.upsertEntry(e)
                    editing = null
                    if (e.mood == 1 || e.selfHarm) showHelp = true
                }
            }
        )
    } else {
        Journal(
            entries, actMap,
            onNew = { m -> editing = MoodEntry(ts = System.currentTimeMillis(), mood = m) },
            onOpen = { editing = it },
            onActs = { showActs = true },
            onHelp = { showHelp = true }
        )
    }
    if (showHelp) HelpDialog { showHelp = false }
}

@Composable
private fun Journal(
    entries: List<MoodEntry>, actMap: Map<Long, ActivityItem>,
    onNew: (Int) -> Unit, onOpen: (MoodEntry) -> Unit, onActs: () -> Unit, onHelp: () -> Unit
) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val zone = ZoneId.systemDefault()
    val dFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)
    val tFmt = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    val grouped = remember(entries) { entries.groupBy { Instant.ofEpochMilli(it.ts).atZone(zone).toLocalDate() } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.tab_mood), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = onActs) { Icon(Icons.Filled.Edit, stringResource(R.string.activities)) }
                IconButton(onClick = onHelp) { Icon(Icons.Filled.Favorite, stringResource(R.string.help_title), tint = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            Panel {
                Text(stringResource(R.string.how_are_you), fontWeight = FontWeight.Bold)
                MoodPicker(0, onNew)
            }
        }
        grouped.forEach { (day, list) ->
            item(key = "d$day") {
                Text(day.format(dFmt), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
            items(list, key = { it.id }) { e ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .clickable { onOpen(e) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(p.moodColor(e.mood)), contentAlignment = Alignment.Center) {
                        Text(MOOD_EMOJI[e.mood - 1], fontSize = 22.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            Instant.ofEpochMilli(e.ts).atZone(zone).format(tFmt) + " · " + stringResource(MOOD_LABEL[e.mood - 1]),
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            e.actIds().mapNotNull { actMap[it] }.forEach { ActIcon(it.icon, 20.dp) }
                        }
                        if (e.note.isNotBlank()) Text(e.note, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun OptSlider(label: String, value: Int?, max: Int, onChange: (Int?) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (value == null) label else "$label: $value", Modifier.weight(1f))
            if (value == null) TextButton(onClick = { onChange(max / 2) }) { Text(stringResource(R.string.set)) }
            else IconButton(onClick = { onChange(null) }) { Icon(Icons.Filled.Close, null) }
        }
        if (value != null) {
            Slider(value = value.toFloat(), onValueChange = { onChange(it.roundToInt()) }, valueRange = 0f..max.toFloat(), steps = max - 1)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EntryEditor(
    initial: MoodEntry, acts: List<ActivityItem>,
    onBack: () -> Unit, onDelete: () -> Unit, onSave: (MoodEntry) -> Unit
) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    BackHandler(onBack = onBack)
    val zone = ZoneId.systemDefault()
    var ts by remember { mutableLongStateOf(initial.ts) }
    var mood by remember { mutableIntStateOf(initial.mood) }
    var intensity by remember { mutableStateOf(initial.intensity) }
    var sel by remember { mutableStateOf(initial.actIds().toSet()) }
    var note by remember { mutableStateOf(initial.note) }
    var trig by remember { mutableStateOf(initial.triggerText) }
    var imp by remember { mutableStateOf(initial.impulsivity) }
    var sleep by remember { mutableStateOf(initial.sleepHours?.toString() ?: "") }
    var diss by remember { mutableStateOf(initial.dissociation) }
    var sh by remember { mutableStateOf(initial.selfHarm) }
    val zdt = Instant.ofEpochMilli(ts).atZone(zone)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text(stringResource(R.string.entry_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (initial.id != 0L) IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
            Button(onClick = {
                onSave(
                    initial.copy(
                        ts = ts, mood = mood, intensity = intensity, activityIds = sel.joinToString(","),
                        note = note.trim(), triggerText = trig.trim(), impulsivity = imp,
                        sleepHours = sleep.replace(',', '.').toFloatOrNull(),
                        dissociation = diss, selfHarm = sh
                    )
                )
            }) { Text(stringResource(R.string.save)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                DatePickerDialog(ctx, { _, y, mo, d ->
                    ts = LocalDateTime.of(y, mo + 1, d, zdt.hour, zdt.minute).atZone(zone).toInstant().toEpochMilli()
                }, zdt.year, zdt.monthValue - 1, zdt.dayOfMonth).show()
            }) { Text(zdt.toLocalDate().toString()) }
            OutlinedButton(onClick = {
                TimePickerDialog(ctx, { _, h, mi ->
                    ts = zdt.toLocalDate().atTime(h, mi).atZone(zone).toInstant().toEpochMilli()
                }, zdt.hour, zdt.minute, true).show()
            }) { Text(timeText(zdt.hour * 60 + zdt.minute)) }
        }
        MoodPicker(mood, { mood = it })
        if (p.showIntensity) OptSlider(stringResource(R.string.intensity), intensity, 10) { intensity = it }

        Text(stringResource(R.string.activities), fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            acts.forEach { a ->
                val on = a.id in sel
                val shape = RoundedCornerShape(12.dp)
                Column(
                    Modifier.width(76.dp).clip(shape)
                        .background(if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant)
                        .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
                        .clickable { sel = if (on) sel - a.id else sel + a.id }
                        .padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ActIcon(a.icon, 32.dp)
                    Text(actName(ctx, a), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (p.showTrigger) OutlinedTextField(trig, { trig = it }, label = { Text(stringResource(R.string.trigger)) }, modifier = Modifier.fillMaxWidth())
        if (p.showImpulsivity) OptSlider(stringResource(R.string.impulsivity), imp, 10) { imp = it }
        if (p.showSleep) OutlinedTextField(
            sleep, { sleep = it }, label = { Text(stringResource(R.string.sleep_hours)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth()
        )
        if (p.showDissociation) SwitchRow(stringResource(R.string.dissociation), diss) { diss = it }
        if (p.showSelfHarm) SwitchRow(stringResource(R.string.self_harm), sh) { sh = it }
        OutlinedTextField(note, { note = it }, label = { Text(stringResource(R.string.note)) }, modifier = Modifier.fillMaxWidth(), minLines = 3)
    }
}

@Composable
fun HelpDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val contacts = listOf(p.c1n to p.c1p, p.c2n to p.c2p).filter { it.second.isNotBlank() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.help_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.help_text))
                if (contacts.isEmpty()) Text(stringResource(R.string.help_no_contacts), fontSize = 13.sp)
                contacts.forEach { (n, ph) ->
                    Button(
                        onClick = { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$ph"))) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("📞 " + n.ifBlank { ph }) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
fun ActivitiesManager(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val all by remember { dao.activitiesFlow() }.collectAsState(emptyList())
    val acts = all.filter { !it.archived }
    val scope = rememberCoroutineScope()
    var edit by remember { mutableStateOf<ActivityItem?>(null) }
    var del by remember { mutableStateOf<ActivityItem?>(null) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) }
            Text(stringResource(R.string.activities), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = {
                edit = ActivityItem(name = "", icon = "⭐", position = (all.maxOfOrNull { it.position } ?: 0) + 1)
            }) { Icon(Icons.Filled.Add, stringResource(R.string.add)) }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(acts, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().clickable { edit = a }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { ActIcon(a.icon, 36.dp) }
                    Text(actName(ctx, a), Modifier.weight(1f))
                    IconButton(onClick = { del = a }) { Icon(Icons.Filled.Delete, stringResource(R.string.delete)) }
                }
            }
        }
    }
    edit?.let { a ->
        ActivityDialog(a, onDismiss = { edit = null }, onSave = { n -> scope.launch { dao.upsertActivity(n) }; edit = null })
    }
    del?.let { a ->
        AlertDialog(
            onDismissRequest = { del = null },
            title = { Text(stringResource(R.string.delete)) },
            text = { Text(actName(ctx, a)) },
            confirmButton = {
                TextButton(onClick = { scope.launch { dao.upsertActivity(a.copy(archived = true)) }; del = null }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = { TextButton(onClick = { del = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ActivityDialog(a: ActivityItem, onDismiss: () -> Unit, onSave: (ActivityItem) -> Unit) {
    val ctx = LocalContext.current
    val original = actName(ctx, a)
    var name by remember { mutableStateOf(original) }
    var icon by remember { mutableStateOf(a.icon) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) IconStore.import(ctx, uri)?.let { icon = it }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.activity)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { ActIcon(icon, 48.dp) }
                    Spacer(Modifier.width(12.dp))
                    OutlinedButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(stringResource(R.string.choose_image)) }
                }
                if (!icon.startsWith("img:")) {
                    OutlinedTextField(icon, { icon = it.take(16) }, label = { Text(stringResource(R.string.emoji)) }, singleLine = true)
                }
                FlowRow {
                    EMOJI_PRESETS.forEach { e ->
                        Text(e, fontSize = 26.sp, modifier = Modifier.clickable { icon = e }.padding(6.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && icon.isNotBlank(),
                onClick = {
                    val n = name.trim()
                    onSave(a.copy(name = n, builtinKey = if (n == original) a.builtinKey else null, icon = icon))
                }
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
