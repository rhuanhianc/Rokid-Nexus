package com.anezium.rokidbus.glasses.session

/** How the session draws its root and Applications. The reducer, the input and the pages are the same in both. */
internal enum class SessionLayout {
    /** One outlined row per stop and per application. */
    LIST,

    /** A status bar and clock over the root, pinned applications as tiles, and Applications as a grid in sections. */
    HOME,
    ;

    companion object {
        fun parse(value: String?): SessionLayout? = entries.firstOrNull { it.name == value?.trim()?.uppercase() }
    }
}

/** What the Applications grid is doing: browsing, choosing a section to jump to, or picking the home's pins. */
internal sealed interface DrawerMode {
    data object Browse : DrawerMode

    data class Index(val selected: Int = 0) : DrawerMode

    data object EditPins : DrawerMode
}

/** The facts the home draws beside the session's own: none of them changes what a swipe or a tap does. */
internal data class HomeChrome(
    val time: String,
    val date: String,
    val notifications: Int = 0,
    val linked: Boolean = true,
    val battery: Int? = null,
    val appCount: Int = 0,
    val pins: Set<String> = emptySet(),
    val bubble: String? = null,
)

/**
 * Applications as the home layout lists them: its two tools first, then the recently opened,
 * then the Rokid screens, the Nexus plugins and the native apps. A recent entry is a copy of its
 * catalog entry under [RECENT_PREFIX], so it opens exactly as the original does.
 */
internal object HomeApps {
    const val TOOL_PREFIX = "home:"
    const val JUMP_KEY = "home:jump"
    const val PINS_KEY = "home:pins"
    const val RECENT_PREFIX = "recent:"
    const val MAX_RECENTS = 6
    const val MAX_PINS = 4

    private val ORDER = listOf("rokid:", "plugin:", "app:")

    fun arrange(apps: List<AppEntry>, recents: List<String>): List<AppEntry> {
        val byKey = apps.associateBy(AppEntry::key)
        val tools = listOf(
            AppEntry(JUMP_KEY, "Jump to", AppKind.NATIVE, icon = IconRef.Glyph("home-jump")),
            AppEntry(PINS_KEY, "Pin to home", AppKind.NATIVE, icon = IconRef.Glyph("home-pin")),
        )
        val recent = recents.mapNotNull(byKey::get).take(MAX_RECENTS).map { it.copy(key = RECENT_PREFIX + it.key) }
        val catalog = apps.sortedBy { app -> ORDER.indexOfFirst { app.key.startsWith(it) }.let { if (it < 0) ORDER.size else it } }
        return tools + recent + catalog
    }

    /** The catalog key a row of the arranged list stands for. */
    fun catalogKey(key: String): String = key.removePrefix(RECENT_PREFIX)

    /** A new recents list with [key] first; tools and unknown keys never enter it. */
    fun opened(recents: List<String>, key: String): List<String> {
        val catalog = catalogKey(key)
        if (catalog.startsWith(TOOL_PREFIX)) return recents
        return (listOf(catalog) + recents.filterNot { it == catalog }).take(MAX_RECENTS)
    }

    /** Pins [key] at the end, or unpins it; a full home keeps its pins. */
    fun togglePin(pins: List<String>, key: String): List<String> {
        val catalog = catalogKey(key)
        return when {
            catalog in pins -> pins - catalog
            pins.size >= MAX_PINS -> pins
            else -> pins + catalog
        }
    }
}

/**
 * Regroups a [SessionScreen] already built for the list layout into the home layout. Every stop
 * and row keeps its place in the order the reducer walks, so one swipe still moves one item and
 * the selection and SELECT agree with the reducer exactly as before; only the drawing changes. A
 * tile row stands for the rows it holds, so the viewport keeps it in view.
 */
internal object HomeLayout {
    const val STATUS_KEY = "home:status"
    const val CLOCK_KEY = "home:clock"
    const val PINS_PER_ROW = 4
    const val DRAWER_COLUMNS = 3

    const val NOW = "NOW"
    const val PINNED = "PINNED"
    const val RECENT = "RECENT"
    private const val TOOLS = "tools"
    private const val ROW_PREFIX = "row:"

    private val SECTIONS = linkedMapOf(
        HomeApps.RECENT_PREFIX to RECENT,
        "rokid:" to "ROKID",
        "plugin:" to "NEXUS",
        "app:" to "APPS",
    )

    fun apply(layout: SessionLayout, state: SessionState, screen: SessionScreen, chrome: HomeChrome, mode: DrawerMode = DrawerMode.Browse): SessionScreen =
        when {
            layout == SessionLayout.LIST -> screen
            // Opening a plugin keeps the screen it was opened from, drawn as that screen.
            state is SessionState.Launching -> apply(layout, state.previous, screen, chrome, mode)
            state is SessionState.Root -> root(screen, chrome)
            drawerShown(state) -> when (mode) {
                is DrawerMode.Index -> index(screen, mode.selected)
                else -> drawer(screen, chrome, editing = mode == DrawerMode.EditPins)
            }
            else -> screen
        }

    /** The Applications grid is on top, drawn as a page of rows rather than a panel. */
    fun drawerShown(state: SessionState): Boolean =
        (state as? SessionState.InPage)?.frames?.lastOrNull()?.let { it.pageId == RootStops.APPLICATIONS_PAGE_ID && it.panel == null } == true

    fun root(screen: SessionScreen, chrome: HomeChrome): SessionScreen {
        val out = mutableListOf<ScreenBlock>(
            ScreenBlock.StatusBar(STATUS_KEY, chrome.notifications, chrome.linked, chrome.battery),
            ScreenBlock.Clock(CLOCK_KEY, chrome.time, chrome.date),
        )
        val owners = mutableMapOf<String, String>()
        val pins = mutableListOf<ScreenBlock.Row>()
        val places = mutableListOf<ScreenBlock.Row>()
        var nowLabelled = false
        fun flushPins() {
            if (pins.isEmpty()) return
            out += ScreenBlock.Text("section:$PINNED", PINNED, TextRole.SECTION)
            pins.chunked(PINS_PER_ROW).forEachIndexed { index, chunk ->
                val key = "tiles:pins:$index"
                out += ScreenBlock.Tiles(key, chunk.map { Tile(it.key, it.label, it.icon, it.selected, it.enabled) }, PINS_PER_ROW)
                chunk.forEach { owners[it.key] = key }
            }
            pins.clear()
        }
        for (block in screen.blocks) {
            when {
                block is ScreenBlock.Card -> {
                    if (!nowLabelled) {
                        out += ScreenBlock.Text("section:$NOW", NOW, TextRole.SECTION)
                        nowLabelled = true
                    }
                    out += block.copy(compact = true)
                }
                block is ScreenBlock.Row && block.key.startsWith(RootStops.FAVOURITE_PREFIX) -> pins += block
                block is ScreenBlock.Row && (block.key == RootStops.NOTIFICATIONS_PAGE_ID || block.key == RootStops.APPLICATIONS_PAGE_ID) -> {
                    flushPins()
                    places += block
                }
                else -> {
                    flushPins()
                    out += block
                }
            }
        }
        flushPins()
        if (places.isNotEmpty()) {
            val key = "tiles:places"
            out += ScreenBlock.Tiles(
                key,
                places.map {
                    val apps = it.key == RootStops.APPLICATIONS_PAGE_ID
                    Tile(it.key, if (apps) "All apps" else it.label, it.icon, it.selected, it.enabled, badge = if (apps) chrome.appCount.toString() else it.trail)
                },
                places.size,
                inline = true,
            )
            places.forEach { owners[it.key] = key }
        }
        return screen.copy(header = null, blocks = out, focusKey = screen.focusKey?.let { owners[it] ?: it })
    }

    fun drawer(screen: SessionScreen, chrome: HomeChrome, editing: Boolean = false): SessionScreen {
        val out = mutableListOf<ScreenBlock>()
        val owners = mutableMapOf<String, String>()
        val counts = mutableMapOf<String, Int>()
        var pending = mutableListOf<ScreenBlock.Row>()
        var group: String? = null

        fun flush() {
            val name = group ?: return
            if (pending.isEmpty()) return
            val tools = name == TOOLS
            val index = counts.getOrDefault(name, 0).also { counts[name] = it + 1 }
            val key = "tiles:$name:$index"
            out += ScreenBlock.Tiles(
                key,
                pending.map {
                    val catalog = HomeApps.catalogKey(it.key.removePrefix(ROW_PREFIX))
                    val origin = if (name == RECENT) sectionOf(ROW_PREFIX + catalog) else null
                    Tile(it.key, it.label, it.icon, it.selected, it.enabled && !it.tombstone, pinned = catalog in chrome.pins, caption = origin)
                },
                if (tools) pending.size else DRAWER_COLUMNS,
                inline = tools,
                outlined = tools,
            )
            pending.forEach { owners[it.key] = key }
            pending = mutableListOf()
        }

        for (block in screen.blocks) {
            val name = (block as? ScreenBlock.Row)?.let { groupOf(it.key) }
            if (name == null) {
                flush()
                group = null
                out += block
                continue
            }
            if (name != group) {
                flush()
                group = name
                if (name != TOOLS) out += ScreenBlock.Text("section:$name", name, TextRole.SECTION)
            }
            pending += block as ScreenBlock.Row
            if (name != TOOLS && pending.size == DRAWER_COLUMNS) flush()
        }
        flush()

        val focus = screen.focusKey
        val section = focus?.let(::sectionOf)
        val header = if (editing) {
            ScreenHeader("PIN TO HOME", "${chrome.pins.size}/${HomeApps.MAX_PINS}")
        } else {
            ScreenHeader("APPS", listOfNotNull(section, chrome.appCount.toString()).joinToString(" · "))
        }
        return screen.copy(
            header = header,
            blocks = out,
            focusKey = focus?.let { owners[it] ?: it },
            hint = if (editing) ScreenHint("tap pin / unpin", "back done") else screen.hint,
            bubble = chrome.bubble,
            scrollbar = true,
        )
    }

    /** The jump list over the grid: every section with its count, the chosen one outlined. */
    fun index(screen: SessionScreen, selected: Int): SessionScreen {
        val sections = sections(screen)
        return SessionScreen(
            ScreenHeader("JUMP TO"),
            sections.mapIndexed { i, (name, count) ->
                ScreenBlock.Row("jump:$name", name, sub = "$count apps", selected = i == selected.coerceIn(0, sections.lastIndex.coerceAtLeast(0)))
            },
            ScreenHint("tap go", "back cancel"),
            focusKey = sections.getOrNull(selected)?.let { "jump:${it.first}" },
        )
    }

    /** The sections of the list-layout Applications screen, in order, with their app counts. */
    fun sections(screen: SessionScreen): List<Pair<String, Int>> =
        rowKeys(screen).mapNotNull(::sectionOf).groupingBy { it }.eachCount().toList()

    /** The position, among the page's rows, of the first app of [section]; null when it has none. */
    fun firstRowOf(screen: SessionScreen, section: String): Int? =
        rowKeys(screen).indexOfFirst { sectionOf(it) == section }.takeIf { it >= 0 }

    /** The catalog section of an Applications row, or null for a tool, More, or a tombstone. */
    fun sectionOf(blockKey: String): String? {
        if (!blockKey.startsWith(ROW_PREFIX)) return null
        val key = blockKey.removePrefix(ROW_PREFIX)
        return SECTIONS.entries.firstOrNull { key.startsWith(it.key) }?.value
    }

    private fun groupOf(blockKey: String): String? =
        if (blockKey.removePrefix(ROW_PREFIX).startsWith(HomeApps.TOOL_PREFIX) && blockKey.startsWith(ROW_PREFIX)) TOOLS else sectionOf(blockKey)

    /** The page's rows in the order the reducer counts them; a tombstone is drawn, not counted. */
    private fun rowKeys(screen: SessionScreen): List<String> =
        screen.blocks.filterIsInstance<ScreenBlock.Row>().map { it.key }.filter { it != "tombstone" }
}

/**
 * Stretches a run of quick swipes in one direction over the Applications grid: the first three
 * move one app, the next three a whole row, then three rows at a time. A pause or a turn back
 * starts again at one app.
 */
internal class ScrollAccelerator(private val windowMs: Long = WINDOW_MS) {
    private var lastMs = Long.MIN_VALUE
    private var lastDelta = 0
    private var streak = 0

    fun steps(delta: Int, nowMs: Long): Int {
        val quick = lastMs != Long.MIN_VALUE && nowMs - lastMs in 0..windowMs
        streak = if (delta == lastDelta && quick) streak + 1 else 0
        lastMs = nowMs
        lastDelta = delta
        return when {
            streak >= 6 -> 3 * HomeLayout.DRAWER_COLUMNS
            streak >= 3 -> HomeLayout.DRAWER_COLUMNS
            else -> 1
        }
    }

    companion object {
        // shortcut: picked without measuring the temple pad's swipe rate; tune on the glasses.
        const val WINDOW_MS = 350L
    }
}
