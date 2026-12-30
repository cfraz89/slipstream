package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
import org.json.JSONObject

/** The user's choice of Autoconnect for a device. */
enum class DeviceUse {
    /** Listed for being seen; connects only by hand. */
    UNSET,
    ENABLED,
    DISABLED,
}

/**
 * A device Slipstream has seen, with [name] as last seen and [label] as the user named it. [icon]
 * is the user's pick; [identity] is how it identified itself over iAP2. [screen] is its view's size as
 * last streamed to. [androidAuto]: takes it, as set or seen; null until either. [sound]: where the
 * user wants the phone's. [takesSound]: can play it; null until connected. [alias]: the [label]
 * Android's been given for it.
 */
data class KnownDevice(
    val address: String,
    val name: String,
    val use: DeviceUse = DeviceUse.UNSET,
    val label: String? = null,
    val icon: DeviceIcon? = null,
    val identity: String? = null,
    val screen: Pair<Int, Int>? = null,
    val androidAuto: Boolean? = null,
    val sound: SoundOutput = SoundOutput.DEVICE,
    val takesSound: Boolean? = null,
    val alias: String? = null,
) {
    /** Where the phone's sound plays, whatever the user wants. */
    val soundOutput: SoundOutput get() = if (takesSound == false) SoundOutput.PHONE else sound
    val soundOutputs: List<SoundOutput> get() = if (takesSound == false) listOf(SoundOutput.PHONE) else SoundOutput.entries
    /** Picking what's already so keeps [sound], for a device that takes it later. */
    fun picking(output: SoundOutput) = if (output == soundOutput) this else copy(sound = output)
    val enabled: Boolean get() = use == DeviceUse.ENABLED
    val title: String get() = label ?: name
    val shownIcon: DeviceIcon get() = icon ?: DeviceIcon.guess(listOfNotNull(name, identity).joinToString(" "))
}

/** Which devices may connect: those with Autoconnect on, and the one connected by hand. */
object Devices {
    private const val TAG = "slipstream"
    private const val KEY = "devices"
    private const val ANDROID_AUTO = "takes_android_auto"
    private const val TAKES_SOUND = "takes_sound"

    /** Without Autoconnect and connected by hand, so allowed to for now. */
    @Volatile var once: UntilGone? = null

    fun isOnce(address: String) = once?.isFor(address) == true

    @Synchronized
    fun all(context: Context): List<KnownDevice> {
        val stored = read(context)
        val assigned = Profiles.devices(context)
            .filter { d -> stored.none { it.address.equals(d.address, ignoreCase = true) } }
            .map { KnownDevice(it.address, it.name) }
        return (stored + assigned).sortedBy { it.title.lowercase() }
    }

    /** As the user named it; else [name]. */
    fun title(context: Context, address: String, name: String): String =
        read(context).firstOrNull { it.address.equals(address, ignoreCase = true) }?.label ?: name

    fun known(context: Context, address: String): Boolean =
        read(context).any { it.address.equals(address, ignoreCase = true) }

    /** Null if it isn't listed. */
    fun use(context: Context, address: String): DeviceUse? =
        read(context).firstOrNull { it.address.equals(address, ignoreCase = true) }?.use

    /** Listed and not enabled, by choice or not yet; an unknown device isn't. */
    fun disabled(context: Context, address: String): Boolean =
        read(context).any { it.address.equals(address, ignoreCase = true) && !it.enabled }

    fun enabled(context: Context, address: String): Boolean =
        read(context).any { it.address.equals(address, ignoreCase = true) && it.enabled }

    fun setEnabled(context: Context, address: String, name: String, enabled: Boolean) {
        Log.i(TAG, "$name: Autoconnect ${if (enabled) "on" else "off"}")
        edit(context, address, name) { it.copy(use = if (enabled) DeviceUse.ENABLED else DeviceUse.DISABLED) }
        if (!enabled) SavedWifi(context).forget(address)
    }

    /** Lists it, unset if new; refreshes its name. */
    fun seen(context: Context, address: String, name: String) {
        edit(context, address, name) { it.copy(name = name) }
    }

    fun identified(context: Context, address: String, name: String, identity: String) {
        edit(context, address, name) { it.copy(identity = identity) }
    }

    fun sound(context: Context, address: String): SoundOutput =
        read(context).firstOrNull { it.address.equals(address, ignoreCase = true) }?.sound ?: SoundOutput.DEVICE

    /** [KnownDevice.androidAuto]. */
    fun androidAuto(context: Context, address: String): Boolean? =
        read(context).firstOrNull { it.address.equals(address, ignoreCase = true) }?.androidAuto

    /** Marks a listed device as taking Android Auto, unless the user has said. */
    @Synchronized
    fun sawAndroidAuto(context: Context, address: String, how: String) {
        val device = read(context).firstOrNull { it.address.equals(address, ignoreCase = true) } ?: return
        if (device.androidAuto != null) return
        Log.i(TAG, "${device.name} supports Android Auto: $how")
        update(context, address) { it!!.copy(androidAuto = it.androidAuto ?: true) }
    }

    fun setAndroidAuto(context: Context, address: String, name: String, takes: Boolean) {
        Log.i(TAG, "$name set to ${if (takes) "support" else "not support"} Android Auto")
        edit(context, address, name) { it.copy(androidAuto = takes) }
    }

    fun streamed(context: Context, address: String, name: String, width: Int, height: Int) {
        edit(context, address, name) { it.copy(screen = width to height) }
    }

    /** [name] lists it if it isn't yet. */
    fun edit(context: Context, address: String, name: String, change: (KnownDevice) -> KnownDevice) {
        update(context, address) { change(it ?: KnownDevice(address.uppercase(), name)) }
    }

    /** [alias] is as [KnownDevice.alias]; doesn't list it. */
    @Synchronized
    fun named(context: Context, address: String, alias: String?) {
        if (known(context, address)) update(context, address) { it!!.copy(alias = alias) }
    }

    /** Its settings elsewhere go too. */
    fun forget(context: Context, address: String) {
        SavedWifi(context).forget(address)
        DevicePrefs.forget(context, address)
        Mappings.forget(context, address)
        Profiles.unassign(context, address)
        synchronized(this) { write(context, read(context).filterNot { it.address.equals(address, ignoreCase = true) }) }
    }

    @Synchronized
    private fun update(context: Context, address: String, change: (KnownDevice?) -> KnownDevice) {
        val stored = read(context)
        val old = stored.firstOrNull { it.address.equals(address, ignoreCase = true) }
        val new = change(old)
        if (new == old) return
        write(context, stored.filterNot { it.address.equals(address, ignoreCase = true) } + new)
    }

    @Synchronized
    private fun read(context: Context): List<KnownDevice> {
        val json = Profiles.global(context).getString(KEY, null) ?: return carriedOver(context)
        return try {
            val o = JSONObject(json)
            o.keys().asSequence().map { address ->
                val d = o.getJSONObject(address)
                KnownDevice(
                    address,
                    d.optString("name").ifEmpty { address },
                    when {
                        !d.has("enabled") -> DeviceUse.UNSET
                        d.getBoolean("enabled") -> DeviceUse.ENABLED
                        else -> DeviceUse.DISABLED
                    },
                    d.optString("label").ifEmpty { null },
                    DeviceIcon.entries.firstOrNull { it.name == d.optString("icon") },
                    d.optString("identity").ifEmpty { null },
                    if (d.has("width") && d.has("height")) d.getInt("width") to d.getInt("height") else null,
                    if (d.has(ANDROID_AUTO)) d.getBoolean(ANDROID_AUTO) else null,
                    SoundOutput.entries.firstOrNull { it.name == d.optString("sound") } ?: SoundOutput.DEVICE,
                    if (d.has(TAKES_SOUND)) d.getBoolean(TAKES_SOUND) else null,
                    d.optString("alias").ifEmpty { null },
                )
            }.toList()
        } catch (e: Exception) {
            Log.w(TAG, "Devices unreadable", e)
            emptyList()
        }
    }

    /**
     * Updates start with the devices the app connected to before, enabled. Written once; waits
     * while Bluetooth can't be read.
     */
    private fun carriedOver(context: Context): List<KnownDevice> {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val devices = if (info.firstInstallTime != info.lastUpdateTime) {
            Profiles.legacyAccepted(context) ?: return emptyList()
        } else {
            emptyList()
        }
        devices.forEach { Log.i(TAG, "${it.name} enabled, carried over") }
        write(context, devices)
        return devices
    }

    private fun write(context: Context, devices: List<KnownDevice>) {
        val o = JSONObject()
        for (d in devices) {
            val json = JSONObject().put("name", d.name).put("label", d.label)
                .put("icon", d.icon?.name).put("identity", d.identity)
                .put(ANDROID_AUTO, d.androidAuto).put("sound", d.sound.name)
                .put(TAKES_SOUND, d.takesSound).put("alias", d.alias)
            if (d.use != DeviceUse.UNSET) json.put("enabled", d.enabled)
            d.screen?.let { (w, h) -> json.put("width", w).put("height", h) }
            o.put(d.address, json)
        }
        Profiles.global(context).edit().putString(KEY, o.toString()).commit()
    }
}
