package io.github.cfraz89.slipstream

import android.content.Context

/** The on-connect choice: "" for the built-in launcher, [Previews.HOME] for the home app, else a package. */
object Choices {
    const val LAUNCHER = ""

    /** Falls back to the first offered choice. */
    fun current(context: Context): String {
        val app = Variant.setting(context, "app", Variant.ON_CONNECT.first())
        return if (!isApp(app) && app !in Variant.ON_CONNECT) Variant.ON_CONNECT.first() else app
    }

    fun choose(context: Context, app: String) {
        Variant.prefs(context).edit().putString("app", app).apply()
    }

    fun isApp(app: String) = app != LAUNCHER && app != Previews.HOME
}
