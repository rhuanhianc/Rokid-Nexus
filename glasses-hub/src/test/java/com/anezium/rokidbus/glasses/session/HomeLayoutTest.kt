package com.anezium.rokidbus.glasses.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HomeLayoutTest {
    private fun row(key: String, selected: Boolean = false) = ScreenBlock.Row(key, key.substringAfterLast(':'), selected = selected)

    private fun keys(screen: SessionScreen) = screen.blocks.map { it.key }

    private fun tiles(screen: SessionScreen, key: String) =
        (screen.blocks.first { it.key == key } as ScreenBlock.Tiles).tiles.map { it.key }

    @Test
    fun theListLayoutIsUntouched() {
        val screen = SessionScreen(ScreenHeader("NEXUS"), listOf(row("a")), null)
        assertSame(screen, HomeLayout.apply(SessionLayout.LIST, SessionState.Root(emptyList()), screen, "10:00", "Monday"))
    }

    @Test
    fun theRootGetsAClockAndItsPinsAsTilesOfFour() {
        val fav = RootStops.FAVOURITE_PREFIX
        val screen = SessionScreen(
            ScreenHeader("NEXUS"),
            listOf(row("activity"), row("${fav}a"), row("${fav}b"), row("${fav}c"), row("${fav}d"), row("${fav}e", selected = true), row(RootStops.APPLICATIONS_PAGE_ID)),
            null,
            focusKey = "${fav}e",
        )
        val home = HomeLayout.apply(SessionLayout.HOME, SessionState.Root(emptyList()), screen, "10:00", "Monday")

        assertNull(home.header)
        assertEquals(
            listOf(HomeLayout.CLOCK_KEY, "activity", "tiles:home:pins:0", "tiles:home:pins:1", RootStops.APPLICATIONS_PAGE_ID),
            keys(home),
        )
        assertEquals(listOf("${fav}a", "${fav}b", "${fav}c", "${fav}d"), tiles(home, "tiles:home:pins:0"))
        assertEquals("tiles:home:pins:1", home.focusKey)
        val clock = home.blocks.first() as ScreenBlock.Clock
        assertEquals("10:00" to "Monday", clock.time to clock.date)
    }

    @Test
    fun theDrawerGroupsApplicationsBySectionInRowsOfThree() {
        val screen = SessionScreen(
            ScreenHeader("APPLICATIONS", "5/8"),
            listOf(
                row("row:plugin:lens"), row("row:plugin:news"), row("row:plugin:otps"), row("row:plugin:paseo", selected = true),
                row("row:app:org.videolan.vlc"),
                row("row:rokid:translate"), row("row:rokid:chat"),
                row("row:more"),
            ),
            null,
            focusKey = "row:plugin:paseo",
        )
        val drawer = HomeLayout.drawer(screen)

        assertEquals(
            listOf(
                "section:NEXUS", "tiles:NEXUS:0", "tiles:NEXUS:1",
                "section:APPS", "tiles:APPS:0",
                "section:ROKID", "tiles:ROKID:0",
                "row:more",
            ),
            keys(drawer),
        )
        assertEquals(listOf("row:plugin:paseo"), tiles(drawer, "tiles:NEXUS:1"))
        assertEquals("tiles:NEXUS:1", drawer.focusKey)
        assertEquals("5/8", drawer.header?.trail)
    }

    @Test
    fun onlyCatalogRowsHaveASection() {
        assertEquals("ROKID", HomeLayout.sectionOf("row:rokid:music"))
        assertNull(HomeLayout.sectionOf("row:more"))
        assertNull(HomeLayout.sectionOf("tombstone"))
        assertNull(HomeLayout.sectionOf("plugin:lens"))
    }

    @Test
    fun aRemovedApplicationIsAnInertTile() {
        val gone = ScreenBlock.Row("row:app:gone", "Gone", enabled = false, tombstone = true, selected = true)
        val drawer = HomeLayout.drawer(SessionScreen(null, listOf(gone), null, focusKey = gone.key))
        val tile = (drawer.blocks.last() as ScreenBlock.Tiles).tiles.single()
        assertFalse(tile.enabled)
    }

    @Test
    fun quickSwipesInOneDirectionStretchTheStep() {
        val scroll = ScrollAccelerator(windowMs = 300)
        val steps = (0 until 8).map { scroll.steps(1, it * 200L) }
        assertEquals(listOf(1, 1, 1, 3, 3, 3, 9, 9), steps)
        // A pause starts again at one app, and so does a turn back.
        assertEquals(1, scroll.steps(1, 7 * 200L + 1_000))
        assertEquals(1, scroll.steps(-1, 7 * 200L + 1_100))
    }
}
