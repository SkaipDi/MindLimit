package app.mindlimit

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class GuardService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val handler = Handler(Looper.getMainLooper())
    private var current: String? = null
    private var lastBlock = 0L
    private var imePkgs: Set<String> = emptySet()

    private val tick = object : Runnable {
        override fun run() {
            current?.let { evaluate(it) }
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        imePkgs = getSystemService(InputMethodManager::class.java).enabledInputMethodList
            .map { it.packageName }.toSet()
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 5_000)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) { current = null; return }
        if (pkg == "com.android.systemui" || pkg in imePkgs) return
        current = pkg
        evaluate(pkg)
    }

    private fun evaluate(pkg: String) {
        scope.launch {
            val v = runCatching { LimitChecker.check(applicationContext, pkg) }.getOrNull() ?: return@launch
            handler.post { if (current == pkg) act(v) }
        }
    }

    private fun act(v: Verdict) {
        when (v.kind) {
            V_APP, V_GROUP, V_NIGHT -> block(v)
            V_WARN -> {
                val p = Prefs.get(this)
                if (p.warnEnabled && !p.warned(v.scope)) {
                    p.markWarned(v.scope)
                    Notifier.warn(this, v)
                }
            }
        }
    }

    private fun block(v: Verdict) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBlock < 2_000) return
        lastBlock = now
        startActivity(
            Intent(this, BlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra("kind", v.kind).putExtra("scope", v.scope).putExtra("pkg", v.pkg)
                .putExtra("used", v.usedMs).putExtra("allowed", v.allowedMin)
        )
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        super.onDestroy()
    }
}
