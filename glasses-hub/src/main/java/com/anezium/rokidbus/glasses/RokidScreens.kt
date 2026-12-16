package com.anezium.rokidbus.glasses

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * The Rokid launcher's own screens, opened by explicit component. Every activity below is
 * exported by `com.rokid.os.sprite.launcher` on RV101 firmware; a firmware that lacks one, or no
 * longer exports it, simply leaves it out of the catalog.
 *
 * Closing one of them lands on the Rokid home, the task they live in, not on the session. The
 * camera page is left out: it is the capture scene the temple button drives, and opened on its
 * own it stays black.
 */
internal object RokidScreens {
    const val PACKAGE = "com.rokid.os.sprite.launcher"

    /** The catalog key prefix, beside the native apps' `app:` and the plugins' `plugin:`. */
    const val KEY_PREFIX = "rokid:"

    internal data class Screen(val id: String, val label: String, val activity: String, val glyph: String)

    val screens = listOf(
        Screen("translate", "Translate", ".page.translate.TranslatePageActivity", "translate"),
        Screen("chat", "Rokid AI", ".page.chat.ChatPageActivity", "mic"),
        Screen("teleprompter", "Teleprompter", ".page.wordtips.WordTipsPageActivity", "teleprompter"),
        Screen("music", "Music", ".page.music.MusicPageActivity", "play"),
        Screen("navigation", "Navigation", ".page.navigation.NavigationOverseaPageActivity", "straight"),
        Screen("gallery", "Gallery", ".page.gallery.StorageImageShowActivity", "gallery"),
        Screen("settings", "Rokid Settings", ".setting.SettingPageActivity", "settings"),
    )

    fun key(screen: Screen): String = KEY_PREFIX + screen.id

    fun component(screen: Screen) = ComponentName(PACKAGE, PACKAGE + screen.activity)

    fun byKey(key: String): Screen? =
        key.takeIf { it.startsWith(KEY_PREFIX) }?.removePrefix(KEY_PREFIX)?.let { id -> screens.firstOrNull { it.id == id } }

    /** The screens this device has and lets another app open. */
    fun available(context: Context): List<Screen> = screens.filter { screen ->
        runCatching { context.packageManager.getActivityInfo(component(screen), PackageManager.MATCH_DEFAULT_ONLY).exported }
            .getOrDefault(false)
    }

    /** True when the screen opened; false for an unknown key or a screen this device refuses. */
    fun launch(context: Context, key: String): Boolean {
        val screen = byKey(key) ?: return false
        return try {
            context.startActivity(Intent().setComponent(component(screen)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }
}
