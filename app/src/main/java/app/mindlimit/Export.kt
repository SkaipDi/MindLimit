package app.mindlimit

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Export {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dFmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val tFmt = DateTimeFormatter.ofPattern("HH:mm")

    private fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    suspend fun csvBytes(c: Context): ByteArray {
        val d = AppDb.get(c).dao()
        val names = d.allActivities().associate { it.id to actName(c, it) }
        val sb = StringBuilder("\uFEFFdate,time,mood_1_to_5,intensity,activities,trigger,impulsivity_0_10,sleep_hours,dissociation,self_harm_thoughts,note\n")
        d.entriesNow().forEach { e ->
            val z = Instant.ofEpochMilli(e.ts).atZone(zone)
            sb.append(z.format(dFmt)).append(',').append(z.format(tFmt)).append(',').append(e.mood).append(',')
                .append(e.intensity ?: "").append(',')
                .append(q(e.actIds().mapNotNull { names[it] }.joinToString("; "))).append(',')
                .append(q(e.triggerText)).append(',').append(e.impulsivity ?: "").append(',')
                .append(e.sleepHours ?: "").append(',').append(if (e.dissociation) 1 else 0).append(',')
                .append(if (e.selfHarm) 1 else 0).append(',').append(q(e.note)).append('\n')
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    suspend fun pdfBytes(c: Context): ByteArray {
        val d = AppDb.get(c).dao()
        val names = d.allActivities().associate { it.id to actName(c, it) }
        val entries = d.entriesNow()
        val doc = PdfDocument()
        val paint = Paint().apply { textSize = 10f }
        val bold = Paint().apply { textSize = 14f; isFakeBoldText = true }
        var n = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create())
        var y = 40f
        fun line(t: String, p: Paint = paint) {
            if (y > 800f) {
                doc.finishPage(page); n++
                page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); y = 40f
            }
            page.canvas.drawText(t, 40f, y, p); y += if (p === bold) 20f else 14f
        }
        line(c.getString(R.string.pdf_title), bold)
        if (entries.isNotEmpty()) {
            line(c.getString(R.string.pdf_summary, entries.size, "%.2f".format(entries.map { it.mood }.average())))
        }
        y += 8f
        entries.forEach { e ->
            val z = Instant.ofEpochMilli(e.ts).atZone(zone)
            val acts = e.actIds().mapNotNull { names[it] }.joinToString(", ")
            line("${z.format(dFmt)} ${z.format(tFmt)}   ${e.mood}/5   $acts".take(100))
            val extra = buildList {
                e.intensity?.let { add("intensity $it/10") }
                e.impulsivity?.let { add("impulsivity $it/10") }
                e.sleepHours?.let { add("sleep ${it}h") }
                if (e.triggerText.isNotBlank()) add("trigger: ${e.triggerText}")
                if (e.dissociation) add("dissociation")
                if (e.selfHarm) add("self-harm thoughts")
            }.joinToString("; ")
            if (extra.isNotBlank()) extra.chunked(95).forEach { line("    $it") }
            if (e.note.isNotBlank()) e.note.replace("\n", " ").chunked(95).forEach { line("    $it") }
            y += 4f
        }
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        doc.writeTo(out)
        doc.close()
        return out.toByteArray()
    }

    suspend fun backupBytes(c: Context): ByteArray {
        val d = AppDb.get(c).dao()
        val o = JSONObject().put("version", 1)
        o.put("activities", JSONArray().also { arr ->
            d.allActivities().forEach { a ->
                val j = JSONObject().put("id", a.id).put("name", a.name)
                    .put("key", a.builtinKey ?: JSONObject.NULL).put("icon", a.icon)
                    .put("pos", a.position).put("archived", a.archived)
                if (a.icon.startsWith("img:")) {
                    val f = IconStore.file(c, a.icon)
                    if (f.exists()) j.put("b64", Base64.encodeToString(f.readBytes(), Base64.NO_WRAP))
                }
                arr.put(j)
            }
        })
        o.put("entries", JSONArray().also { arr ->
            d.entriesNow().forEach { e ->
                arr.put(JSONObject().put("id", e.id).put("ts", e.ts).put("mood", e.mood)
                    .put("intensity", e.intensity ?: JSONObject.NULL).put("acts", e.activityIds)
                    .put("note", e.note).put("trigger", e.triggerText)
                    .put("imp", e.impulsivity ?: JSONObject.NULL)
                    .put("sleep", e.sleepHours?.toDouble() ?: JSONObject.NULL)
                    .put("diss", e.dissociation).put("sh", e.selfHarm))
            }
        })
        o.put("limits", JSONArray().also { arr ->
            d.limitsNow().forEach { l ->
                arr.put(JSONObject().put("pkg", l.pkg).put("label", l.label).put("min", l.limitMin)
                    .put("group", l.inGroup).put("night", l.nightBlock))
            }
        })
        o.put("reminders", JSONArray().also { arr ->
            d.remindersNow().forEach { r ->
                arr.put(JSONObject().put("kind", r.kind).put("label", r.label).put("minute", r.minute).put("on", r.enabled))
            }
        })
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    suspend fun restore(c: Context, bytes: ByteArray) {
        val o = JSONObject(String(bytes, Charsets.UTF_8))
        val d = AppDb.get(c).dao()
        d.remindersNow().forEach { Reminders.cancel(c, it.id) }
        d.clearEntries(); d.clearActivities(); d.clearLimits(); d.clearReminders()
        val acts = o.getJSONArray("activities")
        for (i in 0 until acts.length()) {
            val j = acts.getJSONObject(i)
            val icon = j.getString("icon")
            if (j.has("b64") && icon.startsWith("img:")) {
                IconStore.file(c, icon).writeBytes(Base64.decode(j.getString("b64"), Base64.NO_WRAP))
            }
            d.upsertActivity(ActivityItem(
                id = j.getLong("id"), name = j.getString("name"),
                builtinKey = if (j.isNull("key")) null else j.getString("key"),
                icon = icon, position = j.getInt("pos"), archived = j.getBoolean("archived")
            ))
        }
        val es = o.getJSONArray("entries")
        for (i in 0 until es.length()) {
            val j = es.getJSONObject(i)
            d.upsertEntry(MoodEntry(
                id = j.getLong("id"), ts = j.getLong("ts"), mood = j.getInt("mood"),
                intensity = if (j.isNull("intensity")) null else j.getInt("intensity"),
                activityIds = j.getString("acts"), note = j.getString("note"), triggerText = j.getString("trigger"),
                impulsivity = if (j.isNull("imp")) null else j.getInt("imp"),
                sleepHours = if (j.isNull("sleep")) null else j.getDouble("sleep").toFloat(),
                dissociation = j.getBoolean("diss"), selfHarm = j.getBoolean("sh")
            ))
        }
        val ls = o.getJSONArray("limits")
        for (i in 0 until ls.length()) {
            val j = ls.getJSONObject(i)
            d.upsertLimit(AppLimit(j.getString("pkg"), j.getString("label"), j.getInt("min"), j.getBoolean("group"), j.getBoolean("night")))
        }
        val rs = o.getJSONArray("reminders")
        for (i in 0 until rs.length()) {
            val j = rs.getJSONObject(i)
            val r = Reminder(kind = j.getInt("kind"), label = j.getString("label"), minute = j.getInt("minute"), enabled = j.getBoolean("on"))
            val id = d.upsertReminder(r)
            Reminders.schedule(c, r.copy(id = id))
        }
        WidgetUpdater.updateAll(c)
    }
}
