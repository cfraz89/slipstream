package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.HomeDash
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** As the device identified itself. */
data class DeviceIdentity(
    val bluetoothName: String?,
    val name: String?,
    val model: String?,
    val manufacturer: String?,
    val vehicle: String? = null,
    val address: String? = null,
) {
    /** As the user named it, where they did. */
    fun title(context: Context): String? =
        address?.let { Devices.title(context, it, bluetoothName ?: it) } ?: bluetoothName
}

/** Each device's switchgear, and the schemes for it: its type's, and the user's for that type. */
object Schemes {
    private const val TAG = "slipstream"
    private const val PREF_CUSTOM = "profiles_custom"
    /** Profile prefs, read only by [carryOver]. */
    private const val PREF_CHOSEN = "mapping"
    private const val PREF_DEVICE = "unit"
    /** Scheme ids in order, by device. */
    private const val PREF_ORDER = "switchgear_modes"
    private const val PREF_DEVICES = "switchgear_units"
    private const val PREF_LAST = "switchgear_last_unit"
    private const val PREF_CARRIED = "switchgear_modes_carried"
    private const val KEY_INPUTS = "inputs"
    /** Of a device or a custom scheme: a [SwitchgearType.id]; a device's is the user's choice. */
    private const val KEY_TYPE = "layout"
    /** Of a custom scheme: its [Scheme.Place]. */
    private const val KEY_DEVICE = "device"
    private const val KEY_APP = "app"
    /** Of a custom scheme: its [Scheme.Custom.base]. */
    private const val KEY_BASE = "base"
    /** Of a device: a [SwitchgearOverride]. */
    private const val KEY_OVERRIDE = "override"
    /** Of a device: the [ButtonPress] the user has opening the dash. */
    private const val KEY_DASH_INPUT = "dash_input"
    private const val KEY_DASH_GESTURE = "dash_gesture"

    /** Keyed by device address. */
    @Volatile private var cached: Pair<String, Controls>? = null

    fun identified(context: Context, device: DeviceIdentity) {
        Log.i(TAG, "Device: $device")
        val address = device.address?.uppercase() ?: return
        carryOver(context)
        updateDevice(context, address) {
            put("bluetooth", device.bluetoothName)
            put("name", device.name)
            put("model", device.model)
            put("manufacturer", device.manufacturer)
            put("vehicle", device.vehicle)
            put("address", address)
        }
        Profiles.global(context).edit().putString(PREF_LAST, address).apply()
    }

    /** The key [codes] [address]'s controls declare; none for a touchscreen alone. */
    fun declared(context: Context, address: String, codes: IntArray) {
        val inputs = codes.toList().mapNotNull(Input::of)
        updateDevice(context, address.uppercase()) { put(KEY_INPUTS, JSONArray(inputs.map { it.name })) }
    }

    @Synchronized
    private fun updateDevice(context: Context, address: String, change: JSONObject.() -> Unit) {
        val devices = readMap(context, PREF_DEVICES)
        devices.put(address, (devices.optJSONObject(address) ?: JSONObject()).apply(change))
        Profiles.global(context).edit().putString(PREF_DEVICES, devices.toString()).apply()
        cached = null
    }

    /** Named schemes stay, as other devices may use them. */
    @Synchronized
    fun forget(context: Context, address: String) {
        carryOver(context)
        write(context, custom(context).filter { it.place?.address != address.uppercase() })
        val edit = Profiles.global(context).edit()
        for (key in listOf(PREF_DEVICES, PREF_ORDER)) {
            edit.putString(key, readMap(context, key).apply { remove(address.uppercase()) }.toString())
        }
        edit.apply()
        cached = null
    }

    /** [address]'s record, as [identified], [declared], [chooseType] and [setOverride] left it. */
    private fun device(context: Context, address: String): JSONObject {
        carryOver(context)
        return readMap(context, PREF_DEVICES).optJSONObject(address.uppercase()) ?: JSONObject()
    }

    private fun identity(device: JSONObject) = DeviceIdentity(
        device.optStringOrNull("bluetooth"), device.optStringOrNull("name"), device.optStringOrNull("model"),
        device.optStringOrNull("manufacturer"), device.optStringOrNull("vehicle"), device.optStringOrNull("address"),
    )

    /** Null until the device has said. */
    private fun inputs(device: JSONObject): Set<Input>? = device.optJSONArray(KEY_INPUTS)?.let { names ->
        (0 until names.length()).mapNotNull { i -> Input.entries.firstOrNull { it.name == names.optString(i) } }.toSet()
    }

    fun switchgear(context: Context, address: String): DeviceSwitchgear = device(context, address).let {
        override(context, it)?.switchgear ?: SwitchgearType.of(identity(it), inputs(it), it.optStringOrNull(KEY_TYPE))
    }

    /** What the user can say [address] has: nothing while it's overridden. */
    fun types(context: Context, address: String): List<SwitchgearType> = device(context, address).let {
        if (override(context, it) != null) emptyList() else SwitchgearType.fitting(identity(it), inputs(it))
    }

    fun override(context: Context, address: String): SwitchgearOverride? = override(context, device(context, address))

    private fun override(context: Context, device: JSONObject): SwitchgearOverride? {
        val name = device.optStringOrNull(KEY_OVERRIDE) ?: return null
        return SwitchgearOverride.entries.firstOrNull { it.name == name }.takeIf { Developer.available(context) }
    }

    fun setOverride(context: Context, address: String, override: SwitchgearOverride?) =
        updateDevice(context, address.uppercase()) { put(KEY_OVERRIDE, override?.name) }

    fun chooseType(context: Context, address: String, type: SwitchgearType) =
        updateDevice(context, address.uppercase()) { put(KEY_TYPE, type.id) }

    private fun dashPress(device: JSONObject): ButtonPress? {
        val input = Input.entries.firstOrNull { it.name == device.optStringOrNull(KEY_DASH_INPUT) } ?: return null
        val gesture = Gesture.entries.firstOrNull { it.name == device.optStringOrNull(KEY_DASH_GESTURE) } ?: return null
        return ButtonPress(input, gesture)
    }

    /** [press] opens the dash on [address], from every scheme. */
    fun setDashPress(context: Context, address: String, press: ButtonPress) = updateDevice(context, address.uppercase()) {
        put(KEY_DASH_INPUT, press.input.name)
        put(KEY_DASH_GESTURE, press.gesture.name)
    }

    /** The device connected, or last connected. */
    fun activeAddress(context: Context): String? =
        Profiles.activeDeviceAddress()?.uppercase() ?: Profiles.global(context).getString(PREF_LAST, null)

    /** Of [activeAddress], on the display that's up. Cheap: read for every key. */
    fun active(context: Context): Controls {
        val sideMenus = HomeDash.landscape
        val address = activeAddress(context) ?: return SwitchgearType.any.let { Controls(it, it.schemes, sideMenus = sideMenus) }
        cached?.let { (at, controls) -> if (at == address && controls.sideMenus == sideMenus) return controls }
        return controls(context, address).copy(sideMenus = sideMenus).also { cached = address to it }
    }

    fun controls(context: Context, address: String): Controls {
        val type = type(context, address)
        val all = type.schemes + custom(context).filter {
            (it.type == null || it.type == type.id) && (it.place == null || it.place.address == address.uppercase())
        }
        val order = readMap(context, PREF_ORDER).optJSONArray(address.uppercase())
            ?.let { ids -> (0 until ids.length()).map(ids::optString) }.orEmpty()
        // New ones go last.
        val sorted = all.sortedBy { scheme -> order.indexOf(scheme.id).takeIf { it >= 0 } ?: order.size }
        return Controls(type, sorted, dashPress(device(context, address)))
    }

    private fun type(context: Context, address: String) = switchgear(context, address).type ?: SwitchgearType.any

    fun setOrder(context: Context, address: String, schemes: List<Scheme>) {
        val all = readMap(context, PREF_ORDER).put(address.uppercase(), JSONArray(schemes.map { it.id }))
        Profiles.global(context).edit().putString(PREF_ORDER, all.toString()).apply()
        cached = null
    }

    /** The apps given a scheme on [address]. */
    fun apps(context: Context, address: String): Set<String> =
        AppOverrides.all(context, address).filterValues { it.scheme != null }.keys +
            custom(context).mapNotNull { it.place }.filter { it.address == address.uppercase() }.mapNotNull { it.app }

    /** What [app] uses of [address]'s [controls], or the default for null. */
    fun used(context: Context, address: String, controls: Controls, app: String?): Scheme =
        controls.within(app).mode(app?.let { AppOverrides.of(context, address, it).scheme })

    /** [app], or the default for null, uses the scheme with [id]. */
    fun use(context: Context, address: String, app: String?, id: String) {
        if (app != null) return AppOverrides.edit(context, address, app) { it.copy(scheme = id) }
        val schemes = controls(context, address).schemes
        setOrder(context, address, schemes.filter { it.id == id } + schemes.filter { it.id != id })
    }

    /** [press] does [action] in [app] alone, or by default for null. */
    @Synchronized
    fun change(context: Context, address: String, app: String?, press: ButtonPress, action: Action) {
        val controls = controls(context, address)
        val own = controls.own(app)
        val used = used(context, address, controls, app)
        val changed = if (used.id == own?.id) own else {
            // A user's as saved, with what opening the dash hides.
            val from = controls.schemes.firstOrNull { it.id == used.id && it is Scheme.Custom } ?: used
            copy(from, own?.id ?: newId(), "", controls.type).copy(place = Scheme.Place(address.uppercase(), app))
        }
        save(context, changed.with(press.input, press.gesture, action))
        use(context, address, app, changed.id)
    }

    /** [app] goes back to the default, and loses the scheme made for it. */
    @Synchronized
    fun remove(context: Context, address: String, app: String) {
        AppOverrides.edit(context, address, app) { it.copy(scheme = null) }
        write(context, custom(context).filter { it.place != Scheme.Place(address.uppercase(), app) })
    }

    /** Without what opens the dash, which is the device's. */
    private fun copy(from: Scheme, id: String, name: String, type: SwitchgearType): Scheme.Custom {
        fun Map<Input, Action>.saved() = filterValues { it != Action.DASH }
        val base = if (from is Scheme.Custom) from.base else from.id
        return Scheme.Custom(id, name, from.actions.saved(), from.doublePress.saved(), from.longPress.saved(), type.id, base = base)
    }

    /** A named copy of [from], for any device with [address]'s type. */
    fun add(context: Context, address: String, from: Scheme): Scheme.Custom {
        val (type, schemes) = controls(context, address)
        val names = schemes.map { it.title.text(context) }
        val name = generateSequence(1) { it + 1 }
            .map { n ->
                if (n == 1) wording(R.string.scheme_copy, from.title) else wording(R.string.scheme_copy_number, from.title, n)
            }
            .map { it.text(context) }.first { it !in names }
        return copy(from, newId(), name, type).also { save(context, it) }
    }

    /** Over the one with its id, or as a new one. */
    fun save(context: Context, scheme: Scheme.Custom) {
        val all = custom(context)
        write(context, if (all.any { it.id == scheme.id }) all.map { if (it.id == scheme.id) scheme else it } else all + scheme)
    }

    /** What uses it goes back to its [Scheme.Custom.base], or the type's first. */
    @Synchronized
    fun delete(context: Context, scheme: Scheme.Custom) {
        write(context, custom(context).filter { it.id != scheme.id })
        val orders = readMap(context, PREF_ORDER)
        for (address in (orders.keys().asSequence() + readMap(context, PREF_DEVICES).keys().asSequence()).toSet()) {
            val apps = AppOverrides.all(context, address).filterValues { it.scheme == scheme.id }.keys
            val default = orders.optJSONArray(address)?.optString(0) == scheme.id
            val base = type(context, address).schemes.run { firstOrNull { it.id == scheme.base } ?: first() }
            for (place in if (default) apps + null else apps) use(context, address, place, base.id)
        }
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun readMap(context: Context, key: String): JSONObject =
        Profiles.global(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    /** Once: gives devices their profile's stored choice as the first scheme. */
    @Synchronized
    private fun carryOver(context: Context) {
        val global = Profiles.global(context)
        if (global.getBoolean(PREF_CARRIED, false)) return
        val devices = readMap(context, PREF_DEVICES)
        val assigned = Profiles.devices(context).map { it.address.uppercase() }.toSet()
        val unassigned = Devices.all(context).map { it.address.uppercase() }.filter { it !in assigned }
        val default = Profiles.default(context).id
        val choices = mutableMapOf<String, String>()
        for (profile in Profiles.all(context)) {
            val prefs = Profiles.prefsOf(context, profile.id)
            prefs.getString(PREF_DEVICE, null)?.let { runCatching { JSONObject(it) }.getOrNull() }?.let { device ->
                device.optStringOrNull("address")?.uppercase()?.let { if (!devices.has(it)) devices.put(it, device) }
            }
            val chosen = prefs.getString(PREF_CHOSEN, null) ?: continue
            val addresses = Profiles.devicesOf(context, profile.id).map { it.address.uppercase() } +
                if (profile.id == default) unassigned else emptyList()
            for (address in addresses) choices.putIfAbsent(address, chosen)
        }
        global.edit().putString(PREF_DEVICES, devices.toString()).putBoolean(PREF_CARRIED, true).apply()
        for ((address, id) in choices) {
            val (type, schemes) = controls(context, address)
            val chosen = schemes.firstOrNull { it.id == id }
                // Released for every device, and a type may not come with it.
                ?: if (id == Scheme.DPAD.id) add(context, address, Scheme.DPAD) else continue
            // The user's own way to open the dash was in the scheme.
            if (chosen is Scheme.Custom) type.dashChoices.firstOrNull { chosen.action(it) == Action.DASH }
                ?.let { setDashPress(context, address, it) }
            setOrder(context, address, listOf(chosen) + schemes.filter { it.id != id })
        }
    }

    /** Of every device and app. */
    fun custom(context: Context): List<Scheme.Custom> {
        val json = Profiles.global(context).getString(PREF_CUSTOM, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Scheme.Custom(
                    o.getString("id"), o.getString("name"), readActions(o.getJSONObject("actions")),
                    doublePress = o.optJSONObject("double")?.let(::readActions).orEmpty(),
                    longPress = o.optJSONObject("long")?.let(::readActions).orEmpty(),
                    type = o.optStringOrNull(KEY_TYPE),
                    place = o.optStringOrNull(KEY_DEVICE)?.let { Scheme.Place(it, o.optStringOrNull(KEY_APP)) },
                    base = o.optStringOrNull(KEY_BASE),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Custom schemes unreadable", e)
            emptyList()
        }
    }

    private fun write(context: Context, schemes: List<Scheme.Custom>) {
        val array = JSONArray()
        for (m in schemes) {
            array.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("actions", writeActions(m.actions))
                    put("double", writeActions(m.doublePress))
                    put("long", writeActions(m.longPress))
                    put(KEY_TYPE, m.type)
                    put(KEY_DEVICE, m.place?.address)
                    put(KEY_APP, m.place?.app)
                    put(KEY_BASE, m.base)
                },
            )
        }
        Profiles.global(context).edit().putString(PREF_CUSTOM, array.toString()).apply()
        cached = null
    }

    private fun readActions(map: JSONObject): Map<Input, Action> = Input.entries.mapNotNull { input ->
        map.optStringOrNull(input.name)?.let(Action::saved)?.let { input to it }
    }.toMap()

    private fun writeActions(actions: Map<Input, Action>) =
        JSONObject().apply { actions.forEach { (input, action) -> put(input.name, action.name) } }

    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
}
