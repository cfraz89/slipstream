package io.github.cfraz89.slipstream

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.launcher.GuideEvent
import io.github.cfraz89.slipstream.launcher.HomeOverlay
import io.github.cfraz89.slipstream.launcher.ModeNote
import org.json.JSONObject

/** The switchgear mode each app was last used in; one not seen before gets the first. */
object Modes {
    private const val PREF = "switchgear_app_modes"
    /** With no app in front. */
    private const val NO_APP = "none"

    /** Whether the front app's mode isn't the first. */
    var changed by shared { mutableStateOf(false) }
        private set

    @Volatile private var cached: Map<String, String>? = null

    /** The mode the rider last knew of. */
    private var known: String? = null

    private fun saved(context: Context): Map<String, String> = cached ?: run {
        val o = Profiles.global(context).getString(PREF, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        o.keys().asSequence().associateWith { o.optString(it) }.also { cached = it }
    }

    fun current(context: Context, controls: Controls, app: String?) = controls.mode(saved(context)[app ?: NO_APP])

    @Synchronized
    fun next(context: Context, app: String?) {
        val controls = Mappings.active(context)
        if (!controls.switches) return
        val mode = controls.after(current(context, controls, app))
        val key = app ?: NO_APP
        val modes = if (mode.id == controls.modes.first().id) saved(context) - key else saved(context) + (key to mode.id)
        cached = modes
        Profiles.global(context).edit().putString(PREF, JSONObject(modes).toString()).apply()
        HomeOverlay.guide(GuideEvent.ModeChanged)
        announce(controls, mode)
    }

    /** [app] came to the front: says so if its mode isn't the one in use. */
    @Synchronized
    fun entered(context: Context, app: String) {
        val controls = Mappings.active(context)
        val mode = current(context, controls, app)
        val expected = known ?: controls.modes.first().id
        changed = mode.id != controls.modes.first().id
        if (mode.id != expected) announce(controls, mode)
        known = mode.id
    }

    /** Settings changed them. */
    fun reset() {
        known = null
    }

    private fun announce(controls: Controls, mode: Mapping) {
        known = mode.id
        changed = mode.id != controls.modes.first().id
        // Android Auto has no overlay to say it.
        ScreenStream.current?.takeIf { !HomeOverlay.hosted }?.flash(mode.name)
        HomeOverlay.mode = ModeNote(mode.name, controls.pad.hints(mode), controls.modes.map { it.name }, controls.modes.indexOfFirst { it.id == mode.id })
    }
}
