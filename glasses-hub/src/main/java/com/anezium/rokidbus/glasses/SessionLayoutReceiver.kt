package com.anezium.rokidbus.glasses

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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
