package io.github.cfraz89.slipstream

import android.content.Context
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.NamedMode
import io.github.cfraz89.slipstream.launcher.R as LauncherR

/** The switchgear mode each app is in on the device, by its [AppOverride]; the rest get [Controls.default]. */
object Modes {
    /** Things chosen in the dash before a device's buttons are no longer new to the rider. */
    private const val NEW_USES = 3

    /** The mode the rider last knew of. */
    private var known: String? = null

    private fun device(context: Context) = Mappings.activeAddress(context).orEmpty()

    /** With no [app] in front, the default. */
    fun current(context: Context, controls: Controls, app: String?) = Mappings.used(context, device(context), controls, app)

    fun next(context: Context, app: String) {
        val controls = Mappings.active(context).within(app)
        choose(context, app, controls.after(current(context, controls, app)).id)
    }

    /** [app] uses mode [id] from here on. */
    @Synchronized
    fun choose(context: Context, app: String, id: String) {
        val controls = Mappings.active(context).within(app)
        val mode = controls.mode(id)
        AppOverrides.edit(context, device(context), app) { it.copy(mapping = mode.id.takeIf { id -> id != controls.default.id }) }
        show(context, controls, app, mode)
        announce(mode)
    }

    /** The device or settings changed the buttons, with [app] in front. Not named, as it may be the default that changed. */
    @Synchronized
    fun changed(context: Context, app: String?) {
        val controls = Mappings.active(context).within(app)
        val mode = current(context, controls, app)
        show(context, controls, app, mode)
        known = mode.id
    }

    /** [app] came to the front: names a mode of its own if the buttons are new to the rider, or it isn't the one in use. */
    @Synchronized
    fun entered(context: Context, app: String?) {
        val controls = Mappings.active(context).within(app)
        val mode = current(context, controls, app)
        show(context, controls, app, mode)
        // Home has the dash up, which shows it.
        val teach = isNew(context) && !HomeDash.byTouch
        if (hasOwn(context, app) && (teach || mode.id != known)) announce(mode)
        known = mode.id
    }

    /** Something in the dash was chosen by button, with [app] in front. */
    @Synchronized
    fun used(context: Context, app: String?) {
        if (!isNew(context)) return
        Profiles.global(context).edit().putInt(usesKey(context), uses(context) + 1).apply()
        val controls = Mappings.active(context).within(app)
        show(context, controls, app, current(context, controls, app))
    }

    private fun usesKey(context: Context) = "switchgear_uses:${device(context)}"

    private fun uses(context: Context) = Profiles.global(context).getInt(usesKey(context), 0)

    private fun isNew(context: Context) = uses(context) < NEW_USES

    private fun show(context: Context, controls: Controls, app: String?, mode: Mapping) {
        HomeDash.pad = Dash.pad(context, controls, mode)?.copy(isNew = isNew(context), inUse = inUse(context, app, mode))
    }

    /** [mode]'s name, e.g. "Default - D-pad" where [app] has none of its own. */
    private fun inUse(context: Context, app: String?, mode: Mapping) =
        if (app == null || hasOwn(context, app)) mode.title else wording(LauncherR.string.default_value, mode.title)

    private fun hasOwn(context: Context, app: String?) =
        app != null && AppOverrides.of(context, device(context), app).mapping != null

    private fun announce(mode: Mapping) {
        known = mode.id
        HomeDash.named = HomeDash.pad?.let { NamedMode(it.current, HomeDash.front?.label) }
    }
}
