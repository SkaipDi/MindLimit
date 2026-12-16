package app.mindlimit

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class BlockActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        val kind = intent.getIntExtra("kind", V_APP)
        val scopeId = intent.getStringExtra("scope") ?: ""
        val pkg = intent.getStringExtra("pkg") ?: ""
        val usedMin = (intent.getLongExtra("used", 0L) / 60_000).toInt()
        val allowed = intent.getIntExtra("allowed", 0)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goHome()
        })
        setContent {
            AppTheme {
                BlockScreen(kind, scopeId, pkg, usedMin, allowed, onHome = { goHome() }, onExtended = { finishAndRemoveTask() })
            }
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finishAndRemoveTask()
    }
}

@Composable
fun BlockScreen(
    kind: Int, scopeId: String, pkg: String, usedMin: Int, allowed: Int,
    onHome: () -> Unit, onExtended: () -> Unit
) {
    val ctx = LocalContext.current
    val p = remember { Prefs.get(ctx) }
    val scope = rememberCoroutineScope()
    val label = if (scopeId == "group") stringResource(R.string.group_label) else appLabel(ctx, pkg)
    var stage by remember { mutableIntStateOf(0) } // 0 blocked, 1 waiting, 2 form
    var remaining by remember { mutableIntStateOf(p.pauseSec) }
    var reason by remember { mutableStateOf("") }
    var mood by remember { mutableIntStateOf(0) }
    val left = p.extMax - p.extCount()

    LaunchedEffect(stage) {
        if (stage == 1) {
            remaining = p.pauseSec
            while (remaining > 0) { delay(1000); remaining-- }
            stage = 2
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(if (kind == V_NIGHT) "🌙" else "🛑", fontSize = 64.sp)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(if (kind == V_NIGHT) R.string.block_title_night else R.string.block_title_limit),
            style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        if (kind == V_NIGHT) Text(label, textAlign = TextAlign.Center)
        else Text(stringResource(R.string.block_used, label, usedMin, allowed), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Button(onClick = onHome, Modifier.fillMaxWidth().height(56.dp)) { Text(stringResource(R.string.block_home)) }
        Spacer(Modifier.height(16.dp))

        if (kind != V_NIGHT) {
            if (left <= 0) {
                Text(stringResource(R.string.block_no_more), textAlign = TextAlign.Center)
            } else when (stage) {
                0 -> TextButton(onClick = { stage = 1 }) { Text(stringResource(R.string.block_more)) }
                1 -> Text(stringResource(R.string.block_wait, remaining), textAlign = TextAlign.Center)
                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = reason, onValueChange = { reason = it },
                        label = { Text(stringResource(R.string.block_reason)) }, modifier = Modifier.fillMaxWidth()
                    )
                    Text(stringResource(R.string.block_mood))
                    MoodPicker(mood, { mood = it }, size = 44.dp)
                    Button(
                        enabled = reason.trim().length >= 5 && mood > 0,
                        onClick = {
                            scope.launch {
                                AppDb.get(ctx).dao().upsertEntry(
                                    MoodEntry(
                                        ts = System.currentTimeMillis(), mood = mood,
                                        note = ctx.getString(R.string.ext_note, label, reason.trim())
                                    )
                                )
                                WidgetUpdater.updateAll(ctx)
                                p.addBonus(scopeId, p.extMin)
                                p.incExt()
                                Toast.makeText(ctx, ctx.getString(R.string.block_extended, p.extMin), Toast.LENGTH_SHORT).show()
                                onExtended()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.block_extend, p.extMin)) }
                }
            }
        }
    }
}
