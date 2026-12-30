package io.github.cfraz89.slipstream

import android.content.Context
import io.github.cfraz89.slipstream.launcher.HomeDash
import org.json.JSONObject

/** The switchgear mode each app was last used in on each device; one not seen before gets the first. */
object Modes {
    private const val PREF = "switchgear_app_modes"
    /** With no app in front. */
    private const val NO_APP = "none"
    /** Things chosen in the dash before a mode is no longer new to the rider. */
    private const val NEW_USES = 3

    /** By device, then app. */
    @Volatile private var cached: Map<String, Map<String, String>>? = null

    /** The mode the rider last knew of. */
    private var known: String? = null

    private fun saved(context: Context) = cached ?: run {
        val all = Profiles.global(context).getString(PREF, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        all.keys().asSequence().associateWith { device ->
            val apps = all.optJSONObject(device) ?: JSONObject()
            apps.keys().asSequence().associateWith { apps.optString(it) }
        }.also { cached = it }
    }

    private fun device(context: Context) = Mappings.activeAddress(context).orEmpty()

    fun current(context: Context, controls: Controls, app: String?) =
        controls.mode(saved(context)[device(context)]?.get(app ?: NO_APP))

    fun next(context: Context, app: String?) {
        val controls = Mappings.active(context)
        choose(context, app, controls.after(current(context, controls, app)).id)
    }

    /** [app] uses mode [id] from here on. */
    @Synchronized
    fun choose(context: Context, app: String?, id: String) {
        val controls = Mappings.active(context)
        val mode = controls.mode(id)
        val key = app ?: NO_APP
        val apps = saved(context)[device(context)].orEmpty()
        val modes = saved(context) + (device(context) to if (mode.id == controls.modes.first().id) apps - key else apps + (key to mode.id))
        cached = modes
        Profiles.global(context).edit().putString(PREF, JSONObject(modes).toString()).apply()
        show(context, controls, mode)
        announce(mode)
    }

    /** [app] came to the front: names its mode if that's new to a rider using the buttons, or not the one in use. */
    @Synchronized
    fun entered(context: Context, app: String?) {
        val controls = Mappings.active(context)
        val mode = current(context, controls, app)
        show(context, controls, mode)
        // Home has the dash up, which shows it.
        val teach = isNew(context, mode) && !HomeDash.byTouch
        if (app != null && (teach || mode.id != (known ?: controls.modes.first().id))) announce(mode)
        known = mode.id
    }

    /** Something in the dash was chosen by button, with [app] in front. */
    @Synchronized
    fun used(context: Context, app: String?) {
        val controls = Mappings.active(context)
        val mode = current(context, controls, app)
        if (!isNew(context, mode)) return
        Profiles.global(context).edit().putInt(usesKey(context, mode), uses(context, mode) + 1).apply()
        show(context, controls, mode)
    }

    private fun usesKey(context: Context, mode: Mapping) = "switchgear_uses:${device(context)}:${mode.id}"

    private fun uses(context: Context, mode: Mapping) = Profiles.global(context).getInt(usesKey(context, mode), 0)

    private fun isNew(context: Context, mode: Mapping) = uses(context, mode) < NEW_USES

    /** Settings changed them. */
    fun reset() {
        known = null
    }

    private fun show(context: Context, controls: Controls, mode: Mapping) {
        HomeDash.pad = Dash.pad(context, controls, mode)?.copy(isNew = isNew(context, mode))
    }

    private fun announce(mode: Mapping) {
        known = mode.id
        HomeDash.mode = HomeDash.pad?.current
    }
}
