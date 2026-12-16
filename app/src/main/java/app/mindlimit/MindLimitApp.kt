package app.mindlimit

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MindLimitApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReport.install(this)
        Reminders.createChannels(this)
        CoroutineScope(Dispatchers.IO).launch {
            val p = Prefs.get(this@MindLimitApp)
            val d = AppDb.get(this@MindLimitApp).dao()
            if (!p.seeded) {
                listOf(
                    "sleep" to "😴", "sport" to "🏃", "food" to "🍽️", "social" to "👥",
                    "work" to "💼", "walk" to "🚶", "meds" to "💊", "conflict" to "⚡"
                ).forEachIndexed { i, (k, e) ->
                    d.upsertActivity(ActivityItem(name = k, builtinKey = k, icon = e, position = i))
                }
                d.upsertReminder(Reminder(kind = 0, label = "", minute = 12 * 60))
                d.upsertReminder(Reminder(kind = 0, label = "", minute = 21 * 60))
                p.seeded = true
            }
            Reminders.rescheduleAll(this@MindLimitApp)
        }
    }
}
