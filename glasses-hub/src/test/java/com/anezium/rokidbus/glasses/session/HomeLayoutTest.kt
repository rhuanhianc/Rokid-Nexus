package com.anezium.rokidbus.glasses.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private val chrome = HomeChrome("10:00", "Monday", notifications = 3, appCount = 30, pins = setOf("plugin:paseo"))

    private fun row(key: String, selected: Boolean = false, trail: String? = null) =
        ScreenBlock.Row(key, key.substringAfterLast(':'), trail = trail, selected = selected)

    private fun card(key: String, selected: Boolean = false) =
        ScreenBlock.Card(key, "MEDIA DECK", null, "Song", "Artist", null, figure = false, ended = false, selected = selected)

    private fun keys(screen: SessionScreen) = screen.blocks.map { it.key }

    private fun tiles(screen: SessionScreen, key: String) = screen.blocks.first { it.key == key } as ScreenBlock.Tiles

    @Test
    fun theListLayoutIsUntouched() {
        val screen = SessionScreen(ScreenHeader("NEXUS"), listOf(row("a")), null)
        assertSame(screen, HomeLayout.apply(SessionLayout.LIST, SessionState.Root(emptyList()), screen, chrome))
    }

    @Test
    fun theRootIsStatusClockNowPinnedAndPlaces() {
        val fav = RootStops.FAVOURITE_PREFIX
        val screen = SessionScreen(
            ScreenHeader("NEXUS"),
            listOf(
                card("media", selected = true),
                row("${fav}a"), row("${fav}b"), row("${fav}c"), row("${fav}d"), row("${fav}e"),
                row(RootStops.NOTIFICATIONS_PAGE_ID, trail = "3"), row(RootStops.APPLICATIONS_PAGE_ID),
            ),
            null,
            focusKey = "media",
        )
        val home = HomeLayout.apply(SessionLayout.HOME, SessionState.Root(emptyList()), screen, chrome)

        assertNull(home.header)
        assertEquals(
            listOf(
                HomeLayout.STATUS_KEY, HomeLayout.CLOCK_KEY, "section:NOW", "media",
                "section:PINNED", "tiles:pins:0", "tiles:pins:1", "tiles:places",
            ),
            keys(home),
        )
        assertTrue((home.blocks[3] as ScreenBlock.Card).compact)
        assertEquals("media", home.focusKey)
        val places = tiles(home, "tiles:places")
        assertTrue(places.inline)
        assertEquals(listOf("notifications" to "3", "All apps" to "30"), places.tiles.map { it.label to it.badge })
    }

    @Test
    fun openingFromTheHomeKeepsTheHomeOnScreen() {
        val screen = SessionScreen(ScreenHeader("NEXUS"), listOf(row(RootStops.APPLICATIONS_PAGE_ID)), null, status = "Opening Paseo…")
        val launching = SessionState.Launching("paseo", token = 1, deadlineMs = 0, previous = SessionState.Root(emptyList()))
        val shown = HomeLayout.apply(SessionLayout.HOME, launching, screen, chrome)
        assertNull(shown.header)
        assertEquals(HomeLayout.STATUS_KEY, shown.blocks.first().key)
        assertEquals("Opening Paseo…", shown.status)
    }

    @Test
    fun aSelectedPlaceFocusesItsTileRow() {
        val screen = SessionScreen(null, listOf(row(RootStops.NOTIFICATIONS_PAGE_ID), row(RootStops.APPLICATIONS_PAGE_ID, selected = true)), null, focusKey = RootStops.APPLICATIONS_PAGE_ID)
        assertEquals("tiles:places", HomeLayout.root(screen, chrome).focusKey)
    }

    private val drawerScreen = SessionScreen(
        ScreenHeader("APPLICATIONS", "5/9"),
        listOf(
            row("row:home:jump"), row("row:home:pins"),
            row("row:recent:plugin:paseo"),
            row("row:rokid:translate"), row("row:rokid:chat"),
            row("row:plugin:lens"), row("row:plugin:news"), row("row:plugin:otps"), row("row:plugin:paseo", selected = true),
            row("row:app:org.videolan.vlc"),
            row("row:more"),
        ),
        null,
        focusKey = "row:plugin:paseo",
    )

    @Test
    fun theDrawerHasToolsThenSectionsInRowsOfThree() {
        val drawer = HomeLayout.drawer(drawerScreen, chrome)
        assertEquals(
            listOf(
                "tiles:tools:0",
                "section:RECENT", "tiles:RECENT:0",
                "section:ROKID", "tiles:ROKID:0",
                "section:NEXUS", "tiles:NEXUS:0", "tiles:NEXUS:1",
                "section:APPS", "tiles:APPS:0",
                "row:more",
            ),
            keys(drawer),
        )
        assertEquals("tiles:NEXUS:1", drawer.focusKey)
        assertEquals("APPS" to "NEXUS · 30", drawer.header?.title to drawer.header?.trail)
        assertTrue(tiles(drawer, "tiles:tools:0").inline)
        // The pin mark follows the catalog key, recent copy included.
        assertTrue(tiles(drawer, "tiles:RECENT:0").tiles.single().pinned)
        assertTrue(tiles(drawer, "tiles:NEXUS:1").tiles.single().pinned)
    }

    @Test
    fun editingPinsSaysSoInTheHeaderAndHint() {
        val drawer = HomeLayout.drawer(drawerScreen, chrome, editing = true)
        assertEquals("PIN TO HOME" to "1/4", drawer.header?.title to drawer.header?.trail)
        assertEquals("tap pin / unpin", drawer.hint?.action)
    }

    @Test
    fun theIndexListsSectionsAndFindsTheirFirstRow() {
        assertEquals(listOf("RECENT" to 1, "ROKID" to 2, "NEXUS" to 4, "APPS" to 1), HomeLayout.sections(drawerScreen))
        assertEquals(3, HomeLayout.firstRowOf(drawerScreen, "ROKID"))
        assertEquals(9, HomeLayout.firstRowOf(drawerScreen, "APPS"))
        val index = HomeLayout.index(drawerScreen, 2)
        assertEquals("jump:NEXUS", index.focusKey)
        assertEquals("4 apps", (index.blocks[2] as ScreenBlock.Row).sub)
    }

    @Test
    fun onlyCatalogRowsHaveASection() {
        assertEquals("ROKID", HomeLayout.sectionOf("row:rokid:music"))
        assertEquals("RECENT", HomeLayout.sectionOf("row:recent:rokid:music"))
        assertNull(HomeLayout.sectionOf("row:home:jump"))
        assertNull(HomeLayout.sectionOf("row:more"))
        assertNull(HomeLayout.sectionOf("plugin:lens"))
    }

    @Test
    fun aRemovedApplicationIsAnInertTile() {
        val gone = ScreenBlock.Row("row:app:gone", "Gone", enabled = false, tombstone = true, selected = true)
        val tile = (HomeLayout.drawer(SessionScreen(null, listOf(gone), null), chrome).blocks.last() as ScreenBlock.Tiles).tiles.single()
        assertFalse(tile.enabled)
    }

    @Test
    fun appsAreArrangedToolsRecentsRokidNexusApps() {
        val apps = listOf(
            AppEntry("plugin:lens", "Lens", AppKind.PAGES, "lens"),
            AppEntry("app:vlc", "VLC", AppKind.NATIVE),
            AppEntry("rokid:translate", "Translate", AppKind.NATIVE),
        )
        val arranged = HomeApps.arrange(apps, recents = listOf("app:vlc", "gone"))
        assertEquals(
            listOf(HomeApps.JUMP_KEY, HomeApps.PINS_KEY, "recent:app:vlc", "rokid:translate", "plugin:lens", "app:vlc"),
            arranged.map { it.key },
        )
    }

    @Test
    fun recentsAndPinsKeepCatalogKeys() {
        assertEquals(listOf("app:b", "app:a"), HomeApps.opened(listOf("app:a", "app:b"), "recent:app:b"))
        assertEquals(listOf("app:a"), HomeApps.opened(listOf("app:a"), HomeApps.JUMP_KEY))
        assertEquals((1..6).map { "app:$it" }, HomeApps.opened((2..7).map { "app:$it" }, "app:1"))
        val full = listOf("a", "b", "c", "d")
        assertEquals(full, HomeApps.togglePin(full, "e"))
        assertEquals(listOf("a", "c", "d"), HomeApps.togglePin(full, "recent:b"))
        assertEquals(listOf("a", "e"), HomeApps.togglePin(listOf("a"), "e"))
    }

    @Test
    fun quickSwipesInOneDirectionStretchTheStep() {
        val scroll = ScrollAccelerator(windowMs = 300)
        val steps = (0 until 8).map { scroll.steps(1, it * 200L) }
        assertEquals(listOf(1, 1, 1, 3, 3, 3, 9, 9), steps)
        assertEquals(1, scroll.steps(1, 7 * 200L + 1_000))
        assertEquals(1, scroll.steps(-1, 7 * 200L + 1_100))
    }
}
