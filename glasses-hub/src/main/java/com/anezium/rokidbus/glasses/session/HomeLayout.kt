package com.anezium.rokidbus.glasses.session

/** How the session draws its root and Applications. The reducer, the input and the pages are the same in both. */
internal enum class SessionLayout {
    /** One outlined row per stop and per application. */
    LIST,

    /** A clock over the root, pinned applications as tiles, and Applications as a grid in sections. */
    HOME,
    ;

    companion object {
        fun parse(value: String?): SessionLayout? = entries.firstOrNull { it.name == value?.trim()?.uppercase() }
    }
}

/**
 * Regroups a [SessionScreen] already built for the list layout into the home layout. Every stop
 * and row keeps its place in the order the reducer walks, so one swipe still moves one item and
 * the selection, the hint and SELECT agree with the reducer exactly as before; only the drawing
 * changes. A tile row stands for the rows it holds, so the viewport keeps it in view.
 */
internal object HomeLayout {
    const val CLOCK_KEY = "home:clock"
    const val PINS_PER_ROW = 4
    const val DRAWER_COLUMNS = 3

    private const val ROW_PREFIX = "row:"

    /** Applications sections by catalog key prefix, in the catalog's own order. */
    private val SECTIONS = linkedMapOf("plugin:" to "NEXUS", "app:" to "APPS", "rokid:" to "ROKID")

    fun apply(layout: SessionLayout, state: SessionState, screen: SessionScreen, time: String, date: String): SessionScreen =
        when {
            layout == SessionLayout.LIST -> screen
            state is SessionState.Root -> root(screen, time, date)
            state is SessionState.InPage && drawerShown(state) -> drawer(screen)
            else -> screen
        }

    /** The Applications grid is on top, drawn as a page of rows rather than a panel. */
    fun drawerShown(state: SessionState): Boolean =
        (state as? SessionState.InPage)?.frames?.lastOrNull()?.let { it.pageId == RootStops.APPLICATIONS_PAGE_ID && it.panel == null } == true

    fun root(screen: SessionScreen, time: String, date: String): SessionScreen {
        val grouped = group(screen.blocks, PINS_PER_ROW) { block ->
            (block as? ScreenBlock.Row)?.takeIf { it.key.startsWith(RootStops.FAVOURITE_PREFIX) }?.let { "home:pins" }
        }
        return screen.copy(
            header = null,
            blocks = listOf(ScreenBlock.Clock(CLOCK_KEY, time, date)) + grouped.blocks,
            focusKey = screen.focusKey?.let { grouped.owners[it] ?: it },
        )
    }

    fun drawer(screen: SessionScreen): SessionScreen {
        val grouped = group(screen.blocks, DRAWER_COLUMNS, sectionLabels = true) { block ->
            (block as? ScreenBlock.Row)?.let { sectionOf(it.key) }
        }
        return screen.copy(blocks = grouped.blocks, focusKey = screen.focusKey?.let { grouped.owners[it] ?: it })
    }

    /** The section label of an Applications row, or null for a row that is not an application (More, a tombstone). */
    fun sectionOf(blockKey: String): String? {
        if (!blockKey.startsWith(ROW_PREFIX)) return null
        val catalogKey = blockKey.removePrefix(ROW_PREFIX)
        return SECTIONS.entries.firstOrNull { catalogKey.startsWith(it.key) }?.value
    }

    private class Grouped(val blocks: List<ScreenBlock>, val owners: Map<String, String>)

    /**
     * Runs of consecutive rows that [groupOf] names become tile rows of [columns]; every other
     * block stays where it was. [owners] maps each grouped row's key to its tile row's key.
     */
    private fun group(
        blocks: List<ScreenBlock>,
        columns: Int,
        sectionLabels: Boolean = false,
        groupOf: (ScreenBlock) -> String?,
    ): Grouped {
        val out = mutableListOf<ScreenBlock>()
        val owners = mutableMapOf<String, String>()
        val labelled = mutableSetOf<String>()
        val counts = mutableMapOf<String, Int>()
        var pending = mutableListOf<ScreenBlock.Row>()
        var pendingGroup: String? = null

        fun flush() {
            val name = pendingGroup ?: return
            if (pending.isEmpty()) return
            val index = counts.getOrDefault(name, 0)
            counts[name] = index + 1
            val key = "tiles:$name:$index"
            out += ScreenBlock.Tiles(key, pending.map { Tile(it.key, it.label, it.icon, it.selected, it.enabled && !it.tombstone) }, columns)
            pending.forEach { owners[it.key] = key }
            pending = mutableListOf()
        }

        for (block in blocks) {
            val name = groupOf(block)
            if (name == null) {
                flush()
                pendingGroup = null
                out += block
                continue
            }
            if (name != pendingGroup) {
                flush()
                pendingGroup = name
                if (sectionLabels && labelled.add(name)) out += ScreenBlock.Text("section:$name", name, TextRole.SECTION)
            }
            pending += block as ScreenBlock.Row
            if (pending.size == columns) flush()
        }
        flush()
        return Grouped(out, owners)
    }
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
