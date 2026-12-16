package com.anezium.rokidbus.glasses

import android.content.pm.ActivityInfo
import com.anezium.rokidbus.glasses.session.TypedPageItems
import com.anezium.rokidbus.shared.PageSurfaceContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class RokidScreensTest {
    private val context = RuntimeEnvironment.getApplication()

    @Test
    fun everyKeyIsAValidLocalActionAndRoundTrips() {
        assertEquals(RokidScreens.screens.size, RokidScreens.screens.map { it.id }.toSet().size)
        RokidScreens.screens.forEach { screen ->
            val key = RokidScreens.key(screen)
            assertTrue(key, PageSurfaceContract.isValidId(TypedPageItems.LOCAL_PREFIX + key))
            assertEquals(screen, RokidScreens.byKey(key))
        }
        assertNull(RokidScreens.byKey("rokid:unknown"))
        assertNull(RokidScreens.byKey("app:translate"))
    }

    @Test
    fun onlyInstalledExportedScreensAreAvailable() {
        val (translate, music, gallery) = RokidScreens.screens.let { s -> Triple(s[0], s[3], s[5]) }
        install(translate, exported = true)
        install(music, exported = true)
        install(gallery, exported = false)

        assertEquals(listOf(translate, music), RokidScreens.available(context))
    }

    @Test
    fun anUnknownKeyDoesNotLaunch() {
        assertFalse(RokidScreens.launch(context, "rokid:unknown"))
    }

    private fun install(screen: RokidScreens.Screen, exported: Boolean) {
        val component = RokidScreens.component(screen)
        shadowOf(context.packageManager).addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = component.packageName
                name = component.className
                this.exported = exported
            },
        )
    }
}
