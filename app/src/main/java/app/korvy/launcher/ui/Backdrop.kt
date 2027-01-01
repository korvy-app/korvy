package app.korvy.launcher.ui

import android.app.Activity
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.function.Consumer

/**
 * Blurs what is behind the launcher window (the wallpaper) while [on], using Android 12's cross-window blur, the same
 * effect the system uses behind its own panels. Returns whether the blur is showing: false before Android 12, when the
 * phone turns cross-window blur off (battery saver, some low-memory or "reduce effects" settings), or when not [on].
 */
@Composable
fun rememberBackdropBlur(on: Boolean, animations: Boolean): Boolean {
    if (Build.VERSION.SDK_INT < 31) return false
    val activity = LocalContext.current as? Activity ?: return false
    var supported by remember { mutableStateOf(activity.windowManager.isCrossWindowBlurEnabled) }
    DisposableEffect(activity) {
        val listener = Consumer<Boolean> { supported = it }
        activity.windowManager.addCrossWindowBlurEnabledListener(activity.mainExecutor, listener)
        onDispose {
            activity.windowManager.removeCrossWindowBlurEnabledListener(listener)
            activity.window.setBackgroundBlurRadius(0)
        }
    }
    val active = on && supported
    // Animated in an effect, not read in composition, so the screen doesn't recompose on every frame of the fade.
    val radius = remember { Animatable(0f) }
    LaunchedEffect(active, animations) {
        val target = if (active) Glass.BLUR_PX.toFloat() else 0f
        if (animations) radius.animateTo(target, tween(220)) { activity.window.setBackgroundBlurRadius(value.toInt()) }
        else radius.snapTo(target)
        activity.window.setBackgroundBlurRadius(target.toInt())
    }
    return active
}
