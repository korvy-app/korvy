package app.korvy.launcher.ui

import android.app.Activity
import android.os.Build
import android.view.WindowManager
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
            activity.blurBehind(0)
        }
    }
    val active = on && supported
    // Animated in an effect, not read in composition, so the screen doesn't recompose on every frame of the fade.
    val radius = remember { Animatable(0f) }
    LaunchedEffect(active, animations) {
        val target = if (active) Glass.BLUR_PX.toFloat() else 0f
        if (animations) radius.animateTo(target, tween(220)) { activity.blurBehind(value.toInt()) }
        else radius.snapTo(target)
        activity.blurBehind(target.toInt())
    }
    return active
}

/**
 * "Blur behind" rather than Window.setBackgroundBlurRadius: the background blur only works on translucent windows
 * and the launcher's window is opaque (it only shows the wallpaper). Behind a full-screen window the two look the same.
 */
private fun Activity.blurBehind(px: Int) {
    if (Build.VERSION.SDK_INT < 31) return
    val lp = window.attributes
    val flagOn = lp.flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND != 0
    if (px > 0 == flagOn && lp.blurBehindRadius == px) return
    // With a fully clear dim the system marks the blur layer invisible and skips it, so dim by a barely visible 1%.
    val flags = WindowManager.LayoutParams.FLAG_BLUR_BEHIND or WindowManager.LayoutParams.FLAG_DIM_BEHIND
    lp.flags = if (px > 0) lp.flags or flags else lp.flags and flags.inv()
    lp.dimAmount = if (px > 0) 0.01f else 0f
    lp.blurBehindRadius = px
    window.attributes = lp
}
