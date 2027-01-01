package app.korvy.launcher.ui

import androidx.compose.ui.graphics.graphicsLayer
import app.korvy.launcher.R
import androidx.compose.ui.res.stringResource
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.korvy.launcher.data.PlacedWidget
import app.korvy.launcher.data.WidgetView
import app.korvy.launcher.data.Widgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One widget on a home page, [width] × [height] (its rows). Hold it for the menu (size, add another, remove);
 * hold and move to drag it to another row or page (see HomeGrid.placeWidget).
 */
@Composable
fun HomeWidget(vm: LauncherViewModel, id: Int, cell: Int, rows: Int, width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp,
               drag: DragController, modifier: Modifier = Modifier) {
    val store = vm.widgets
    // Looked up off the main thread the first time: asking Android can stall long enough to freeze the home screen.
    val info = androidx.compose.runtime.produceState(store.cachedInfo(id), id) {
        if (value == null) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { store.info(id) }.getOrNull() }
    }.value ?: return
    val context = LocalContext.current
    val label = remember(id) { info.loadLabel(context.packageManager) }
    var menu by remember { mutableStateOf(false) }
    val entry = remember(id, label) {
        app.korvy.launcher.data.AppEntry(LauncherViewModel.WIDGET + id, label, info.provider.packageName, info.provider,
            android.os.Process.myUserHandle(), false)
    }
    val dragging = drag.drag?.app?.key == entry.key
    val currentCell by androidx.compose.runtime.rememberUpdatedState(cell)
    val grid by vm.homeGrid.collectAsState()
    val stacked = grid.stackOf(id) != null
    Box(modifier.size(width, height).padding(4.dp).graphicsLayer { alpha = if (dragging) 0.25f else 1f }.testTag("home_widget")) {
        AndroidView(
            factory = { ctx ->
                (store.host.createView(ctx, id, info) as WidgetView).apply {
                    onLongPress = { menu = true; drag.holding = true }
                    onDragStart = { x, y -> menu = false; drag.start(entry, currentCell, androidx.compose.ui.geometry.Offset(x, y)) }
                    onDragMove = { x, y -> drag.move(androidx.compose.ui.geometry.Offset(x, y)) }
                    onDragEnd = { dropped -> drag.holding = false; if (dropped) drag.drop() else drag.cancel() }
                    onRelease = { drag.holding = false }
                }
            },
            update = { v ->
                // Tell the widget how much room it has so it lays itself out to fit.
                val w = width.value - 8; val h = height.value - 8
                if (v.sentSize == w to h) return@AndroidView
                v.sentSize = w to h
                if (Build.VERSION.SDK_INT >= 31) v.updateAppWidgetSize(Bundle(), listOf(SizeF(w, h)))
                else @Suppress("DEPRECATION") v.updateAppWidgetSize(null, w.toInt(), h.toInt(), w.toInt(), h.toInt())
            },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
        )
        // Closing the menu, or this widget leaving the screen while held, always ends the hold: a hold that
        // outlives its touch keeps the home pages from swiping.
        val closeMenu = { menu = false; if (drag.drag == null) drag.holding = false }
        DisposableEffect(Unit) { onDispose { if (menu) drag.holding = false } }
        DropdownMenu(menu, closeMenu) {
            listOf(stringResource(R.string.widget_small), stringResource(R.string.widget_medium), stringResource(R.string.widget_large)).forEachIndexed { i, text ->
                if (i + 1 != rows) DropdownMenuItem(text = { Text(text) }, onClick = { closeMenu(); vm.resizeWidget(id, i + 1) })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.add_another_widget)) }, onClick = { closeMenu(); vm.open(Screen.WIDGETS) })
            if (stacked) DropdownMenuItem(text = { Text(stringResource(R.string.remove_from_stack)) }, onClick = { closeMenu(); vm.unstackWidget(id) }, modifier = Modifier.testTag("widget_unstack"))
            DropdownMenuItem(text = { Text(stringResource(R.string.remove)) }, onClick = { closeMenu(); store.remove(id) }, modifier = Modifier.testTag("widget_remove"))
        }
    }
}

/** Pick a widget to add: grouped by app, searchable. Widgets of hidden apps aren't offered. */
@Composable
fun WidgetPickerScreen(vm: LauncherViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val store = vm.widgets
    var query by remember { mutableStateOf("") }
    val providers by produceState<List<AppWidgetProviderInfo>>(emptyList()) {
        value = withContext(Dispatchers.IO) {
            val hidden = vm.hiddenPackages()
            store.providers(hidden).sortedWith(compareBy({ appLabel(context, it).lowercase() }, { it.loadLabel(context.packageManager).lowercase() }))
        }
    }
    var pendingId by remember { mutableStateOf<Int?>(null) }

    fun configureOrAdd(id: Int) {
        val info = store.info(id) ?: run { store.host.deleteAppWidgetId(id); return }
        val optional = Build.VERSION.SDK_INT >= 28 && (info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0
        val activity = context as? Activity
        if (info.configure != null && !optional && activity != null) {
            // The widget's own setup screen; MainActivity.onActivityResult adds it when that finishes.
            store.pendingConfigure = id
            runCatching { store.host.startAppWidgetConfigureActivityForResult(activity, id, 0, Widgets.REQ_CONFIGURE, null) }
                .onFailure { store.pendingConfigure = null; store.add(id, info) }
        } else store.add(id, info)
        onBack()
    }
    val bind = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pendingId ?: return@rememberLauncherForActivityResult
        pendingId = null
        if (r.resultCode == Activity.RESULT_OK) configureOrAdd(id) else store.host.deleteAppWidgetId(id)
    }
    fun pick(info: AppWidgetProviderInfo) {
        val id = store.host.allocateAppWidgetId()
        if (store.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)) configureOrAdd(id)
        else {
            // First time only: Android asks the user to let this launcher add widgets.
            pendingId = id
            bind.launch(Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile))
        }
    }

    val shown = providers.filter { query.isBlank() || appLabel(context, it).contains(query, true) || it.loadLabel(context.packageManager).contains(query, true) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).statusBarsPadding().navigationBarsPadding().imePadding().testTag("widget_picker")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text(stringResource(R.string.add_a_widget), style = MaterialTheme.typography.titleLarge)
        }
        OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text(stringResource(R.string.search_widgets)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("widget_search"))
        if (providers.isEmpty()) Text(stringResource(R.string.loading), modifier = Modifier.padding(20.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            var lastApp: String? = null
            shown.forEach { info ->
                val app = appLabel(context, info)
                if (app != lastApp) {
                    lastApp = app
                    item(key = "h_${info.provider.packageName}_$app") {
                        Text(app, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    }
                }
                item(key = info.provider.flattenToString()) { ProviderRow(info) { pick(info) } }
            }
        }
    }
}

@Composable
private fun ProviderRow(info: AppWidgetProviderInfo, onPick: () -> Unit) {
    val context = LocalContext.current
    val preview by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, info) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                (info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0))?.let { d ->
                    val w = d.intrinsicWidth.coerceIn(1, 600); val h = d.intrinsicHeight.coerceIn(1, 400)
                    d.toBitmap(w, h).asImageBitmap()
                }
            }.getOrNull()
        }
    }
    val dm = context.resources.displayMetrics
    val cells = "${((info.minWidth / dm.density + 30) / 70).toInt().coerceAtLeast(1)} × ${((info.minHeight / dm.density + 30) / 70).toInt().coerceAtLeast(1)}"
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onPick).padding(8.dp).testTag("widget_${info.provider.className}"),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(96.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            preview?.let { Image(it, contentDescription = null, modifier = Modifier.heightIn(max = 90.dp)) }
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(info.loadLabel(context.packageManager))
            Text(cells, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun appLabel(context: android.content.Context, info: AppWidgetProviderInfo): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(info.provider.packageName, 0)).toString()
}.getOrDefault(info.provider.packageName)
