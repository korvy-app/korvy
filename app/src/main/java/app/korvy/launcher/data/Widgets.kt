package app.korvy.launcher.data

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs

/** A widget on the home screen: its id and height (0 small, 1 medium, 2 large). */
data class PlacedWidget(val id: Int, val size: Int = 1)

/**
 * Home-screen widgets: which ones Android hosts for us (their place on the home pages is in HomeGrid). Stored on the phone only (not backed up).
 * Widgets are drawn by their own apps through Android's widget host; this app only places them.
 */
class Widgets(context: Context) {
    private val app = context.applicationContext
    val manager: AppWidgetManager = AppWidgetManager.getInstance(app)
    val host = object : AppWidgetHost(app, HOST_ID) {
        override fun onCreateView(c: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = WidgetView(c)
    }
    private val prefs = app.getSharedPreferences("widgets", Context.MODE_PRIVATE)
    private val _placed = MutableStateFlow(load())
    val placed: StateFlow<List<PlacedWidget>> = _placed
    /** Waiting for a widget's own setup screen to finish. */
    var pendingConfigure: Int? = null

    private fun load(): List<PlacedWidget> = prefs.getString("placed", "").orEmpty().split(',').mapNotNull { e ->
        val p = e.split(':'); p.getOrNull(0)?.toIntOrNull()?.let { PlacedWidget(it, p.getOrNull(1)?.toIntOrNull() ?: 1) }
    }

    private fun save(list: List<PlacedWidget>) {
        _placed.value = list
        prefs.edit().putString("placed", list.joinToString(",") { "${it.id}:${it.size}" }).apply()
    }

    private val infos = java.util.concurrent.ConcurrentHashMap<Int, AppWidgetProviderInfo>()

    /** A widget's provider details. Asking Android is a call into another process that can stall, so the answer is
     *  kept; call it off the main thread when it may not be cached yet (an ANR on a Galaxy A06 came from here). */
    fun info(id: Int): AppWidgetProviderInfo? = infos[id] ?: manager.getAppWidgetInfo(id)?.also { infos[id] = it }

    /** [info] if it's already known, without asking Android. */
    fun cachedInfo(id: Int): AppWidgetProviderInfo? = infos[id]

    /** Widgets that can be added, leaving out this app's and those of hidden apps. */
    fun providers(hiddenPackages: Set<String>): List<AppWidgetProviderInfo> =
        manager.installedProviders.filter { it.provider.packageName != app.packageName && it.provider.packageName !in hiddenPackages }

    fun add(id: Int, info: AppWidgetProviderInfo? = info(id)) {
        // Start at the size that best fits what the widget asks for.
        val minH = (info?.minHeight ?: 0) / app.resources.displayMetrics.density
        val size = when { minH > 200 -> 2; minH > 120 -> 1; else -> 0 }
        save(_placed.value.filterNot { it.id == id } + PlacedWidget(id, size))
    }

    fun remove(id: Int) { infos.remove(id); host.deleteAppWidgetId(id); save(_placed.value.filterNot { it.id == id }) }

    /** Widgets used to stack above the grid; since 0.17 they live in it. True once they've been moved in. */
    val movedIntoGrid get() = prefs.getBoolean("in_grid", false)
    fun markMovedIntoGrid() = prefs.edit().putBoolean("in_grid", true).apply()

    /** Rows a new widget starts with, from the height it asks for. */
    fun startRows(w: PlacedWidget) = w.size + 1
    fun resize(id: Int, size: Int) = save(_placed.value.map { if (it.id == id) it.copy(size = size) else it })
    fun move(id: Int, by: Int) {
        val l = _placed.value.toMutableList(); val i = l.indexOfFirst { it.id == id }; val j = i + by
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i)); save(l)
    }

    /** Frees widget ids Android still holds for us that aren't placed (e.g. an abandoned setup). */
    fun cleanUp() {
        val placed = _placed.value.map { it.id }.toSet() + listOfNotNull(pendingConfigure)
        runCatching { host.appWidgetIds.filter { it !in placed }.forEach { host.deleteAppWidgetId(it) } }
        // A widget whose app was uninstalled has no provider any more. This also fills the info cache.
        infos.clear()
        save(_placed.value.filter { info(it.id) != null })
    }

    companion object {
        const val HOST_ID = 1024
        const val REQ_CONFIGURE = 4242
        val HEIGHTS_DP = intArrayOf(110, 180, 270)
    }
}

/**
 * A widget's view. Holding it opens our menu (resize, remove); holding and then moving drags it, like an app icon
 * (the drag callbacks get window coordinates). Other touches go to the widget itself.
 */
class WidgetView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    var onDragStart: ((Float, Float) -> Unit)? = null
    var onDragMove: ((Float, Float) -> Unit)? = null
    var onDragEnd: ((dropped: Boolean) -> Unit)? = null
    /** The finger lifted after a hold without dragging (the menu stays open). */
    var onRelease: (() -> Unit)? = null
    /** The size last sent to the widget, so it's only sent again when it changes (each send is a call into another process). */
    var sentSize: Pair<Float, Float>? = null
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private var dragging = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPress = Runnable {
        longPressed = true
        // From now on this touch is ours: the home pages (and anything else above) must not take it, even if the
        // first movement is a big sideways one.
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { longPressed = false; dragging = false; downX = ev.x; downY = ev.y; postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong()) }
            MotionEvent.ACTION_MOVE -> if (!longPressed && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                // Held, then lifted with no move in between: intercepting this event hands it to no one (the
                // child gets a cancel, onTouchEvent never sees it), so end the hold here or it sticks and the
                // home pages stop swiping.
                if (longPressed) { onRelease?.invoke(); longPressed = false; dragging = false; return true }
            }
        }
        return longPressed
    }

    /** Sees every event of the touch, unlike onInterceptTouchEvent (which Android stops calling once no child has
     *  taken the touch): a swipe that moves, lifts or is taken by the home pages must always cancel the pending
     *  hold, or it fires after the finger is gone (a "hold" nobody made, which could leave the pages stuck). */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!longPressed) when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return super.dispatchTouchEvent(ev)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        if (longPressed) { if (dragging) onDragEnd?.invoke(false) else onRelease?.invoke() }
        longPressed = false; dragging = false
        super.onDetachedFromWindow()
    }

    /** Window coordinates of a touch (the launcher draws edge to edge, so window = what Compose calls root). */
    private fun window(ev: MotionEvent): Pair<Float, Float> {
        val loc = IntArray(2); rootView.getLocationOnScreen(loc)
        return (ev.rawX - loc[0]) to (ev.rawY - loc[1])
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!longPressed) return super.onTouchEvent(ev)
        parent?.requestDisallowInterceptTouchEvent(true) // the pager mustn't take a widget drag
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val (x, y) = window(ev)
                if (!dragging && (abs(ev.x - downX) > slop || abs(ev.y - downY) > slop)) { dragging = true; onDragStart?.invoke(x, y) }
                if (dragging) onDragMove?.invoke(x, y)
            }
            MotionEvent.ACTION_UP -> { if (dragging) onDragEnd?.invoke(true) else onRelease?.invoke(); longPressed = false; dragging = false }
            MotionEvent.ACTION_CANCEL -> { if (dragging) onDragEnd?.invoke(false) else onRelease?.invoke(); longPressed = false; dragging = false }
        }
        return true
    }
}
