package app.mindlimit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.delay
import java.io.File
import java.util.UUID

val MOOD_EMOJI = listOf("😢", "😕", "😐", "🙂", "😄")
val MOOD_LABEL = intArrayOf(R.string.mood_1, R.string.mood_2, R.string.mood_3, R.string.mood_4, R.string.mood_5)

val EMOJI_PRESETS = listOf(
    "😴", "🏃", "🍽️", "👥", "💼", "🚶", "💊", "⚡", "🎮", "📚", "🎵", "🧘", "🛁", "🛒", "🚗", "🐶",
    "☕", "🍺", "🎬", "🧹", "💬", "📱", "🏠", "🌧️", "☀️", "❤️", "🎨", "🏋️", "🧠", "🙏", "🚭", "🌿"
)

val PALETTE = listOf(
    0xFFE57373, 0xFFF06292, 0xFFBA68C8, 0xFF9575CD, 0xFF6C63FF, 0xFF64B5F6, 0xFF4DD0E1, 0xFF4DB6AC,
    0xFF66BB6A, 0xFFAED581, 0xFFFFD54F, 0xFFFFB74D, 0xFFFF8A65, 0xFFA1887F, 0xFF90A4AE, 0xFF455A64
).map { it.toInt() }

fun actName(c: Context, a: ActivityItem): String = when (a.builtinKey) {
    "sleep" -> c.getString(R.string.act_sleep)
    "sport" -> c.getString(R.string.act_sport)
    "food" -> c.getString(R.string.act_food)
    "social" -> c.getString(R.string.act_social)
    "work" -> c.getString(R.string.act_work)
    "walk" -> c.getString(R.string.act_walk)
    "meds" -> c.getString(R.string.act_meds)
    "conflict" -> c.getString(R.string.act_conflict)
    else -> a.name
}

fun timeText(min: Int) = "%02d:%02d".format(min / 60, min % 60)

fun fmtMin(c: Context, min: Int): String =
    if (min >= 60) c.getString(R.string.fmt_hm, min / 60, min % 60) else c.getString(R.string.fmt_m, min)

object IconStore {
    private fun dir(c: Context) = File(c.filesDir, "icons").apply { mkdirs() }
    fun file(c: Context, icon: String) = File(dir(c), icon.removePrefix("img:"))

    /** Copies a picked image into app storage as a 192x192 square PNG; returns "img:<name>". */
    fun import(c: Context, uri: Uri): String? = runCatching {
        val src = c.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: return null
        val side = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = Bitmap.createScaledBitmap(sq, 192, 192, true)
        val name = "${UUID.randomUUID()}.png"
        File(dir(c), name).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        "img:$name"
    }.getOrNull()
}

@Composable
fun ActIcon(icon: String, size: Dp = 32.dp) {
    val ctx = LocalContext.current
    if (icon.startsWith("img:")) {
        val bmp = remember(icon) {
            runCatching { BitmapFactory.decodeFile(IconStore.file(ctx, icon).path)?.asImageBitmap() }.getOrNull()
        }
        if (bmp != null) Image(bmp, null, Modifier.size(size).clip(RoundedCornerShape(8.dp))) else Text("❔", fontSize = (size.value * 0.7f).sp)
    } else {
        Text(icon, fontSize = (size.value * 0.75f).sp)
    }
}

@Composable
fun AppIcon(pkg: String, size: Dp = 40.dp) {
    val ctx = LocalContext.current
    val bmp = remember(pkg) {
        runCatching { ctx.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
    if (bmp != null) Image(bmp, null, Modifier.size(size)) else Spacer(Modifier.size(size))
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
fun Stepper(value: Int, step: Int, min: Int, max: Int, suffix: String, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { onChange((value - step).coerceAtLeast(min)) }) { Text("−") }
        Text("$value $suffix", Modifier.widthIn(min = 84.dp), textAlign = TextAlign.Center)
        FilledTonalIconButton(onClick = { onChange((value + step).coerceAtMost(max)) }) { Text("+") }
    }
}

@Composable
fun MoodPicker(selected: Int, onPick: (Int) -> Unit, size: Dp = 52.dp) {
    val p = Prefs.get(LocalContext.current)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        for (m in 1..5) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { onPick(m) }) {
                Box(
                    Modifier.size(size).clip(CircleShape)
                        .background(p.moodColor(m).copy(alpha = if (selected == 0 || selected == m) 1f else 0.35f))
                        .then(if (selected == m) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center
                ) { MoodIcon(m, 34.dp) }
                Text(stringResource(MOOD_LABEL[m - 1]), fontSize = 11.sp)
            }
        }
    }
}

/** Confirmation that only becomes active after a pause: friction against impulsive "loosening". */
@Composable
fun DelayedConfirm(title: String, text: String, seconds: Int, onOk: () -> Unit, onCancel: () -> Unit) {
    var left by remember { mutableIntStateOf(seconds) }
    LaunchedEffect(Unit) { while (left > 0) { delay(1000); left-- } }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onOk, enabled = left == 0) {
                Text(if (left > 0) "${stringResource(R.string.confirm)} ($left)" else stringResource(R.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    var hex by remember { mutableStateOf("%06X".format(initial and 0xFFFFFF)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { hex.toLongOrNull(16)?.let { onPick((0xFF000000 or it).toInt()) } }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PALETTE.forEach { c ->
                        Box(Modifier.size(40.dp).clip(CircleShape).background(Color(c)).clickable { onPick(c) })
                    }
                }
                OutlinedTextField(
                    value = hex,
                    onValueChange = { hex = it.uppercase().filter { ch -> ch in "0123456789ABCDEF" }.take(6) },
                    label = { Text("HEX") }, singleLine = true
                )
            }
        }
    )
}

@Composable
fun MoodIcon(m: Int, size: Dp = 26.dp) {
    val p = Prefs.get(LocalContext.current)
    ActIcon(p.moodIcon(m), size)
}

private val EMOJI_CATS = listOf(
    "😀" to "😀 😃 😄 😁 😆 😅 😂 🤣 😊 😇 🙂 🙃 😉 😌 😍 🥰 😘 😋 😛 😜 🤪 🤨 🧐 🤓 😎 🥳 😏 😒 😞 😔 😟 😕 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 😓 🤗 🤔 🤭 🤫 😶 😐 😑 😬 🙄 😯 😮 😲 🥱 😴 🤤 😪 😵 🥴 🤢 🤮 🤧 😷 🤒 🤕",
    "👍" to "👍 👎 👏 🙌 🙏 💪 👋 ✌️ 🤞 👌 🤝 👥 👤 👶 🧓 ❤️ 🧡 💛 💚 💙 💜 🖤 🤍 💔 ✨ 💤 💬 💭",
    "🌿" to "🌱 🌿 ☘️ 🍀 🌳 🌴 🌵 🌸 🌼 🌻 🌹 🍁 🍂 ☀️ 🌙 ⭐ 🌈 ☁️ 🌧️ ⛈️ ❄️ 🔥 💧 🌊 🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🦁 🐯 🐸 🐵 🐔 🐧 🐦 🦋 🐝 🐢",
    "🍔" to "🍏 🍎 🍌 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🥦 🥕 🌽 🥔 🍞 🧀 🥚 🍳 🥞 🥓 🥩 🍗 🍔 🍟 🍕 🌭 🥪 🌮 🥗 🍝 🍜 🍣 🍱 🍙 🍦 🍩 🍪 🎂 🍫 🍿 ☕ 🍵 🥤 🍺 🍷",
    "⚽" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🏸 🥊 🏋️ 🚴 🏊 🧘 🏃 🚶 🤸 🧗 🏄 ⛷️ 🏂 🎯 🎮 🎲 🎳 🎸 🎹 🎻 🎤 🎧 🎬 🎨 📚 ✏️ 🧶",
    "💼" to "💼 🖥️ 💻 📱 ☎️ 📷 🎁 🛒 🛁 🚿 🧹 🧺 🔑 🏠 🚗 🚌 🚲 ✈️ 💊 💉 🩺 🧠 📝 📅 ⏰ 🚭 💰 🛌 🪥",
).map { it.first to it.second.split(" ") }

@Composable
fun EmojiPicker(onPick: (String) -> Unit) {
    var cat by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EMOJI_CATS.forEachIndexed { i, c ->
                FilterChip(selected = cat == i, onClick = { cat = i }, label = { Text(c.first, fontSize = 18.sp) })
            }
        }
        LazyVerticalGrid(GridCells.Adaptive(44.dp), Modifier.fillMaxWidth().height(220.dp)) {
            items(EMOJI_CATS[cat].second) { e ->
                Text(e, fontSize = 26.sp, textAlign = TextAlign.Center, modifier = Modifier.clickable { onPick(e) }.padding(6.dp))
            }
        }
    }
}

/** Preview + gallery image button + free emoji field + categorized emoji picker. */
@Composable
fun IconEditor(icon: String, onIcon: (String) -> Unit) {
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) IconStore.import(ctx, uri)?.let { onIcon(it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { ActIcon(icon, 48.dp) }
            Spacer(Modifier.width(12.dp))
            OutlinedButton(onClick = {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }) { Text(stringResource(R.string.choose_image)) }
        }
        if (!icon.startsWith("img:")) {
            OutlinedTextField(icon, { onIcon(it.take(16)) }, label = { Text(stringResource(R.string.emoji)) }, singleLine = true)
        }
        EmojiPicker(onIcon)
    }
}
