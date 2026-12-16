package app.mindlimit

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.ZoneId

object Reminders {
    const val CH_REMIND = "remind"
    const val CH_LIMIT = "limit"

    fun createChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, c.getString(R.string.ch_remind), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_LIMIT, c.getString(R.string.ch_limit), NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun nextTrigger(minute: Int): Long {
        val now = LocalDateTime.now()
        var t = now.toLocalDate().atTime(minute / 60, minute % 60)
        if (!t.isAfter(now)) t = t.plusDays(1)
        return t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun pi(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(
        c, id.toInt(), Intent(c, ReminderReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(c: Context, r: Reminder) {
        val am = c.getSystemService(AlarmManager::class.java)
        if (r.enabled) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger(r.minute), pi(c, r.id))
        else am.cancel(pi(c, r.id))
    }

    fun cancel(c: Context, id: Long) {
        c.getSystemService(AlarmManager::class.java).cancel(pi(c, id))
    }

    suspend fun rescheduleAll(c: Context) {
        AppDb.get(c).dao().remindersNow().forEach { schedule(c, it) }
    }
}

object Notifier {
    private fun open(c: Context) = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun reminder(c: Context, r: Reminder) {
        val title = if (r.kind == 1) c.getString(R.string.remind_med_title) else c.getString(R.string.app_name)
        val text = if (r.kind == 1) r.label else c.getString(R.string.remind_mood)
        val n = NotificationCompat.Builder(c, Reminders.CH_REMIND)
            .setSmallIcon(R.drawable.ic_notif).setContentTitle(title).setContentText(text)
            .setContentIntent(open(c)).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(1000 + r.id.toInt(), n)
    }

    fun warn(c: Context, v: Verdict) {
        val label = if (v.scope == "group") c.getString(R.string.group_label) else appLabel(c, v.pkg)
        val text = c.getString(R.string.warn_text, label, (v.usedMs / 60_000).toInt(), v.allowedMin)
        val n = NotificationCompat.Builder(c, Reminders.CH_LIMIT)
            .setSmallIcon(R.drawable.ic_notif).setContentTitle(c.getString(R.string.warn_title)).setContentText(text)
            .setContentIntent(open(c)).setAutoCancel(true).build()
        c.getSystemService(NotificationManager::class.java).notify(v.scope.hashCode(), n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val r = AppDb.get(c).dao().reminder(id)
                if (r != null && r.enabled) {
                    Notifier.reminder(c, r)
                    Reminders.schedule(c, r)
                }
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Reminders.rescheduleAll(c)
                WidgetUpdater.updateAll(c)
                WidgetUpdater.scheduleMidnight(c)
            } finally { pending.finish() }
        }
    }
}
