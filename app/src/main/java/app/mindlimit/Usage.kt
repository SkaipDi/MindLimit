package app.mindlimit

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.os.Process
import android.provider.Settings
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

const val V_NONE = 0
const val V_WARN = 1
const val V_APP = 2
const val V_GROUP = 3
const val V_NIGHT = 4

data class Verdict(val kind: Int, val scope: String, val usedMs: Long, val allowedMin: Int, val pkg: String)

object Usage {
    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        return ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName) ==
            AppOpsManager.MODE_ALLOWED
    }

    fun a11yEnabled(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(c, GuardService::class.java).flattenToString()
        return s.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun dayStart(offset: Int = 0): Long =
        LocalDate.now().minusDays(offset.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Foreground time (ms) of the given packages between start and end. */
    fun ms(c: Context, pkgs: Set<String>, start: Long, end: Long, fg: String?): Long {
        if (pkgs.isEmpty()) return 0L
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val events = usm.queryEvents(start, end)
        val e = UsageEvents.Event()
        val resumed = HashMap<String, Long>()
        var total = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            val p = e.packageName
            if (p !in pkgs) continue
            when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> resumed[p] = e.timeStamp
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED ->
                    resumed.remove(p)?.let { total += (e.timeStamp - it).coerceAtLeast(0L) }
            }
        }
        if (fg != null && fg in pkgs) resumed[fg]?.let { total += (end - it).coerceAtLeast(0L) }
        return total
    }

    fun todayMs(c: Context, pkgs: Set<String>, fg: String? = null): Long =
        ms(c, pkgs, dayStart(0), System.currentTimeMillis(), fg)
}

fun appLabel(c: Context, pkg: String): String = runCatching {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

object LimitChecker {
    fun inNight(p: Prefs): Boolean {
        val t = LocalTime.now()
        val now = t.hour * 60 + t.minute
        val s = p.nightStart
        val e = p.nightEnd
        return if (s <= e) now in s until e else now >= s || now < e
    }

    suspend fun check(c: Context, pkg: String): Verdict {
        val none = Verdict(V_NONE, "", 0, 0, pkg)
        val p = Prefs.get(c)
        val dao = AppDb.get(c).dao()
        val l = dao.limit(pkg) ?: return none
        if (p.nightEnabled && l.nightBlock && inNight(p)) return Verdict(V_NIGHT, "night", 0, 0, pkg)
        var warn: Verdict? = null
        if (l.limitMin > 0) {
            val allowed = l.limitMin + p.bonus(pkg)
            val used = Usage.todayMs(c, setOf(pkg), pkg)
            val v = Verdict(V_APP, pkg, used, allowed, pkg)
            if (used >= allowed * 60_000L) return v
            if (used >= allowed * 60_000L * 0.8) warn = v.copy(kind = V_WARN)
        }
        if (l.inGroup && p.groupLimitMin > 0) {
            val members = dao.limitsNow().filter { it.inGroup }.map { it.pkg }.toSet()
            val allowed = p.groupLimitMin + p.bonus("group")
            val used = Usage.todayMs(c, members, pkg)
            val v = Verdict(V_GROUP, "group", used, allowed, pkg)
            if (used >= allowed * 60_000L) return v
            if (warn == null && used >= allowed * 60_000L * 0.8) warn = v.copy(kind = V_WARN)
        }
        return warn ?: none
    }
}
