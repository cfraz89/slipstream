package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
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

/** Each device's switchgear, and the mappings for it: its type's, and the user's for that type. */
object Mappings {
    private const val TAG = "slipstream"
    private const val PREF_CUSTOM = "profiles_custom"
    /** Profile prefs, read only by [carryOver]. */
    private const val PREF_CHOSEN = "mapping"
    private const val PREF_DEVICE = "unit"
    /** Mapping ids in order, by device. */
    private const val PREF_ORDER = "switchgear_modes"
    private const val PREF_DEVICES = "switchgear_units"
    private const val PREF_LAST = "switchgear_last_unit"
    private const val PREF_CARRIED = "switchgear_modes_carried"
    private const val KEY_INPUTS = "inputs"
    /** Of a device or a custom mapping: a [SwitchgearType.id]; a device's is the user's choice. */
    private const val KEY_TYPE = "layout"
    /** Of a device: a [SwitchgearOverride]. */
    private const val KEY_OVERRIDE = "override"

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

    /** Custom mappings stay, as other devices may use them. */
    @Synchronized
    fun forget(context: Context, address: String) {
        carryOver(context)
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

    /** The device connected, or last connected. */
    fun activeAddress(context: Context): String? =
        Profiles.activeDeviceAddress()?.uppercase() ?: Profiles.global(context).getString(PREF_LAST, null)

    /** Of [activeAddress]. Cheap: read for every key. */
    fun active(context: Context): Controls {
        val address = activeAddress(context) ?: return SwitchgearType.any.let { Controls(it, it.mappings) }
        cached?.let { (at, controls) -> if (at == address) return controls }
        return controls(context, address).also { cached = address to it }
    }

    fun controls(context: Context, address: String): Controls {
        val type = type(context, address)
        val all = type.mappings + custom(context).filter { it.type == null || it.type == type.id }
        val order = readMap(context, PREF_ORDER).optJSONArray(address.uppercase())
            ?.let { ids -> (0 until ids.length()).map(ids::optString) }.orEmpty()
        // New ones go last.
        return Controls(type, all.sortedBy { mapping -> order.indexOf(mapping.id).takeIf { it >= 0 } ?: order.size })
    }

    private fun type(context: Context, address: String) = switchgear(context, address).type ?: SwitchgearType.any

    fun setOrder(context: Context, address: String, mappings: List<Mapping>) {
        val all = readMap(context, PREF_ORDER).put(address.uppercase(), JSONArray(mappings.map { it.id }))
        Profiles.global(context).edit().putString(PREF_ORDER, all.toString()).apply()
        cached = null
    }

    /** A new one for [address]'s type: a copy of [from], or with nothing mapped. */
    fun add(context: Context, address: String, from: Mapping? = null): Mapping.Custom {
        val (type, mappings) = controls(context, address)
        val names = mappings.map { it.title.text(context) }
        val name = generateSequence(1) { it + 1 }
            .map { n ->
                when {
                    from == null -> wording(R.string.mapping_number, n)
                    n == 1 -> wording(R.string.mapping_copy, from.title)
                    else -> wording(R.string.mapping_copy_number, from.title, n)
                }.text(context)
            }
            .first { it !in names }
        val added = Mapping.Custom(
            newId(), name,
            from?.actions ?: type.layout.inputs.associateWith { Action.NONE },
            from?.doublePress.orEmpty(), from?.longPress.orEmpty(), type.id,
        )
        write(context, custom(context) + added)
        return added
    }

    /** Over the one with its id. */
    fun save(context: Context, mapping: Mapping.Custom) =
        write(context, custom(context).map { if (it.id == mapping.id) mapping else it })

    fun delete(context: Context, mapping: Mapping.Custom) = write(context, custom(context).filter { it.id != mapping.id })

    private fun newId() = UUID.randomUUID().toString()

    private fun readMap(context: Context, key: String): JSONObject =
        Profiles.global(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    /** Once: gives devices their profile's stored choice as the first mapping. */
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
            val mappings = controls(context, address).modes
            val chosen = mappings.firstOrNull { it.id == id }
                // Released for every device, and a type may not come with it.
                ?: if (id == Mapping.DPAD.id) add(context, address, Mapping.DPAD) else continue
            setOrder(context, address, listOf(chosen) + mappings.filter { it.id != id })
        }
    }

    /** Shared by every device with the switchgear. */
    fun custom(context: Context): List<Mapping.Custom> {
        val json = Profiles.global(context).getString(PREF_CUSTOM, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Mapping.Custom(
                    o.getString("id"), o.getString("name"), readActions(o.getJSONObject("actions")),
                    doublePress = o.optJSONObject("double")?.let(::readActions).orEmpty(),
                    longPress = o.optJSONObject("long")?.let(::readActions).orEmpty(),
                    type = o.optStringOrNull(KEY_TYPE),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Custom mappings unreadable", e)
            emptyList()
        }
    }

    private fun write(context: Context, mappings: List<Mapping.Custom>) {
        val array = JSONArray()
        for (m in mappings) {
            array.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("actions", writeActions(m.actions))
                    put("double", writeActions(m.doublePress))
                    put("long", writeActions(m.longPress))
                    put(KEY_TYPE, m.type)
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
