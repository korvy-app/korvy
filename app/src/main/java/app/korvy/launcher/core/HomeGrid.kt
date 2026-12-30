package app.korvy.launcher.core

/** A folder on the home screen: a name and its apps (keys), in order. */
data class Folder(val name: String, val keys: List<String>)

/** A widget on a home page: full width, [rows] rows high, its top at [row]. */
data class WidgetPlace(val page: Int, val row: Int, val rows: Int)

/**
 * The home-screen grid: which app or folder sits in which cell, over one or more pages the user swipes between.
 * Cells are numbered row by row from the top left of page 0, then on through page 1 and so on
 * (cell = page * pageSize + row * cols + col). Apps are identified by their key (AppEntry.key); a folder's cell
 * holds "folder:<id>". Empty pages are dropped by [compact].
 */
data class HomeGrid(
    val cols: Int = 4, val rows: Int = 5,
    val cells: Map<Int, String> = emptyMap(),
    val folders: Map<String, Folder> = emptyMap(),
    val pages: Int = 1,
    /** Widgets by Android widget id. The cells they cover can't hold apps. */
    val widgets: Map<Int, WidgetPlace> = emptyMap(),
    /**
     * Widget stacks: groups of widget ids that share one slot and are shown one at a time (the user swipes
     * between them). Each id is in at most one stack, a stack always has at least two members, and every member
     * shares the same [WidgetPlace].
     */
    val stacks: List<List<Int>> = emptyList(),
) {
    val pageSize get() = cols * rows
    /** All cells on all pages. */
    val size get() = pageSize * pages

    fun pageOf(cell: Int) = cell / pageSize

    /** The widget covering [cell], if any. */
    fun widgetAt(cell: Int): Int? {
        val p = cell / pageSize; val r = cell % pageSize / cols
        return widgets.entries.firstOrNull { (_, w) -> w.page == p && r in w.row until w.row + w.rows }?.key
    }
    private fun blocked(cell: Int) = widgetAt(cell) != null

    /** The stack (two or more ids) that holds widget [id], or null if it's a lone widget. */
    fun stackOf(id: Int): List<Int>? = stacks.firstOrNull { id in it }
    /** All widget ids sharing [id]'s slot, including [id]: its stack, or just [id] when it stands alone. */
    fun stackMembers(id: Int): List<Int> = stackOf(id) ?: listOf(id)
    /** [stacks] with [id] removed; a stack left with a single widget dissolves (that widget stays put). */
    private fun stacksWithout(id: Int): List<List<Int>> = stacks.map { it - id }.filter { it.size >= 2 }

    /**
     * Stacks widget [moved] onto widget [onto]: [moved] leaves any stack it was in, joins [onto]'s stack
     * (a new one forms if [onto] stood alone) and takes [onto]'s slot. No-op unless both are placed widgets.
     */
    fun stackWidget(moved: Int, onto: Int): HomeGrid {
        if (moved == onto || moved !in widgets) return this
        val place = widgets[onto] ?: return this
        val base = stacksWithout(moved)
        val ontoStack = base.firstOrNull { onto in it }
        val next = if (ontoStack != null) base.map { if (it === ontoStack) it + moved else it }
                   else base + listOf(listOf(onto, moved))
        return copy(widgets = widgets + (moved to place), stacks = next)
    }

    /** Takes widget [id] out of its stack and re-places it as a lone widget (first free rows, new page if needed). */
    fun unstackWidget(id: Int): HomeGrid {
        val rows = widgets[id]?.rows ?: return this
        if (stackOf(id) == null) return this
        return copy(widgets = widgets - id, stacks = stacksWithout(id)).addWidget(id, rows)
    }

    /** Places widget [id] at [page],[row],[rows], moving the rest of its stack to the same new slot. */
    private fun placeStackLead(id: Int, page: Int, row: Int, rows: Int): HomeGrid {
        val mates = stackMembers(id) - id
        val placed = copy(widgets = widgets - mates.toSet()).placeWidget(id, page, row, rows)
        val np = placed.widgets[id] ?: return this
        return placed.copy(widgets = placed.widgets + mates.associateWith { np })
    }

    /** The cell holding [key] directly (an app or "folder:<id>"), not counting apps inside folders. */
    fun cellOf(key: String): Int? = cells.entries.firstOrNull { it.value == key }?.key

    /** The folder an app is in, if any. */
    fun folderOf(key: String): String? = folders.entries.firstOrNull { key in it.value.keys }?.key

    /** True if the app is on the home screen, directly or in a folder. */
    fun contains(key: String) = cellOf(key) != null || folderOf(key) != null

    fun folder(cellValue: String?): Folder? = cellValue?.takeIf(::isFolder)?.let { folders[it.removePrefix(FOLDER)] }

    fun firstEmpty(): Int? = (0 until size).firstOrNull { it !in cells && !blocked(it) }

    /** A grid with an extra empty page at the end (up to [MAX_PAGES]). */
    fun withNewPage(): HomeGrid = if (pages < MAX_PAGES) copy(pages = pages + 1) else this

    /** Drops pages with nothing on them (keeping at least one); later pages move up. */
    fun compact(): HomeGrid {
        val used = cells.keys.mapTo(HashSet()) { it / pageSize } + widgets.values.map { it.page }
        val keep = (0 until pages).filter { it in used }.ifEmpty { listOf(0) }
        if (keep.size == pages) return this
        val newIndex = keep.withIndex().associate { (i, p) -> p to i }
        return copy(pages = keep.size, cells = cells.mapKeys { (c, _) -> newIndex.getValue(c / pageSize) * pageSize + c % pageSize },
            widgets = widgets.mapValues { (_, w) -> w.copy(page = newIndex.getValue(w.page)) })
    }

    /**
     * Drops [key] on [target]. Coming from another home cell ([from]), an app already in the target swaps
     * into the old spot. Coming from the app list, the occupant moves to the nearest empty cell instead
     * (or the drop is refused when the grid is full). An app already on the grid is moved, never duplicated.
     */
    fun place(key: String, target: Int, from: Int? = null, combine: Boolean = false): HomeGrid {
        // A drop on the page after the last one (shown while dragging) adds that page.
        if (target >= size && target < size + pageSize && pages < MAX_PAGES) return copy(pages = pages + 1).place(key, target, from, combine)
        if (target !in 0 until size || blocked(target)) return this
        val occupant = cells[target]
        // Dropped onto the middle of another icon: make a folder (or add to the folder there).
        if (combine && occupant != null && occupant != key && !isFolder(key)) return combineInto(key, target)
        val base = withoutInFolders(key)
        val m = base.cells.toMutableMap()
        val source = from?.takeIf { m[it] == key } ?: base.cellOf(key)
        if (source != null) m.remove(source)
        val occupant2 = m[target]
        if (occupant2 != null && occupant2 != key) {
            val spot = source ?: nearestEmpty(target, m) ?: return this
            m[spot] = occupant2
        }
        m[target] = key
        return base.copy(cells = m)
    }

    private fun combineInto(key: String, target: Int): HomeGrid {
        // Take the app out of wherever it was (its cell or another folder) first.
        var g = withoutInFolders(key)
        g = g.copy(cells = g.cells.filterValues { it != key })
        val here = g.cells[target] ?: return g.place(key, target)
        return if (isFolder(here)) {
            val id = here.removePrefix(FOLDER); val f = g.folders[id] ?: return this
            g.copy(folders = g.folders + (id to f.copy(keys = f.keys + key)))
        } else {
            val id = newFolderId(g)
            g.copy(cells = g.cells + (target to FOLDER + id), folders = g.folders + (id to Folder(DEFAULT_NAME, listOf(here, key))))
        }
    }

    /** Takes [key] out of any folder; a folder left with one app becomes that app, an empty one disappears. */
    private fun withoutInFolders(key: String): HomeGrid {
        val id = folderOf(key) ?: return this
        val f = folders.getValue(id)
        val left = f.keys - key
        val cell = cellOf(FOLDER + id)
        return when {
            left.size >= 2 -> copy(folders = folders + (id to f.copy(keys = left)))
            left.size == 1 -> copy(folders = folders - id, cells = if (cell != null) cells + (cell to left[0]) else cells)
            else -> copy(folders = folders - id, cells = if (cell != null) cells - cell else cells)
        }
    }

    /** "Remove from folder": the app goes to the nearest free cell (stays put if the home screen is full). */
    fun takeOutOfFolder(key: String): HomeGrid {
        val id = folderOf(key) ?: return this
        val near = cellOf(FOLDER + id) ?: 0
        var g = withoutInFolders(key)
        val spot = g.nearestEmpty(near, g.cells) ?: g.withNewPage().let { if (it.pages == g.pages) return this; g = it; g.size - g.pageSize }
        return g.copy(cells = g.cells + (spot to key))
    }

    fun renameFolder(id: String, name: String): HomeGrid =
        folders[id]?.let { copy(folders = folders + (id to it.copy(name = name.replace(Regex("[|\\u001F\\n]"), " ").trim().ifEmpty { DEFAULT_NAME }.take(40)))) } ?: this

    /** Adds an app at the first free spot, on a new page if every page is full. */
    fun add(key: String): HomeGrid = when {
        contains(key) -> this
        firstEmpty() != null -> place(key, firstEmpty()!!)
        pages < MAX_PAGES -> withNewPage().let { it.place(key, it.firstEmpty()!!) }
        else -> this
    }

    /** Removes an app (from its cell or its folder), or a whole folder given "folder:<id>". */
    fun remove(key: String): HomeGrid = if (isFolder(key)) copy(cells = cells.filterValues { it != key }, folders = folders - key.removePrefix(FOLDER))
        else withoutInFolders(key).let { it.copy(cells = it.cells.filterValues { v -> v != key }) }

    /** Drops apps that no longer exist (uninstalled) or shouldn't show (hidden), also inside folders. */
    fun keepOnly(keys: Set<String>): HomeGrid {
        var g = copy(cells = cells.filterValues { it in keys || isFolder(it) })
        for ((_, f) in folders) for (k in f.keys) if (k !in keys) g = g.withoutInFolders(k)
        return g.copy(folders = g.folders.filterKeys { g.cellOf(FOLDER + it) != null }) // folders whose cell is gone
    }

    /**
     * Puts widget [id] on [page] with its top at [row] (moved up if it wouldn't fit), [rows] high. Apps and
     * folders in those rows move to the nearest free cells (on a new page if this one is full). Another widget
     * in the way swaps with it when it fits where this one was, otherwise the move is refused.
     */
    fun placeWidget(id: Int, page: Int, row: Int, rows: Int): HomeGrid {
        val h = rows.coerceIn(1, this.rows)
        val top = row.coerceIn(0, this.rows - h)
        var g = if (page >= pages && page < MAX_PAGES) copy(pages = page + 1) else this
        if (page !in 0 until g.pages) return this
        val old = g.widgets[id]
        val others = g.widgets - id
        // Another widget in the way: move it out, then refuse if it can't be placed clear.
        val hit = others.filter { (_, w) -> w.page == page && w.row < top + h && top < w.row + w.rows }
        var rest = others
        if (hit.isNotEmpty()) {
            if (old == null || hit.size > 1) return this
            val (otherId, ow) = hit.entries.first()
            val oldTop = old.row.coerceAtMost(this.rows - ow.rows)
            // A move frees the old spot, so swap the other widget into it. A resize that grew over the other
            // widget does NOT free the old spot (the bigger footprint still covers it), so the other widget
            // must go to free rows that don't overlap the new footprint — otherwise it would stack and vanish.
            val oldFree = old.page != page || oldTop + ow.rows <= top || top + h <= oldTop
            val onPage = (others - otherId).values.filter { it.page == page }
            fun clear(row: Int) = row + ow.rows <= top || top + h <= row // not under the resized/moved widget's new footprint
            val swapped = when {
                oldFree -> WidgetPlace(old.page, oldTop, ow.rows)
                else -> (0..this.rows - ow.rows).firstOrNull { r -> clear(r) && onPage.none { it.row < r + ow.rows && r < it.row + it.rows } }
                    ?.let { WidgetPlace(page, it, ow.rows) } ?: return this
            }
            if ((others - otherId).values.any { it.page == swapped.page && it.row < swapped.row + swapped.rows && swapped.row < it.row + it.rows }) return this
            rest = (others - otherId) + (otherId to swapped)
        }
        g = g.copy(widgets = rest + (id to WidgetPlace(page, top, h)))
        // Apps and folders under the widget move out.
        val covered = (top until top + h).flatMap { r -> (0 until cols).map { c -> page * pageSize + r * cols + c } }
        val moving = covered.mapNotNull { c -> g.cells[c]?.let { c to it } }
        var m = g.cells - covered.toSet()
        for ((from, key) in moving) {
            g = g.copy(cells = m)
            val spot = g.nearestEmpty(from, m) ?: g.withNewPage().let { if (it.pages == g.pages) return this; g = it; g.firstEmpty() } ?: return this
            m = m + (spot to key)
        }
        return g.copy(cells = m)
    }

    /**
     * The same layout on a [newCols] × [newRows] grid (screen size or the user's choice changed). Apps and folders
     * keep their page, row and column when those still exist; the others move to the nearest free cell on their
     * page, else a later or new page. Widgets keep their place, shrunk to fit if needed.
     */
    fun resized(newCols: Int, newRows: Int): HomeGrid {
        if (newCols == cols && newRows == rows) return this
        var g = HomeGrid(newCols, newRows, folders = folders, pages = pages, stacks = stacks)
        // Place one widget per slot (a stack's first member stands in for the group), then sync the rest below.
        val leads = widgets.keys.filter { id -> stackOf(id).let { it == null || it.first() == id } }
        for ((id, w) in widgets.entries.filter { it.key in leads }.sortedBy { it.value.page * 100 + it.value.row }) {
            val placed = g.placeWidget(id, w.page, w.row.coerceAtMost(newRows - 1), w.rows.coerceAtMost(newRows))
            g = if (placed.widgets.containsKey(id)) placed else g.addWidget(id, w.rows.coerceAtMost(newRows))
        }
        // Every stack member shares its lead's new slot.
        for (st in g.stacks) {
            val p = st.firstOrNull { g.widgets.containsKey(it) }?.let { g.widgets[it] } ?: continue
            g = g.copy(widgets = g.widgets + st.associateWith { p })
        }
        val ordered = cells.entries.sortedBy { it.key }.map { (c, key) -> Triple(c / pageSize, c % pageSize / cols, c % cols) to key }
        val later = ArrayList<Pair<Int, String>>() // (preferred cell, key)
        val m = HashMap<Int, String>()
        for ((pos, key) in ordered) {
            val (p, r, c) = pos
            val cell = p * g.pageSize + r * newCols + c
            if (r < newRows && c < newCols && g.widgetAt(cell) == null) m[cell] = key
            else later += (p * g.pageSize + r.coerceAtMost(newRows - 1) * newCols + c.coerceAtMost(newCols - 1)) to key
        }
        g = g.copy(cells = m)
        for ((want, key) in later) {
            val spot = g.nearestEmpty(want, g.cells) ?: g.withNewPage().let { if (it.pages == g.pages) null else { g = it; g.firstEmpty() } }
            if (spot != null) g = g.copy(cells = g.cells + (spot to key))
        }
        return g
    }

    /** Adds widget [id] in the first [rows] free rows (no apps, no widget) on any page, or on a new page. */
    fun addWidget(id: Int, rows: Int): HomeGrid {
        val h = rows.coerceIn(1, this.rows)
        for (p in 0 until pages) for (r in 0..this.rows - h) {
            val free = (r until r + h).all { row -> (0 until cols).all { c -> val cell = p * pageSize + row * cols + c; cell !in cells && !blocked(cell) } }
            if (free) return placeWidget(id, p, r, h)
        }
        return if (pages < MAX_PAGES) placeWidget(id, pages, 0, h) else this
    }

    /**
     * Adds widget [id], [rows] high, on [page] when it fits there — including the empty page just past the last
     * one (which this creates), so a widget added while the user is viewing a page lands on that page. Falls back
     * to the first free rows on any page (or a new page) when [page] is out of range or has no room.
     */
    fun addWidgetOn(page: Int, id: Int, rows: Int): HomeGrid {
        val h = rows.coerceIn(1, this.rows)
        if (page in 0..pages && page < MAX_PAGES) {
            val rowsToTry = if (page == pages) listOf(0) else (0..this.rows - h).filter { r ->
                (r until r + h).all { row -> (0 until cols).all { c -> val cell = page * pageSize + row * cols + c; cell !in cells && !blocked(cell) } }
            }
            for (r in rowsToTry) {
                val g = placeWidget(id, page, r, h)
                if (g.widgets.containsKey(id)) return g
            }
        }
        return addWidget(id, h)
    }

    fun removeWidget(id: Int): HomeGrid = copy(widgets = widgets - id, stacks = stacksWithout(id))

    /** Widget [id] (and the rest of its stack) resized to [rows] rows, staying where it is (moved up if needed). */
    fun resizeWidget(id: Int, rows: Int): HomeGrid = widgets[id]?.let { placeStackLead(id, it.page, it.row, rows) } ?: this

    /** Moves widget [id] (and its whole stack) so its top row is at [row] on [page]. */
    fun moveWidgetTo(id: Int, page: Int, row: Int): HomeGrid =
        widgets[id]?.let { placeStackLead(id, page, row, it.rows) } ?: this

    /** Cell (in-page index, 0 until [pageSize]) under a point in one page's coordinates, or null outside it. */
    fun cellAt(x: Float, y: Float, width: Float, height: Float): Int? {
        if (x < 0 || y < 0 || x >= width || y >= height) return null
        val col = (x / (width / cols)).toInt().coerceIn(0, cols - 1)
        val row = (y / (height / rows)).toInt().coerceIn(0, rows - 1)
        return row * cols + col
    }

    /** The free cell closest to [target], preferring its own page. */
    fun nearestEmpty(target: Int, m: Map<Int, String> = cells): Int? {
        val tp = target / pageSize; val tr = target % pageSize / cols; val tc = target % cols
        return (0 until size).filter { it !in m && it != target && !blocked(it) }
            .minByOrNull {
                val p = it / pageSize; val r = it % pageSize / cols; val c = it % cols
                kotlin.math.abs(p - tp) * 10_000 + (r - tr) * (r - tr) + (c - tc) * (c - tc)
            }
    }

    /** Stored as "cols x rows[x pages]|cell=key|…|@id=name␟key␟key" (␟ = U+001F). Keys never contain '|' or ␟. */
    fun serialize(): String = buildString {
        append(cols).append('x').append(rows)
        if (pages > 1) append('x').append(pages)
        cells.toSortedMap().forEach { (c, k) -> append('|').append(c).append('=').append(k) }
        folders.toSortedMap().forEach { (id, f) -> append("|@").append(id).append('=').append((listOf(f.name) + f.keys).joinToString(SEP)) }
        widgets.toSortedMap().forEach { (id, w) -> append("|#").append(id).append('=').append(w.page).append('.').append(w.row).append('.').append(w.rows) }
        stacks.forEach { st -> append("|*").append(st.joinToString(".")) }
    }

    private fun newFolderId(g: HomeGrid): String = generateSequence(1) { it + 1 }.map { "f$it" }.first { it !in g.folders }

    companion object {
        const val FOLDER = "folder:"
        const val DEFAULT_NAME = "Folder"
        const val MAX_PAGES = 10
        private const val SEP = "\u001F"
        fun isFolder(cellValue: String) = cellValue.startsWith(FOLDER)

        fun parse(s: String?): HomeGrid {
            if (s.isNullOrBlank()) return HomeGrid()
            val parts = s.split('|')
            val dims = parts[0].split('x').mapNotNull { it.toIntOrNull() }
            val (cols, rows) = if (dims.size >= 2) dims[0] to dims[1] else 4 to 5
            val pages = dims.getOrNull(2)?.coerceIn(1, MAX_PAGES) ?: 1
            val widgets = parts.drop(1).filter { it.startsWith("#") }.mapNotNull { p ->
                val i = p.indexOf('='); val id = p.substring(1, i.coerceAtLeast(1)).toIntOrNull() ?: return@mapNotNull null
                val n = p.substring(i + 1).split('.').mapNotNull { it.toIntOrNull() }
                if (n.size == 3) id to WidgetPlace(n[0], n[1], n[2]) else null
            }.toMap()
            val stacks = parts.drop(1).filter { it.startsWith("*") }.mapNotNull { p ->
                p.drop(1).split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size >= 2 }
            }
            val cells = parts.drop(1).filterNot { it.startsWith("@") || it.startsWith("#") || it.startsWith("*") }.mapNotNull { p ->
                val i = p.indexOf('='); if (i <= 0) null else p.substring(0, i).toIntOrNull()?.let { it to p.substring(i + 1) }
            }.toMap()
            val folders = parts.drop(1).filter { it.startsWith("@") }.mapNotNull { p ->
                val i = p.indexOf('='); if (i <= 1) return@mapNotNull null
                val items = p.substring(i + 1).split(SEP)
                p.substring(1, i) to Folder(items.first(), items.drop(1).filter { it.isNotEmpty() })
            }.toMap()
            val okWidgets = widgets.filterValues { it.page in 0 until pages && it.rows in 1..rows && it.row in 0..rows - it.rows }.toMutableMap()
            // Keep only stack members that are real widgets, each id in one stack, every stack with >= 2 left.
            val seen = HashSet<Int>()
            val okStacks = stacks.map { st -> st.filter { it in okWidgets && seen.add(it) } }.filter { it.size >= 2 }
            // All members of a stack share the first member's slot.
            for (st in okStacks) { val p = okWidgets.getValue(st.first()); for (m in st) okWidgets[m] = p }
            return HomeGrid(cols, rows, cells.filterKeys { it in 0 until cols * rows * pages }, folders, pages, okWidgets, okStacks)
        }
    }
}
