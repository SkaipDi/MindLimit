package app.mindlimit

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

private fun onColor(c: Color) = if (c.luminance() > 0.5f) Color.Black else Color.White

@Composable
fun AppTheme(surface: Boolean = true, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val p = Prefs.get(ctx)
    val dark = when (p.themeMode) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    val accent = Color(p.accent)
    val scheme = if (p.dynamicColor) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        val bg = if (dark) Color(0xFF121212) else Color(0xFFFFFBFE)
        val cont = accent.copy(alpha = 0.22f).compositeOver(bg)
        if (dark) darkColorScheme(
            primary = accent, onPrimary = onColor(accent), primaryContainer = cont,
            onPrimaryContainer = Color.White, secondary = accent, background = bg, surface = bg
        ) else lightColorScheme(
            primary = accent, onPrimary = onColor(accent), primaryContainer = cont,
            onPrimaryContainer = Color.Black, secondary = accent, background = bg, surface = bg
        )
    }
    val view = LocalView.current
    SideEffect {
        val w = view.context.findActivity()?.window
        if (w != null) {
            val ic = WindowCompat.getInsetsController(w, view)
            ic.isAppearanceLightStatusBars = !dark
            ic.isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme) {
        if (surface) Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, content = content) else content()
    }
}
