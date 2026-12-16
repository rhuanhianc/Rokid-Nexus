package com.anezium.rokidbus.glasses

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.anezium.rokidbus.glasses.session.HomeApps
import com.anezium.rokidbus.glasses.session.SessionLayout

/** The session layout the glasses keep across restarts; LIST until someone picks HOME. */
internal object SessionLayoutPreference {
    private const val PREFS = "nexus_session_layout"
    private const val KEY = "layout"

    @Volatile
    var current: SessionLayout = SessionLayout.LIST
        private set

    fun load(context: Context) {
        current = SessionLayout.parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)) ?: SessionLayout.LIST
    }

    fun set(context: Context, layout: SessionLayout) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, layout.name).apply()
        current = layout
    }
}

/**
 * The home layout's own lists, kept on the glasses: the recently opened applications and the
 * pins. Pins start as the phone's favourites until the wearer picks their own on the glasses.
 */
internal object HomeStore {
    private const val PREFS = "nexus_home"
    private const val RECENTS = "recents"
    private const val PINS = "pins"

    var recents: List<String> = emptyList()
        private set
    private var ownPins: List<String>? = null

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        recents = read(prefs.getString(RECENTS, null)).orEmpty()
        ownPins = read(prefs.getString(PINS, null))
    }

    fun pins(phoneFavourites: List<String>): List<String> = ownPins ?: phoneFavourites.take(HomeApps.MAX_PINS)

    fun setPins(context: Context?, pins: List<String>) {
        ownPins = pins
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(PINS, org.json.JSONArray(pins).toString())?.apply()
    }

    fun opened(context: Context?, key: String) {
        recents = HomeApps.opened(recents, key)
        context?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(RECENTS, org.json.JSONArray(recents).toString())?.apply()
    }

    private fun read(json: String?): List<String>? = json?.let { value ->
        runCatching { org.json.JSONArray(value) }.getOrNull()?.let { array -> (0 until array.length()).map(array::optString).filter(String::isNotBlank) }
    }
}

/**
 * Picks the session layout, LIST or HOME; the next draw uses it. Exposed like
 * [SetLauncherBackendReceiver], behind `android.permission.DUMP`, which `adb shell am broadcast`
 * holds and no app does.
 */
class SetSessionLayoutReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val requested = intent.getStringExtra(EXTRA_LAYOUT)
        val layout = SessionLayout.parse(requested)
        val result = if (layout == null) {
            "ignored: unknown layout=$requested"
        } else {
            SessionLayoutPreference.set(context, layout)
            NexusSession.redraw()
            "layout=${layout.name}"
        }
        log("Set session layout broadcast result: $result")
    }

    private companion object {
        const val EXTRA_LAYOUT = "layout"
    }
}
