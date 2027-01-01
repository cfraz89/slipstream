package io.github.cfraz89.slipstream

import android.content.Context
import org.json.JSONObject

/** What an app has in place of a device's settings, null for what it takes from them: a [Mapping.id], and a scale in percent. */
data class AppOverride(val mapping: String? = null, val scale: Int? = null) {
    companion object {
        val NONE = AppOverride()
    }
}

/** Each device's [AppOverride]s, by package. */
object AppOverrides {
    private const val KEY = "app_overrides"
    private const val KEY_MAPPING = "mapping"
    private const val KEY_SCALE = "scale"

    fun all(context: Context, address: String): Map<String, AppOverride> {
        val apps = runCatching { JSONObject(DevicePrefs.get(context, address, KEY, "")) }.getOrNull() ?: return emptyMap()
        return apps.keys().asSequence().associateWith { app ->
            val saved = apps.getJSONObject(app)
            AppOverride(saved.optString(KEY_MAPPING).ifEmpty { null }, saved.optInt(KEY_SCALE).takeIf { it > 0 })
        }
    }

    fun of(context: Context, address: String, app: String) = all(context, address)[app] ?: AppOverride.NONE

    fun scales(context: Context, address: String): Map<String, Int> =
        all(context, address).mapNotNull { (app, override) -> override.scale?.let { app to it } }.toMap()

    @Synchronized
    fun edit(context: Context, address: String, app: String, change: (AppOverride) -> AppOverride) {
        val edited = all(context, address) + (app to change(of(context, address, app)))
        val kept = edited.filterValues { it != AppOverride.NONE }
        val json = JSONObject()
        for ((name, override) in kept) {
            json.put(name, JSONObject().putOpt(KEY_MAPPING, override.mapping).putOpt(KEY_SCALE, override.scale))
        }
        DevicePrefs.put(context, address, KEY, if (kept.isEmpty()) null else json.toString())
    }

    /** What [Shell.setAppDensities] takes for the device connected. */
    fun densities(context: Context): Map<String, Int> {
        val address = DevicePrefs.current(context) ?: return emptyMap()
        return scales(context, address).mapValues { (_, scale) -> ScreenStream.density(context, address, scale) }
    }
}
