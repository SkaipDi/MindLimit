package app.mindlimit

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

object WidgetUpdater {
    const val ACTION_MIDNIGHT = "app.mindlimit.WIDGET_MIDNIGHT"

    suspend fun updateAll(c: Context) {
        val m = AppWidgetManager.getInstance(c)
        val ids = m.getAppWidgetIds(ComponentName(c, MoodWidget::class.java))
        if (ids.isNotEmpty()) render(c, m, ids)
    }

    private fun midnightPi(c: Context) = PendingIntent.getBroadcast(
        c, 77, Intent(c, MoodWidget::class.java).setAction(ACTION_MIDNIGHT),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun scheduleMidnight(c: Context) {
        val t = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 1000
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, midnightPi(c))
    }

    fun cancelMidnight(c: Context) {
        c.getSystemService(AlarmManager::class.java).cancel(midnightPi(c))
    }

    private fun showEmoji(v: RemoteViews, s: String) {
        v.setViewVisibility(R.id.w_emoji, View.VISIBLE)
        v.setTextViewText(R.id.w_emoji, s)
    }

    suspend fun render(c: Context, m: AppWidgetManager, ids: IntArray) {
        val p = Prefs.get(c)
        val e = AppDb.get(c).dao().latestSince(Usage.dayStart(0))
        val v = RemoteViews(c.packageName, R.layout.widget_mood)
        v.setViewVisibility(R.id.w_emoji, View.GONE)
        v.setViewVisibility(R.id.w_image, View.GONE)
        if (e == null) {
            v.setInt(R.id.w_root, "setBackgroundResource", R.drawable.widget_bg_empty)
            v.setTextViewText(R.id.w_label, c.getString(R.string.widget_empty))
            v.setTextColor(R.id.w_label, android.graphics.Color.WHITE)
            showEmoji(v, "?")
            v.setTextViewText(R.id.w_time, "")
        } else {
            v.setInt(R.id.w_root, "setBackgroundResource", R.drawable.widget_bg)
            v.setTextViewText(R.id.w_label, c.getString(R.string.widget_label))
            val hide = p.widgetHide
            v.setTextColor(R.id.w_label, if (hide) 0xFFBDBDBD.toInt() else p.moodColor(e.mood).toArgb())
            val icon = if (hide) "📝" else p.moodIcon(e.mood)
            if (icon.startsWith("img:")) {
                val bmp = runCatching { BitmapFactory.decodeFile(IconStore.file(c, icon).path) }.getOrNull()
                if (bmp != null) {
                    v.setViewVisibility(R.id.w_image, View.VISIBLE)
                    v.setImageViewBitmap(R.id.w_image, bmp)
                } else showEmoji(v, "❔")
            } else showEmoji(v, icon)
            v.setTextViewText(R.id.w_time, DateFormat.getTimeFormat(c).format(Date(e.ts)))
        }
        val pi = PendingIntent.getActivity(
            c, 0, Intent(c, WidgetPickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        v.setOnClickPendingIntent(R.id.w_root, pi)
        ids.forEach { m.updateAppWidget(it, v) }
    }
}

class MoodWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        val pr = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetUpdater.render(c, m, ids)
                WidgetUpdater.scheduleMidnight(c)
            } finally { pr.finish() }
        }
    }

    override fun onReceive(c: Context, i: Intent) {
        if (i.action == WidgetUpdater.ACTION_MIDNIGHT) {
            val pr = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    WidgetUpdater.updateAll(c)
                    WidgetUpdater.scheduleMidnight(c)
                } finally { pr.finish() }
            }
        } else super.onReceive(c, i)
    }

    override fun onDisabled(c: Context) {
        WidgetUpdater.cancelMidnight(c)
    }
}

/** Small dialog-like screen opened by tapping the widget: pick a mood, it is saved instantly. */
class WidgetPickActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        enableEdgeToEdge()
        setContent {
            AppTheme(surface = false) {
                PickOverlay(
                    onClose = { finish() },
                    onDetails = { id ->
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                .putExtra("entry_id", id)
                        )
                        finish()
                    }
                )
            }
        }
    }
}

@Composable
private fun PickOverlay(onClose: () -> Unit, onDetails: (Long) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<MoodEntry?>(null) }
    LaunchedEffect(saved) {
        if (saved != null) { delay(4000); onClose() }
    }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable { onClose() },
        contentAlignment = Alignment.Center
    ) {
        Card(onClick = {}, modifier = Modifier.padding(24.dp).fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val s = saved
                if (s == null) {
                    Text(stringResource(R.string.how_are_you), fontWeight = FontWeight.Bold)
                    MoodPicker(0, { m ->
                        scope.launch {
                            val e = MoodEntry(ts = System.currentTimeMillis(), mood = m)
                            val id = AppDb.get(ctx).dao().upsertEntry(e)
                            saved = e.copy(id = id)
                            WidgetUpdater.updateAll(ctx)
                        }
                    })
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        MoodIcon(s.mood, 40.dp)
                        Text(stringResource(R.string.widget_saved), fontWeight = FontWeight.Bold)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onDetails(s.id) }) { Text(stringResource(R.string.widget_details)) }
                        TextButton(onClick = onClose) { Text(stringResource(R.string.done)) }
                    }
                }
            }
        }
    }
}
