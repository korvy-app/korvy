package app.korvy.launcher.ui

import android.os.Build
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Whether animations are on (Settings → Animations; default depends on the device tier). */
val LocalAnimations = staticCompositionLocalOf { true }

/** Liquid glass style (Settings → Look and feel). */
val LocalGlass = staticCompositionLocalOf { false }

/** Whether the background behind the window is blurred right now (glass style, with the drawer or a folder open).
 *  Panels over a blur can be more see-through and still read well. */
val LocalBackdropBlurred = staticCompositionLocalOf { false }

/**
 * A panel's background: [classic] in the normal style; in the glass style a see-through frosted fill, lighter at the
 * top like light falling on glass, with a thin bright rim that fades along the edge.
 */
@Composable
fun Modifier.panel(shape: Shape, classic: Color, glassTint: Color = Color.White, solidWithoutBlur: Boolean = false): Modifier =
    if (!LocalGlass.current) clip(shape).background(classic)
    // A large panel over content that isn't blurred (no blur on this phone) keeps the classic fill, or what's behind
    // shows through sharp and the text is hard to read; it still gets the glass edge.
    else if (solidWithoutBlur && !LocalBackdropBlurred.current) clip(shape).background(classic).border(1.dp, Glass.rim, shape)
    else clip(shape)
        .background(Brush.verticalGradient(listOf(glassTint.copy(alpha = 0.24f), glassTint.copy(alpha = 0.10f))))
        .border(1.dp, Glass.rim, shape)

object Glass {
    /** The glass edge: bright at the top left where the light catches it, faint along the sides, a soft glint at the bottom. */
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = 0.60f), 0.35f to Color.White.copy(alpha = 0.12f),
        0.75f to Color.White.copy(alpha = 0.06f), 1f to Color.White.copy(alpha = 0.30f),
    )
    /** Behind the app drawer: see-through over a blurred background, darker where nothing is blurred so text still reads. */
    fun drawerScrim(blurred: Boolean) = if (blurred) Color(0x80101418) else Color(0xB3101418)
    /** Behind an open folder. */
    fun folderScrim(blurred: Boolean) = if (blurred) Color.Black.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.35f)
    /** Blur radius for the background behind the drawer and folders, in pixels. */
    const val BLUR_PX = 90
}

/** Animation specs that collapse to an instant change when animations are off. */
object Motion {
    fun <T> spring(on: Boolean): FiniteAnimationSpec<T> =
        if (on) spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow) else snap()
    fun fade(on: Boolean, millis: Int = 220): FiniteAnimationSpec<Float> = if (on) tween(millis) else snap()
}

@Composable
fun LauncherTheme(animations: Boolean, glass: Boolean = false, content: @Composable () -> Unit) {
    // Always dark: text and icons sit over wallpapers, and dark surfaces read best on top of photos.
    val scheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(LocalContext.current)
    else darkColorScheme(primary = Color(0xFF9AD1D4), secondary = Color(0xFFCCDBDC))
    CompositionLocalProvider(LocalAnimations provides animations, LocalGlass provides glass) {
        MaterialTheme(colorScheme = scheme) {
            // Screens draw their own backgrounds (no Surface), so set the default text colour here.
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface, content = content)
        }
    }
}
