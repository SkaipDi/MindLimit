package app.mindlimit

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import kotlin.reflect.KProperty

@Entity(tableName = "activities")
data class ActivityItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val builtinKey: String? = null,
    val icon: String,
    val position: Int = 0,
    val archived: Boolean = false,
)

@Entity(tableName = "entries")
data class MoodEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val mood: Int,
    val intensity: Int? = null,
    val activityIds: String = "",
    val note: String = "",
    val triggerText: String = "",
    val impulsivity: Int? = null,
    val sleepHours: Float? = null,
    val dissociation: Boolean = false,
    val selfHarm: Boolean = false,
) {
    fun actIds(): List<Long> = activityIds.split(",").mapNotNull { it.toLongOrNull() }
}

@Entity(tableName = "limits")
data class AppLimit(
    @PrimaryKey val pkg: String,
    val label: String,
    val limitMin: Int = 30,
    val inGroup: Boolean = true,
    val nightBlock: Boolean = true,
)

@Entity(tableName = "reminders")
data class Reminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: Int, // 0 = mood, 1 = medication
    val label: String,
    val minute: Int,
    val enabled: Boolean = true,
)

@Dao
interface AppDao {
    @Query("SELECT * FROM entries ORDER BY ts DESC") fun entries(): Flow<List<MoodEntry>>
    @Query("SELECT * FROM entries ORDER BY ts") suspend fun entriesNow(): List<MoodEntry>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertEntry(e: MoodEntry): Long
    @Delete suspend fun deleteEntry(e: MoodEntry)
    @Query("SELECT * FROM entries WHERE id = :id") suspend fun entry(id: Long): MoodEntry?
    @Query("SELECT * FROM entries WHERE ts >= :since ORDER BY ts DESC LIMIT 1") suspend fun latestSince(since: Long): MoodEntry?
    @Query("DELETE FROM entries") suspend fun clearEntries()

    @Query("SELECT * FROM activities ORDER BY position, id") fun activitiesFlow(): Flow<List<ActivityItem>>
    @Query("SELECT * FROM activities") suspend fun allActivities(): List<ActivityItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertActivity(a: ActivityItem): Long
    @Query("DELETE FROM activities") suspend fun clearActivities()

    @Query("SELECT * FROM limits ORDER BY label") fun limits(): Flow<List<AppLimit>>
    @Query("SELECT * FROM limits") suspend fun limitsNow(): List<AppLimit>
    @Query("SELECT * FROM limits WHERE pkg = :pkg") suspend fun limit(pkg: String): AppLimit?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertLimit(l: AppLimit)
    @Query("DELETE FROM limits WHERE pkg = :pkg") suspend fun deleteLimit(pkg: String)
    @Query("DELETE FROM limits") suspend fun clearLimits()

    @Query("SELECT * FROM reminders ORDER BY minute") fun remindersFlow(): Flow<List<Reminder>>
    @Query("SELECT * FROM reminders") suspend fun remindersNow(): List<Reminder>
    @Query("SELECT * FROM reminders WHERE id = :id") suspend fun reminder(id: Long): Reminder?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertReminder(r: Reminder): Long
    @Delete suspend fun deleteReminder(r: Reminder)
    @Query("DELETE FROM reminders") suspend fun clearReminders()
}

@Database(
    entities = [ActivityItem::class, MoodEntry::class, AppLimit::class, Reminder::class],
    version = 1, exportSchema = false
)
abstract class AppDb : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var inst: AppDb? = null
        fun get(c: Context): AppDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(c.applicationContext, AppDb::class.java, "mindlimit.db")
                .build().also { inst = it }
        }
    }
}

class IntPref(private val sp: SharedPreferences, private val key: String, def: Int) {
    private val st = mutableIntStateOf(sp.getInt(key, def))
    operator fun getValue(t: Any?, p: KProperty<*>): Int = st.intValue
    operator fun setValue(t: Any?, p: KProperty<*>, v: Int) { st.intValue = v; sp.edit().putInt(key, v).apply() }
}

class BoolPref(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    private val st = mutableStateOf(sp.getBoolean(key, def))
    operator fun getValue(t: Any?, p: KProperty<*>): Boolean = st.value
    operator fun setValue(t: Any?, p: KProperty<*>, v: Boolean) { st.value = v; sp.edit().putBoolean(key, v).apply() }
}

class StrPref(private val sp: SharedPreferences, private val key: String, def: String) {
    private val st = mutableStateOf(sp.getString(key, def) ?: def)
    operator fun getValue(t: Any?, p: KProperty<*>): String = st.value
    operator fun setValue(t: Any?, p: KProperty<*>, v: String) { st.value = v; sp.edit().putString(key, v).apply() }
}

class Prefs private constructor(c: Context) {
    private val sp = c.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var seeded by BoolPref(sp, "seeded", false)
    var language by StrPref(sp, "lang", "")
    var themeMode by IntPref(sp, "themeMode", 0)          // 0 system, 1 light, 2 dark
    var dynamicColor by BoolPref(sp, "dynamic", false)
    var accent by IntPref(sp, "accent", 0xFF6C63FF.toInt())
    var mc1 by IntPref(sp, "mc1", 0xFFE57373.toInt())
    var mc2 by IntPref(sp, "mc2", 0xFFFFB74D.toInt())
    var mc3 by IntPref(sp, "mc3", 0xFFFFD54F.toInt())
    var mc4 by IntPref(sp, "mc4", 0xFFAED581.toInt())
    var mc5 by IntPref(sp, "mc5", 0xFF66BB6A.toInt())
    var mi1 by StrPref(sp, "mi1", "")
    var mi2 by StrPref(sp, "mi2", "")
    var mi3 by StrPref(sp, "mi3", "")
    var mi4 by StrPref(sp, "mi4", "")
    var mi5 by StrPref(sp, "mi5", "")
    var widgetHide by BoolPref(sp, "wHide", false)

    var groupLimitMin by IntPref(sp, "groupLimit", 90)
    var pauseSec by IntPref(sp, "pauseSec", 30)
    var extMin by IntPref(sp, "extMin", 5)
    var extMax by IntPref(sp, "extMax", 2)
    var warnEnabled by BoolPref(sp, "warn", true)
    var nightEnabled by BoolPref(sp, "night", false)
    var nightStart by IntPref(sp, "nightStart", 23 * 60)
    var nightEnd by IntPref(sp, "nightEnd", 7 * 60)

    var lockEnabled by BoolPref(sp, "lock", false)
    var showIntensity by BoolPref(sp, "fIntensity", true)
    var showTrigger by BoolPref(sp, "fTrigger", true)
    var showImpulsivity by BoolPref(sp, "fImpulsivity", true)
    var showSleep by BoolPref(sp, "fSleep", true)
    var showDissociation by BoolPref(sp, "fDiss", false)
    var showSelfHarm by BoolPref(sp, "fSelfHarm", false)

    var c1n by StrPref(sp, "c1n", "")
    var c1p by StrPref(sp, "c1p", "")
    var c2n by StrPref(sp, "c2n", "")
    var c2p by StrPref(sp, "c2p", "")

    fun moodColor(m: Int): Color = Color(when (m) { 1 -> mc1; 2 -> mc2; 3 -> mc3; 4 -> mc4; else -> mc5 })
    fun moodIcon(m: Int): String {
        val v = when (m) { 1 -> mi1; 2 -> mi2; 3 -> mi3; 4 -> mi4; else -> mi5 }
        return v.ifEmpty { MOOD_EMOJI[m - 1] }
    }
    fun setMoodIcon(m: Int, v: String) { when (m) { 1 -> mi1 = v; 2 -> mi2 = v; 3 -> mi3 = v; 4 -> mi4 = v; else -> mi5 = v } }
    fun setMoodColor(m: Int, v: Int) { when (m) { 1 -> mc1 = v; 2 -> mc2 = v; 3 -> mc3 = v; 4 -> mc4 = v; else -> mc5 = v } }

    private fun day() = LocalDate.now().toString()
    fun bonus(scope: String): Int = sp.getInt("bonus:${day()}:$scope", 0)
    fun addBonus(scope: String, min: Int) { sp.edit().putInt("bonus:${day()}:$scope", bonus(scope) + min).apply() }
    fun extCount(): Int = sp.getInt("ext:${day()}", 0)
    fun incExt() { sp.edit().putInt("ext:${day()}", extCount() + 1).apply() }
    fun warned(scope: String): Boolean = sp.getBoolean("warn:${day()}:$scope", false)
    fun markWarned(scope: String) { sp.edit().putBoolean("warn:${day()}:$scope", true).apply() }

    companion object {
        @Volatile private var i: Prefs? = null
        fun get(c: Context): Prefs = i ?: synchronized(this) { i ?: Prefs(c).also { i = it } }
    }
}
