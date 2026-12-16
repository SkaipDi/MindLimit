package app.mindlimit

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/** Saves the stack trace of a crash and shows it on the next launch (plain Views, no Compose). */
object CrashReport {
    private fun file(c: Context) = File(c.filesDir, "crash.txt")

    fun install(c: Context) {
        val app = c.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                file(app).writeText("Thread: ${t.name}\n$sw")
            }
            prev?.uncaughtException(t, e)
        }
    }

    fun pending(c: Context): String? = file(c).takeIf { it.exists() }?.readText()
    fun clear(c: Context) { file(c).delete() }

    fun show(a: Activity, text: String) {
        val tv = TextView(a).apply { this.text = text; textSize = 11f; setTextIsSelectable(true); setPadding(24, 24, 24, 24) }
        val copy = Button(a).apply {
            this.text = "Copy"
            setOnClickListener { a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("crash", text)) }
        }
        val share = Button(a).apply {
            this.text = "Share"
            setOnClickListener {
                a.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            }
        }
        val go = Button(a).apply { this.text = "Continue"; setOnClickListener { clear(a); a.recreate() } }
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            addView(copy); addView(share); addView(go); addView(tv)
        }
        a.setContentView(ScrollView(a).apply { fitsSystemWindows = true; addView(col) })
    }
}
