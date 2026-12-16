package app.mindlimit

import android.app.LocaleManager
import android.app.TimePickerDialog
import android.content.Context
import android.net.Uri
import android.os.LocaleList
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun saveTo(ctx: Context, scope: CoroutineScope, uri: Uri, producer: suspend () -> ByteArray) {
    scope.launch(Dispatchers.IO) {
        val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(producer()) } }.isSuccess
        withContext(Dispatchers.Main) { Toast.makeText(ctx, if (ok) R.string.done else R.string.error, Toast.LENGTH_SHORT).show() }
    }
}

@Composable
fun SettingsTab() {
    var showActs by remember { mutableStateOf(false) }
    if (showActs) ActivitiesManager { showActs = false } else SettingsContent { showActs = true }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsContent(onActs: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val scope = rememberCoroutineScope()
    var colorTarget by remember { mutableIntStateOf(-1) } // 0 accent, 1..5 mood colors
    var confirmRestore by remember { mutableStateOf(false) }
    var iconTarget by remember { mutableIntStateOf(0) }

    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { u ->
        if (u != null) saveTo(ctx, scope, u) { Export.csvBytes(ctx) }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u ->
        if (u != null) saveTo(ctx, scope, u) { Export.pdfBytes(ctx) }
    }
    val bak = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { u ->
        if (u != null) saveTo(ctx, scope, u) { Export.backupBytes(ctx) }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) scope.launch(Dispatchers.IO) {
            val ok = runCatching {
                val bytes = ctx.contentResolver.openInputStream(u)!!.use { it.readBytes() }
                Export.restore(ctx, bytes)
            }.isSuccess
            withContext(Dispatchers.Main) { Toast.makeText(ctx, if (ok) R.string.done else R.string.error, Toast.LENGTH_SHORT).show() }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.tab_settings), style = MaterialTheme.typography.headlineMedium)

        Panel {
            Text(stringResource(R.string.language), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("" to R.string.lang_system, "ru" to R.string.lang_ru, "en" to R.string.lang_en).forEach { (tag, label) ->
                    FilterChip(selected = p.language == tag, onClick = {
                        p.language = tag
                        ctx.getSystemService(LocaleManager::class.java).applicationLocales =
                            if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
                    }, label = { Text(stringResource(label)) })
                }
            }
        }

        Panel {
            Text(stringResource(R.string.theme), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to R.string.theme_system, 1 to R.string.theme_light, 2 to R.string.theme_dark).forEach { (m, label) ->
                    FilterChip(selected = p.themeMode == m, onClick = { p.themeMode = m }, label = { Text(stringResource(label)) })
                }
            }
            SwitchRow(stringResource(R.string.dynamic_color), p.dynamicColor) { p.dynamicColor = it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.accent_color), Modifier.weight(1f))
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color(p.accent)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape).clickable { colorTarget = 0 })
            }
            Text(stringResource(R.string.mood_colors))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (m in 1..5) {
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(p.moodColor(m)).clickable { colorTarget = m },
                        contentAlignment = Alignment.Center
                    ) { MoodIcon(m, 28.dp) }
                }
            }
        }

        Panel {
            Text(stringResource(R.string.icons_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.mood_icons), fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (m in 1..5) {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).background(p.moodColor(m)).clickable { iconTarget = m },
                        contentAlignment = Alignment.Center
                    ) { MoodIcon(m, 32.dp) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    for (m in 1..5) p.setMoodIcon(m, "")
                    scope.launch { WidgetUpdater.updateAll(ctx) }
                }) { Text(stringResource(R.string.reset_icons)) }
                OutlinedButton(onClick = onActs) { Text(stringResource(R.string.edit_activities)) }
            }
        }

        RemindersSection(0, stringResource(R.string.remind_mood_section))
        RemindersSection(1, stringResource(R.string.remind_med_section))

        Panel {
            Text(stringResource(R.string.fields_title), fontWeight = FontWeight.Bold)
            SwitchRow(stringResource(R.string.intensity), p.showIntensity) { p.showIntensity = it }
            SwitchRow(stringResource(R.string.trigger), p.showTrigger) { p.showTrigger = it }
            SwitchRow(stringResource(R.string.impulsivity), p.showImpulsivity) { p.showImpulsivity = it }
            SwitchRow(stringResource(R.string.sleep_hours), p.showSleep) { p.showSleep = it }
            SwitchRow(stringResource(R.string.dissociation), p.showDissociation) { p.showDissociation = it }
            SwitchRow(stringResource(R.string.self_harm), p.showSelfHarm) { p.showSelfHarm = it }
        }

        Panel {
            Text(stringResource(R.string.crisis_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.crisis_hint), fontSize = 12.sp)
            val kb = KeyboardOptions(keyboardType = KeyboardType.Phone)
            OutlinedTextField(p.c1n, { p.c1n = it }, label = { Text(stringResource(R.string.contact_name, 1)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.c1p, { p.c1p = it }, label = { Text(stringResource(R.string.contact_phone, 1)) }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.c2n, { p.c2n = it }, label = { Text(stringResource(R.string.contact_name, 2)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(p.c2p, { p.c2p = it }, label = { Text(stringResource(R.string.contact_phone, 2)) }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
        }

        Panel {
            Text(stringResource(R.string.security), fontWeight = FontWeight.Bold)
            SwitchRow(stringResource(R.string.app_lock), p.lockEnabled) { on ->
                val can = BiometricManager.from(ctx).canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                ) == BiometricManager.BIOMETRIC_SUCCESS
                if (!on || can) p.lockEnabled = on
                else Toast.makeText(ctx, R.string.lock_unavailable, Toast.LENGTH_LONG).show()
            }
        }

        Panel {
            Text(stringResource(R.string.widget_title), fontWeight = FontWeight.Bold)
            SwitchRow(stringResource(R.string.widget_hide), p.widgetHide) { on ->
                p.widgetHide = on
                scope.launch { WidgetUpdater.updateAll(ctx) }
            }
            Text(stringResource(R.string.widget_hint), fontSize = 12.sp)
        }

        Panel {
            Text(stringResource(R.string.data_title), fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.data_hint), fontSize = 12.sp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { csv.launch("mindlimit-mood.csv") }) { Text("CSV") }
                OutlinedButton(onClick = { pdf.launch("mindlimit-report.pdf") }) { Text("PDF") }
                OutlinedButton(onClick = { bak.launch("mindlimit-backup.json") }) { Text(stringResource(R.string.backup)) }
                OutlinedButton(onClick = { confirmRestore = true }) { Text(stringResource(R.string.restore)) }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    if (iconTarget > 0) {
        MoodIconDialog(iconTarget, onDismiss = { iconTarget = 0 }, onSave = { v ->
            p.setMoodIcon(iconTarget, v)
            iconTarget = 0
            scope.launch { WidgetUpdater.updateAll(ctx) }
        })
    }
    if (colorTarget >= 0) {
        ColorDialog(
            initial = if (colorTarget == 0) p.accent else p.moodColor(colorTarget).toArgb(),
            onPick = { c -> if (colorTarget == 0) { p.accent = c; p.dynamicColor = false } else p.setMoodColor(colorTarget, c); colorTarget = -1 },
            onDismiss = { colorTarget = -1 }
        )
    }
    if (confirmRestore) {
        AlertDialog(
            onDismissRequest = { confirmRestore = false },
            title = { Text(stringResource(R.string.restore)) },
            text = { Text(stringResource(R.string.restore_warning)) },
            confirmButton = {
                TextButton(onClick = { confirmRestore = false; restore.launch(arrayOf("application/json", "*/*")) }) { Text(stringResource(R.string.confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun RemindersSection(kind: Int, title: String) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx).dao() }
    val scope = rememberCoroutineScope()
    val all by remember { dao.remindersFlow() }.collectAsState(emptyList())
    val list = all.filter { it.kind == kind }
    var adding by remember { mutableStateOf(false) }
    var newLabel by remember { mutableStateOf("") }
    var newMin by remember { mutableIntStateOf(9 * 60) }

    fun insert(label: String, min: Int) {
        scope.launch {
            val r = Reminder(kind = kind, label = label, minute = min)
            val id = dao.upsertReminder(r)
            Reminders.schedule(ctx, r.copy(id = id))
        }
    }

    Panel {
        Text(title, fontWeight = FontWeight.Bold)
        list.forEach { r ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    TimePickerDialog(ctx, { _, h, m ->
                        scope.launch { val n = r.copy(minute = h * 60 + m); dao.upsertReminder(n); Reminders.schedule(ctx, n) }
                    }, r.minute / 60, r.minute % 60, true).show()
                }) { Text(timeText(r.minute), fontSize = 18.sp) }
                Text(r.label, Modifier.weight(1f))
                Switch(r.enabled, { on -> scope.launch { val n = r.copy(enabled = on); dao.upsertReminder(n); Reminders.schedule(ctx, n) } })
                IconButton(onClick = { scope.launch { Reminders.cancel(ctx, r.id); dao.deleteReminder(r) } }) { Icon(Icons.Filled.Delete, null) }
            }
        }
        OutlinedButton(onClick = {
            if (kind == 0) {
                TimePickerDialog(ctx, { _, h, m -> insert("", h * 60 + m) }, 12, 0, true).show()
            } else { newLabel = ""; newMin = 9 * 60; adding = true }
        }) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.add)) }
    }

    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.remind_med_section)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newLabel, { newLabel = it }, label = { Text(stringResource(R.string.med_name)) }, singleLine = true)
                    OutlinedButton(onClick = {
                        TimePickerDialog(ctx, { _, h, m -> newMin = h * 60 + m }, newMin / 60, newMin % 60, true).show()
                    }) { Text(timeText(newMin)) }
                }
            },
            confirmButton = {
                TextButton(enabled = newLabel.isNotBlank(), onClick = { insert(newLabel.trim(), newMin); adding = false }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun MoodIconDialog(m: Int, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val p = remember { Prefs.get(androidx.compose.ui.platform.LocalContext.current) }
    var icon by remember { mutableStateOf(p.moodIcon(m)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MOOD_LABEL[m - 1])) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { IconEditor(icon) { icon = it } } },
        confirmButton = { TextButton(enabled = icon.isNotBlank(), onClick = { onSave(icon) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}
