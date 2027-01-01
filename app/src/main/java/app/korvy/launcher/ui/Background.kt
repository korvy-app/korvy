package app.korvy.launcher.ui

import android.graphics.Bitmap
import android.os.Build
import android.os.PowerManager
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.korvy.launcher.core.slideshowIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.korvy.launcher.data.Backgrounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The user's own background, or nothing (the system wallpaper shows through). With the slideshow on, images
 * crossfade every [minutes]; it only runs while the home screen is visible and not in battery saver.
 */
@Composable
fun LauncherBackground(files: List<File>, slideshow: Boolean, minutes: Int, parallax: (() -> Float)? = null, blur: () -> Float = { 0f }) {
    val animations = LocalAnimations.current
    if (files.isNotEmpty()) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        // The picture follows the clock (which slot of the interval we're in), not a countdown: a countdown
        // restarts every time the home screen is left, so with frequent app switching it never advanced.
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        if (slideshow && files.size > 1) LaunchedEffect(files.size, minutes) {
            val power = context.getSystemService(PowerManager::class.java)
            val period = minutes * 60_000L
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    // Battery saver: keep the current picture until battery saver is off.
                    if (!power.isPowerSaveMode) now = System.currentTimeMillis()
                    delay(period - System.currentTimeMillis() % period + 50) // wake just after the next switch
                }
            }
        }
        val index = if (slideshow && files.size > 1) slideshowIndex(now, minutes, files.size) else 0
        val file = files[index.coerceIn(0, files.lastIndex)]
        Crossfade(targetState = file, animationSpec = Motion.fade(animations, 1500), label = "background") { f ->
            val bmp by produceState<Bitmap?>(null, f) { value = withContext(Dispatchers.IO) { Backgrounds.load(f) } }
            bmp?.let {
                Image(it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        // Parallax: the picture is shown 10% larger and slides a little as the home pages are swiped
                        // (read in the draw phase, so swiping never recomposes).
                        if (parallax != null) {
                            scaleX = PARALLAX_SCALE; scaleY = PARALLAX_SCALE
                            translationX = (0.5f - parallax()) * size.width * (PARALLAX_SCALE - 1f)
                        }
                        // Glass style: blurred behind the app drawer and folders (the wallpaper gets the window blur instead).
                        val r = blur()
                        renderEffect = if (r > 0.5f && Build.VERSION.SDK_INT >= 31) BlurEffect(r, r, TileMode.Clamp) else null
                    })
            }
        }
    }
    // Soft shading top and bottom keeps the clock and labels readable on any picture.
    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.35f), 0.25f to Color.Transparent,
                0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.5f),
            )
        )
    )
}

private const val PARALLAX_SCALE = 1.1f

/**
 * With the phone's own wallpaper behind the launcher, tell Android which home page is showing, so wallpapers that
 * scroll (most do) slide along as the pages are swiped. [position] is 0 for the first page … 1 for the last.
 */
@Composable
fun WallpaperFollowsPages(pages: Int, position: () -> Float, enabled: Boolean, smooth: Boolean, settled: () -> Int) {
    val view = androidx.compose.ui.platform.LocalView.current
    val context = LocalContext.current
    LaunchedEffect(pages, enabled, smooth) {
        val wm = android.app.WallpaperManager.getInstance(context)
        val step = if (pages > 1) 1f / (pages - 1) else 1f
        androidx.compose.runtime.snapshotFlow {
            when {
                !enabled || pages <= 1 -> 0.5f
                smooth -> position()
                else -> settled() / (pages - 1f).coerceAtLeast(1f) // animations off: jump page by page
            }
        }.collect { x ->
            val token = view.windowToken ?: return@collect
            runCatching { wm.setWallpaperOffsetSteps(step, 1f); wm.setWallpaperOffsets(token, x, 0.5f) }
        }
    }
}
