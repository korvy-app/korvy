package app.korvy.launcher.ui

import app.korvy.launcher.platform.CrashLog
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import app.korvy.launcher.core.SmartOrder
import kotlinx.coroutines.flow.first
import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.korvy.launcher.LauncherApp
import app.korvy.launcher.core.AppSearch
import app.korvy.launcher.core.DeviceTiers
import app.korvy.launcher.core.Suggest
import app.korvy.launcher.core.Tier
import app.korvy.launcher.data.AppEntry
import app.korvy.launcher.data.HideLevel
import app.korvy.launcher.data.Privacy
import app.korvy.launcher.data.SearchEngine
import app.korvy.launcher.data.Settings
import app.korvy.launcher.platform.Device
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import app.korvy.launcher.assistant.Card
import app.korvy.launcher.assistant.ModelDownloadService
import app.korvy.launcher.assistant.ModelInfo
import app.korvy.launcher.assistant.NeuralVoiceCatalog
import app.korvy.launcher.assistant.NeuralVoicePack
import app.korvy.launcher.assistant.Person
import app.korvy.launcher.assistant.Speaker
import app.korvy.launcher.core.HomeGrid
import app.korvy.launcher.data.SpeakMode
import app.korvy.launcher.platform.AppTask
import app.korvy.launcher.platform.Net
import app.korvy.launcher.platform.OnlineSource

enum class Screen { HOME, DRAWER, SETTINGS, HIDDEN, TUTORIAL, STATS, ASSISTANT, MODELS, PERSONALITY, CROP, VOICE, PEOPLE, APPS, WIDGETS, NOTEBOOK, ABOUT, DEVELOPER }

/** One line of the assistant conversation. */
data class ChatItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val lines: List<String> = emptyList(),
    val link: String? = null,
    val pending: Boolean = false,
    /** For assistant replies: the action that produced it, as the model's JSON (used as chat history). */
    val actionJson: String? = null,
    /** A confirmation (or contact question) waiting for the user. */
    val card: Card? = null,
    /** A web page per detail line (e.g. each headline's article), or null. */
    val lineLinks: List<String?> = emptyList(),
    /** What to say when read aloud, when different from the text plus lines. */
    val spoken: String? = null,
)

class LauncherViewModel(app: Application) : AndroidViewModel(app) {
    private val la = app as LauncherApp
    val repo = la.apps
    val backgrounds = la.backgrounds
    val tier: Tier = Device.tier(app)

    val apps: StateFlow<List<AppEntry>> = repo.apps
    private val _privacy = MutableStateFlow(Privacy())
    val privacy: StateFlow<Privacy> = _privacy
    val settings: StateFlow<Settings> = la.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings(tutorialDone = true))

    private val _screen = MutableStateFlow(Screen.HOME)
    val screen: StateFlow<Screen> = _screen
    val query = MutableStateFlow("")
    /** Bumped when the drawer should take keyboard focus (opened from the search bar). */
    val focusSearch = MutableStateFlow(0)
    /** The home page the user is currently viewing, so a newly added widget lands on it. Set by the UI. */
    var homePage = 0
    private val _suggested = MutableStateFlow<List<String>>(emptyList())

    /**
     * Every app with launch history, most likely to be opened now first (Suggest), for smart search order.
     * Worked out in the background with the suggestions and kept in a small file, so search opens instantly
     * with it, even right after a restart and on slow phones. Hidden apps are never in it.
     */
    private val likelyFile = java.io.File(app.filesDir, "likely_order.txt")
    private val _likely = MutableStateFlow(runCatching { likelyFile.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList()))

    /** The app list search shows before anything is typed: likely apps first when Smart app order is on. */
    val drawerApps: StateFlow<List<AppEntry>> by lazy {
        combine(visibleApps, _likely, settings) { v, likely, s ->
            if (s.smartSearch) SmartOrder.all(v, likely, { it.key }, { it.label }) else v
        }.stateIn(viewModelScope, SharingStarted.Eagerly, visibleApps.value)
    }
    /** Whether this is the phone's default home app; refreshed every time the launcher comes into view. */
    val isDefaultHome = MutableStateFlow(Device.isDefaultHome(app))
    fun refreshDefaultHome() { isDefaultHome.value = Device.isDefaultHome(getApplication()) }

    /** Unlocked for this visit to Settings → Hidden apps; locks again when the user leaves. */
    val lockedListOpen = MutableStateFlow(false)
    /** The one-time "note from Korvy's maker" asking for a rating (Play build only, see platform/Review). */
    val rateNote = MutableStateFlow(false)

    init {
        repo.onChanged = { viewModelScope.launch { repo.refresh(); refreshSuggestions() } }
        viewModelScope.launch {
            _privacy.value = withContext(Dispatchers.IO) { la.privacy.load() }
            repo.refresh()
            refreshSuggestions()
        }
        viewModelScope.launch {
            // First run shows the tutorial.
            la.settings.settings.collect { if (!it.tutorialDone && _screen.value == Screen.HOME) _screen.value = Screen.TUTORIAL }
        }
    }

    fun animationsOn(s: Settings) = s.animations ?: DeviceTiers.animationsDefault(tier)

    /** Apps shown anywhere normal: hidden and locked apps are left out. */
    val visibleApps: StateFlow<List<AppEntry>> = combine(apps, privacy) { a, p -> a.filter { it.key !in p.hidden } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val suggestions: StateFlow<List<AppEntry>> = combine(apps, privacy, _suggested, settings) { a, p, keys, s ->
        if (!s.suggestions) emptyList()
        else {
            val byKey = a.associateBy { it.key }
            keys.mapNotNull { byKey[it] }.filter { it.key !in p.hidden && it.key !in p.neverSuggest }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The home grid as stored, and as shown (apps that were uninstalled or hidden are left out). */
    val homeGridStored: StateFlow<HomeGrid> =
        la.settings.homeGrid.stateIn(viewModelScope, SharingStarted.Eagerly, HomeGrid())
    val homeGrid: StateFlow<HomeGrid> = combine(homeGridStored, visibleApps) { g, v ->
        if (v.isEmpty()) g else g.keepOnly(v.mapTo(HashSet()) { it.key })
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeGrid())

    private fun updateGrid(f: (HomeGrid) -> HomeGrid) {
        viewModelScope.launch { la.settings.setHomeGrid(f(homeGridStored.value).compact()) } // empty pages close
    }
    fun placeOnHome(app: AppEntry, target: Int, from: Int?, combine: Boolean = false) {
        widgetId(app)?.let { moved ->
            // Dropped onto another widget → stack them; otherwise just move.
            val onto = homeGridStored.value.widgetAt(target)
            if (onto != null && onto != moved) updateGrid { it.stackWidget(moved, onto) } else moveWidget(moved, target)
            return
        }
        updateGrid { it.place(app.key, target, from, combine) }
    }

    // ---- Widgets on the home grid --------------------------------------------------------------------------

    /** A dragged widget travels as a stand-in AppEntry with key "widget:<id>". */
    fun widgetId(app: AppEntry): Int? = app.key.takeIf { it.startsWith(WIDGET) }?.removePrefix(WIDGET)?.toIntOrNull()

    /** Dropped with the finger on [cell]: the widget's middle row goes there. */
    fun moveWidget(id: Int, cell: Int) = updateGrid { g ->
        val rows = g.widgets[id]?.rows ?: return@updateGrid g
        val local = cell % g.pageSize
        g.moveWidgetTo(id, cell / g.pageSize, local / g.cols - (rows - 1) / 2)
    }
    /** Drop widget [moved] onto widget [onto] to stack them. */
    fun stackWidget(moved: Int, onto: Int) = updateGrid { it.stackWidget(moved, onto) }
    fun unstackWidget(id: Int) = updateGrid { it.unstackWidget(id) }
    fun resizeWidget(id: Int, rows: Int) = updateGrid { it.resizeWidget(id, rows) }

    /** Keeps the grid's widgets in step with the widgets Android hosts for us (added, removed, uninstalled). */
    private fun syncWidgets(placed: List<app.korvy.launcher.data.PlacedWidget>) = viewModelScope.launch {
        val store = la.widgets
        val g0 = la.settings.homeGrid.first() // the saved layout, never the empty default before it loads
        var g = g0
        val ids = placed.mapTo(HashSet()) { it.id }
        g.widgets.keys.filter { it !in ids }.forEach { g = g.removeWidget(it) }
        val moving = !store.movedIntoGrid // first run since widgets moved into the grid: keep them on top of page 1
        var nextRow = 0
        for (w in placed.filter { it.id !in g.widgets }) {
            val rows = store.startRows(w)
            g = if (moving && nextRow + rows <= g.rows) g.placeWidget(w.id, 0, nextRow, rows).also { nextRow += rows }
                else g.addWidgetOn(homePage, w.id, rows) // the page the user is viewing, so a widget lands where they added it
        }
        if (moving) store.markMovedIntoGrid()
        if (g != g0) la.settings.setHomeGrid(g.compact())
    }

    /** The folder open on the home screen (its id), or null. */
    val openFolder = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    fun renameFolder(id: String, name: String) = updateGrid { it.renameFolder(id, name) }
    /** Ungroup: every app goes back on the grid where there's room (the rest stay in the folder). */
    fun ungroup(folderKey: String) = updateGrid { g ->
        var out = g
        g.folder(folderKey)?.keys?.forEach { k -> out = out.takeOutOfFolder(k) }
        out
    }
    fun addToHome(app: AppEntry): Boolean {
        val g = homeGridStored.value
        if (!g.add(app.key).contains(app.key)) return false // every page full and no room for another
        updateGrid { it.add(app.key) }; return true
    }
    fun removeFromHome(app: AppEntry) {
        widgetId(app)?.let { la.widgets.remove(it); return } // the grid follows through syncWidgets
        updateGrid { it.remove(app.key) }
    }
    fun isOnHome(app: AppEntry) = homeGridStored.value.contains(app.key)

    /** A drag that started in the app list: show the home screen underneath, keep the list (and the
     *  gesture) alive until the drop. */
    fun startDragFromList() { _screen.value = Screen.HOME }
    fun endDrag() { query.value = "" }

    /** Suggestions from the user's search engine for the search box (opt-in source; nothing is fetched unless it's on). */
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val webSuggestions: StateFlow<List<String>> = combine(query, settings) { q, s -> q to s }
        .debounce(250)
        .mapLatest { (q, s) ->
            if (q.isBlank() || q.length > 100 || !s.allows(OnlineSource.SUGGESTIONS)) emptyList()
            else runCatching {
                val body = Net.getText(OnlineSource.SUGGESTIONS,
                    s.engine.suggestions + Uri.encode(q)) { settings.value.allows(it) }
                val arr = org.json.JSONArray(body).getJSONArray(1)
                (0 until arr.length()).map { arr.getString(it) }.filter { !it.equals(q, ignoreCase = true) }.take(5)
            }.getOrElse { emptyList() }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Contacts matching the search (on the phone; only with the permission and the setting on). */
    val contactsGranted = MutableStateFlow(false)
    fun refreshContactsGranted() { contactsGranted.value = la.assistant.contacts.granted() }
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val contactResults: StateFlow<List<Person>> = combine(query, settings, contactsGranted) { q, s, g -> Triple(q, s, g) }
        .debounce(120)
        .mapLatest { (q, s, g) ->
            if (q.isBlank() || !g || !s.contactsInSearch) emptyList()
            else withContext(Dispatchers.IO) { la.assistant.contacts.find(q, 4).distinctBy { it.name } }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun setContactsInSearch(v: Boolean) = save { la.settings.setContactsInSearch(v) }
    fun setUseLocation(v: Boolean) = save { la.settings.setUseLocation(v) }
    fun setAppChoice(task: AppTask, pkg: String?) = save { la.settings.setAppChoice(task.name, pkg) }
    fun dial(p: Person) { leftForApp = true; runCatching {
        getApplication<Application>().startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(p.number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    fun textTo(p: Person) { leftForApp = true; runCatching {
        getApplication<Application>().startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(p.number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }

    data class Results(val apps: List<AppEntry>, val revealed: List<Pair<AppEntry, HideLevel>>)

    val results: StateFlow<Results> = combine(query, apps, privacy, settings, _likely) { q, a, p, s, likely ->
        if (q.isBlank()) Results(emptyList(), emptyList())
        else {
            val visible = a.filter { it.key !in p.hidden }
            // A hidden app appears only when its whole name is typed (and the user allows it).
            val revealed = if (s.revealHiddenByName) a.filter { it.key in p.hidden && AppSearch.isExact(q, it.label) }
                .map { it to p.hidden.getValue(it.key) } else emptyList()
            val ranked = AppSearch.rank(q, visible) { it.label }
            Results(if (s.smartSearch) SmartOrder.search(q, ranked, likely, { it.key }, { it.label }) else ranked, revealed)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Results(emptyList(), emptyList()))

    /** Back on the home screen: load the app list again if Android couldn't give it last time. */
    fun reloadAppsIfFailed() { if (repo.refreshFailed) viewModelScope.launch { repo.refresh() } }

    fun refreshSuggestions() {
        viewModelScope.launch {
            val p = _privacy.value
            // One pass over the history ranks every app: the top 5 are the suggestions, the whole list is the
            // smart search order (saved so the next start has it straight away).
            val all = withContext(Dispatchers.IO) {
                Suggest.rank(la.usage.recent(), ZonedDateTime.now(), exclude = p.hidden.keys + p.neverSuggest, limit = Int.MAX_VALUE)
            }
            _suggested.value = all.take(5)
            if (all != _likely.value) {
                _likely.value = all
                withContext(Dispatchers.IO) { runCatching { likelyFile.writeText(all.joinToString("\n")) } }
            }
        }
    }

    // Navigation
    fun open(s: Screen) { CrashLog.log("opened screen " + s.name.lowercase()); closeInstantly.value = false; _screen.value = s; if (s != Screen.HIDDEN) lockedListOpen.value = false }
    fun openSearch() { open(Screen.DRAWER); focusSearch.value++ }
    /** True when the last close should be instant (coming back from an app): no closing animation to tap through. */
    val closeInstantly = MutableStateFlow(false)
    /** Bumped when Home is pressed while the home screen is already showing: back to the first page. */
    val firstPageRequests = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun goHome(instant: Boolean = false, pressedOnHome: Boolean = false) {
        CrashLog.log(if (pressedOnHome) "home pressed" else "back to home")
        if (pressedOnHome && _screen.value == Screen.HOME && openFolder.value == null) firstPageRequests.value++
        // Only a close the user can see (from the list itself) animates. If the home screen is already the target
        // (e.g. coming back from an app), keep an earlier "instant" request: no frames have been drawn since.
        if (instant) closeInstantly.value = true else if (_screen.value != Screen.HOME) closeInstantly.value = false
        _screen.value = Screen.HOME; query.value = ""; lockedListOpen.value = false; openFolder.value = null; refreshSuggestions()
    }

    private var leftForApp = false

    /** Called when the launcher goes out of view. Only opening an app resets it to the home screen;
     *  the photo picker, lock prompt and system dialogs come back to where the user was. */
    fun onStopped() { if (leftForApp) { leftForApp = false; goHome(instant = true) } }

    fun launch(app: AppEntry) {
        CrashLog.log("launched an app") // never its name
        leftForApp = true
        runCatching { repo.launch(app) }
        // Never record hidden apps: they must not shape suggestions.
        if (app.key !in _privacy.value.hidden) viewModelScope.launch(Dispatchers.IO) { la.usage.record(app.key) }
        query.value = ""
    }

    fun webSearch(q: String) {
        leftForApp = true
        val s = settings.value
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(s.engine.url + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
        query.value = ""
    }

    private fun updatePrivacy(f: (Privacy) -> Privacy) {
        val p = f(_privacy.value)
        _privacy.value = p
        viewModelScope.launch(Dispatchers.IO) { la.privacy.save(p) }
    }

    fun hide(app: AppEntry, level: HideLevel) {
        updatePrivacy { it.copy(hidden = it.hidden + (app.key to level)) }
        updateGrid { it.remove(app.key) } // never keep a hidden app's key in the (unencrypted) layout
        viewModelScope.launch(Dispatchers.IO) { la.usage.forget(app.key) } // and forget its history
        refreshSuggestions()
    }

    fun unhide(key: String) = updatePrivacy { it.copy(hidden = it.hidden - key) }

    fun setNeverSuggest(key: String, never: Boolean) {
        updatePrivacy { it.copy(neverSuggest = if (never) it.neverSuggest + key else it.neverSuggest - key) }
        refreshSuggestions()
    }

    fun forgetHistory() {
        viewModelScope.launch(Dispatchers.IO) { la.usage.forgetAll(); _suggested.value = emptyList(); _likely.value = emptyList(); likelyFile.delete() }
    }

    fun uninstall(app: AppEntry) {
        val i = Intent(Intent.ACTION_DELETE, Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(i) }
    }

    fun appInfo(app: AppEntry) = runCatching { repo.openAppInfo(app) }

    // ---- Assistant (shared with the power-button panel: see AssistantController) -----------------------------
    val assistant = la.assistant
    val models = la.models
    val pro get() = la.pro
    /** A Pro feature the user just tried to use (shows ProDialog), or null. */
    val proPrompt = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
    /** True if Pro (or the trial) is on; otherwise asks with ProDialog and returns false. */
    fun requirePro(what: String): Boolean = pro.unlocked.value.also { if (!it) proPrompt.value = what }
    val widgets get() = la.widgets
    /** Packages of hidden apps (their widgets aren't offered). */
    fun hiddenPackages(): Set<String> = la.privacy.load().hidden.keys.map { it.substringBefore('/') }.toSet()
    val personality = la.personality
    val chat = assistant.chat
    val assistantBusy = assistant.busy

    fun openAssistant(question: String? = null) {
        _screen.value = Screen.ASSISTANT
        query.value = ""
        assistant.warmUp()
        if (!question.isNullOrBlank()) ask(question)
    }

    fun ask(text: String, byVoice: Boolean = false) = assistant.ask(text, byVoice)
    fun stopAssistant() = assistant.stop()
    fun clearChat() = assistant.clear()

    /** Runs in a foreground service so it survives the screen turning off (see ModelDownloadService). */
    fun downloadModel(m: ModelInfo) =
        ModelDownloadService.start(getApplication(), m)
    fun cancelDownload() { ModelDownloadService.cancel(getApplication()) }
    fun deleteModel(m: ModelInfo) {
        models.delete(m)
        if (m.custom) { la.customModels.remove(m.id); models.rescan() }
        if (settings.value.sttModel == m.id) setSttModel(null)
        if (settings.value.modelId == m.id) save { la.settings.setModelId(null) }
    }
    fun useModel(m: ModelInfo) = save { la.settings.setModelId(m.id) }
    fun setModelTuning(id: String, t: app.korvy.launcher.core.ModelTuning) = save { la.settings.setModelTuning(id, t) }
    val customModels get() = la.customModels.list

    /** Adds a model from a Hugging Face link; the result says what happened (for the Models screen). */
    suspend fun addCustomModel(link: String): app.korvy.launcher.data.CustomModels.AddResult =
        la.customModels.add(link) { settings.value.allows(it) }.also { models.rescan() }
    fun setAssistant(v: Boolean) = save { la.settings.setAssistant(v) }
    fun setOnline(v: Boolean) = save { la.settings.setOnline(v) }
    fun enableSuggestions() = save { la.settings.enableSuggestionsOnly() }
    fun dismissSuggestOffer() = save { la.settings.dismissSuggestOffer() }
    fun setSource(src: OnlineSource, on: Boolean) = save { la.settings.setSource(src, on) }
    fun setHomePlace(v: String) = save { la.settings.setHomePlace(v) }
    fun setFahrenheit(v: Boolean) = save { la.settings.setFahrenheit(v) }
    fun setModelsOnMobileData(v: Boolean) = save { la.settings.setModelsOnMobileData(v) }
    val voices = la.voices
    fun downloadVoice(p: NeuralVoicePack) =
        ModelDownloadService.startVoice(getApplication(), p)
    fun deleteVoice(p: NeuralVoicePack) {
        voices.delete(p)
        if (settings.value.ttsEngine == Speaker.NEURAL_PREFIX + p.id) setTtsEngine(null)
    }
    fun setSpeak(v: SpeakMode) = save { la.settings.setSpeak(v) }
    fun setTtsEngine(v: String?) = save { la.settings.setTtsEngine(v) }
    fun setSttModel(v: String?) = save { la.settings.setSttModel(v) }
    fun setFlag(f: app.korvy.launcher.core.Feature, on: Boolean) = save { la.settings.setFlag(f, on); la.syncWakeWord() }
    fun setDeveloper(v: Boolean) = save { la.settings.setDeveloper(v) }
    fun setOrientation(v: Int) = save { la.settings.setOrientation(v) }
    fun setWake(on: Boolean? = null, phrase: String? = null, sensitivity: Int? = null, screenOnly: Boolean? = null) =
        save { la.settings.setWake(on, phrase, sensitivity, screenOnly); la.syncWakeWord() }
    fun downloadWakeModel() = ModelDownloadService.startVoice(getApplication(), NeuralVoiceCatalog.wakeWord)
    fun setTtsVoice(v: String?) = save { la.settings.setTtsVoice(v) }
    fun setTtsRate(v: Float) = save { la.settings.setTtsRate(v) }
    fun setTtsPitch(v: Float) = save { la.settings.setTtsPitch(v) }
    fun setListenOnAssist(v: Boolean) = save { la.settings.setListenOnAssist(v) }
    fun setReadScreen(v: Boolean) = save { la.settings.setReadScreen(v) }
    fun savePersonality(text: String) = viewModelScope.launch(Dispatchers.IO) { personality.save(text) }

    // Settings
    private fun save(block: suspend () -> Unit) { viewModelScope.launch { block() } }
    fun setAnimations(v: Boolean) = save { la.settings.setAnimations(v) }
    fun setEngine(v: SearchEngine) = save { la.settings.setEngine(v) }
    fun setSuggestions(v: Boolean) = save { la.settings.setSuggestions(v) }
    fun setSmartSearch(v: Boolean) = save { la.settings.setSmartSearch(v) }
    fun setHomeSearchBar(v: Boolean) = save { la.settings.setHomeSearchBar(v) }
    fun setGlass(v: Boolean) = save { la.settings.setGlass(v) }
    fun setGridSize(cols: Int, rows: Int) = save { la.settings.setGridSize(cols, rows) }
    fun setDrawerMatchesHome(v: Boolean) = save { la.settings.setDrawerMatchesHome(v) }

    /** This screen's portrait size in dp (short side, long side): the base for an automatic grid size. */
    /** The last [screenDp], so screens can use it without asking Android again on the main thread. */
    @Volatile var lastScreenDp: Pair<Int, Int>? = null
        private set

    fun screenDp(): Pair<Int, Int> {
        // The whole display, including the status and navigation bars (displayMetrics leaves those out, which made
        // a Pixel 4a look like it only had room for 4 rows).
        val ctx = getApplication<Application>()
        val density = ctx.resources.displayMetrics.density
        val wm = ctx.getSystemService(android.view.WindowManager::class.java)
        val (wPx, hPx) = if (android.os.Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
            else android.util.DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
        val w = (wPx / density).toInt(); val h = (hPx / density).toInt()
        return (minOf(w, h) to maxOf(w, h)).also { lastScreenDp = it }
    }

    /** Keeps the home grid at the chosen (or automatic) size; the saved layout is reflowed when it changes. */
    private fun applyGridSize() = viewModelScope.launch {
        settings.map { it.gridCols to it.gridRows }.distinctUntilChanged().collect { (c, r) ->
            // Off the main thread: on Android 10 reading the display can wait on a lock that loading app labels holds
            // (an ANR on a Gionee P61).
            val (short, long) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { screenDp() }
            val (cols, rows) = app.korvy.launcher.core.GridSize.choose(c, r, short, long)
            val g = la.settings.homeGrid.first() // the saved layout, never the default before it loads
            if (g.cols != cols || g.rows != rows) la.settings.setHomeGrid(g.resized(cols, rows).compact())
        }
    }
    fun setRevealHiddenByName(v: Boolean) = save { la.settings.setRevealHiddenByName(v) }
    fun setSlideshow(v: Boolean) = save { la.settings.setSlideshow(v) }
    fun setSlideshowMinutes(v: Int) = save { la.settings.setSlideshowMinutes(v) }
    fun finishTutorial() { save { la.settings.setTutorialDone(true) }; goHome() }

    /** Asking to become the home app from the tour counts as finishing it: Android restarts the launcher
     *  once it's the default, and the tour must not start over. */
    fun tourSetDefaultHome(request: () -> Unit) {
        viewModelScope.launch { la.settings.setTutorialDone(true); request() }
    }

    fun dismissHomePrompt() = save { la.settings.setHomePromptDismissed(true) }
    /** Pictures waiting for the crop step, in order. */
    val pendingCrops = MutableStateFlow<List<Uri>>(emptyList())
    var cropTotal = 0
        private set
    fun importBackgrounds(uris: List<Uri>) {
        if (uris.isEmpty()) return
        cropTotal = uris.size
        pendingCrops.value = uris
        _screen.value = Screen.CROP
    }
    /** Saves the current picture (cropped to [crop], or as it is when null) and moves to the next. */
    fun finishCrop(crop: android.graphics.RectF?) {
        val uri = pendingCrops.value.firstOrNull() ?: return
        viewModelScope.launch { backgrounds.importOne(uri, crop, cropTotal - pendingCrops.value.size) }
        skipCrop()
    }
    fun skipCrop() {
        pendingCrops.value = pendingCrops.value.drop(1)
        if (pendingCrops.value.isEmpty()) _screen.value = Screen.SETTINGS
    }

    init {
        viewModelScope.launch { la.widgets.placed.collect { syncWidgets(it) } }
        applyGridSize()
    }

    companion object { const val WIDGET = "widget:" }
}
