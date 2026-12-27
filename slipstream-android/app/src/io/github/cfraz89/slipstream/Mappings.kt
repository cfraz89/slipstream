package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Key codes as the core reports them. */
enum class Input(val code: Int, val title: String) {
    UP(19, "Up"),
    DOWN(20, "Down"),
    LEFT(21, "Left"),
    RIGHT(22, "Right"),
    SELECT(23, "Select"),
    BACK(4, "Back"),
    HOME(3, "Home"),
    VOICE(231, "Voice");

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

enum class Action(val title: String) {
    PREVIOUS("Previous item"),
    NEXT("Next item"),
    SELECT("Select"),
    BACK("Back"),
    UP("Up arrow"),
    DOWN("Down arrow"),
    LEFT("Left arrow"),
    RIGHT("Right arrow"),
    /** Pressed again there, it goes to the next menu. */
    OVERLAY("Overlay"),
    /** The next of the device's [Controls.modes]. */
    MODE("Next mode"),
    VOICE("Voice assistant"),
    NONE("Nothing");

    companion object {
        /** Released as HOME. */
        fun saved(name: String) = if (name == "HOME") OVERLAY else entries.firstOrNull { it.name == name }
    }
}

/** Where a device's inputs are; null for those it lacks. */
data class Pad(
    val up: Input?,
    val down: Input?,
    val left: Input?,
    val right: Input?,
    val centre: Input?,
    val buttons: List<Input> = emptyList(),
) {
    val inputs get() = listOfNotNull(up, down, left, right, centre) + buttons

    val places: Map<PadPlace, Input>
        get() = listOfNotNull(
            up?.let { PadPlace.UP to it }, right?.let { PadPlace.RIGHT to it }, down?.let { PadPlace.DOWN to it },
            left?.let { PadPlace.LEFT to it }, centre?.let { PadPlace.MIDDLE to it },
        ).toMap()

    /** What [mode] does by place. */
    fun hints(mode: Mapping) = places.mapValues { (_, input) -> mode.action(input).title }

    /** What a rider would call [input]. */
    fun title(input: Input) = when (input) {
        up -> "Up"
        down -> "Down"
        left -> "Left"
        right -> "Right"
        centre -> "Middle"
        else -> input.title
    }

    companion object {
        val ALL = of(Input.entries.toSet())

        /** Arrows round a select button, with the rest beside them. */
        fun of(inputs: Set<Input>): Pad {
            fun has(input: Input) = input.takeIf { it in inputs }
            return Pad(
                has(Input.UP), has(Input.DOWN), has(Input.LEFT), has(Input.RIGHT), has(Input.SELECT),
                listOfNotNull(has(Input.BACK), has(Input.HOME), has(Input.VOICE)),
            )
        }
    }
}

/** See [Presses]. Media keys always pass through unmapped. [base] is the built-in a custom one was changed from. */
data class Mapping(
    val id: String,
    val name: String,
    val actions: Map<Input, Action>,
    val builtIn: Boolean,
    val doublePress: Map<Input, Action> = emptyMap(),
    val longPress: Map<Input, Action> = emptyMap(),
    val base: String? = null,
) {
    fun action(input: Input) = actions[input] ?: Action.NONE
}

/** A device's [pad] and its [modes], in the order holding the middle goes through them; never empty. */
data class Controls(val pad: Pad, val modes: List<Mapping>) {
    /** Holding the middle changes mode. */
    val switches get() = modes.size > 1 && pad.centre != null

    fun mode(id: String?) = modes.firstOrNull { it.id == id } ?: modes.first()

    fun after(mode: Mapping) = modes[(modes.indexOfFirst { it.id == mode.id } + 1) % modes.size]

    /** [mode] as pressed: whatever it maps, the middle held still leaves it. */
    fun pressed(mode: Mapping) =
        if (switches) mode.copy(longPress = mode.longPress + (pad.centre!! to Action.MODE)) else mode

    /** For the overlay, by place on the pad whatever the mode, keeping any hold or double press that opens it. */
    val overlay: Mapping
        get() {
            fun opening(presses: (Mapping) -> Map<Input, Action>) =
                modes.flatMap { presses(it).entries }.filter { it.value == Action.OVERLAY }.associate { it.key to it.value }
            val centre = pad.centre?.let { c -> c to if (modes.any { it.action(c) == Action.OVERLAY }) Action.OVERLAY else Action.SELECT }
            val places = listOfNotNull(
                pad.up?.to(Action.UP), pad.down?.to(Action.DOWN), pad.left?.to(Action.LEFT), pad.right?.to(Action.RIGHT), centre,
            )
            return pressed(
                Mapping("overlay", "Overlay", Mappings.direct.actions + places, true, opening { it.doublePress }, opening { it.longPress }),
            )
        }

    /** What opens the overlay, by the first mode that can, e.g. "Middle"; null if nothing does. */
    val opener: String?
        get() = modes.map(::pressed).firstNotNullOfOrNull { m ->
            pad.inputs.firstOrNull { m.action(it) == Action.OVERLAY }?.let(pad::title)
                ?: pad.inputs.firstOrNull { m.longPress[it] == Action.OVERLAY }?.let { "${pad.title(it)} held" }
                ?: pad.inputs.firstOrNull { m.doublePress[it] == Action.OVERLAY }?.let { "${pad.title(it)} twice" }
        }
}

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

/** Each device's modes: built-in ones for its model, unless changed, and custom ones. */
object Mappings {
    private const val TAG = "slipstream"
    private const val PREF_CUSTOM = "profiles_custom"
    /** Profile prefs, read only by [carryOver]. */
    private const val PREF_CHOSEN = "mapping"
    private const val PREF_DEVICE = "unit"
    private const val PREF_MODES = "switchgear_modes"
    private const val PREF_DEVICES = "switchgear_units"
    private const val PREF_LAST = "switchgear_last_unit"
    private const val PREF_CARRIED = "switchgear_modes_carried"
    private const val KEY_INPUTS = "inputs"

    /** Each input as its nearest Android key. */
    val direct = Mapping(
        "direct", "D-pad",
        mapOf(
            Input.UP to Action.UP, Input.DOWN to Action.DOWN,
            Input.LEFT to Action.LEFT, Input.RIGHT to Action.RIGHT,
            Input.SELECT to Action.SELECT, Input.BACK to Action.BACK,
            Input.HOME to Action.OVERLAY, Input.VOICE to Action.VOICE,
        ),
        true, longPress = mapOf(Input.SELECT to Action.OVERLAY),
    )

    private val step = Mapping(
        "step", "Navigate", direct.actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT),
        true, longPress = direct.longPress,
    )

    /** A known device's [pad] and its [modes], the default first. */
    private class Model(val pad: Pad, val modes: List<Mapping>, val matches: (DeviceIdentity) -> Boolean)

    private val models = listOf(
        // The CFMoto 1000MT-X, whose pad sends back for left, select for right and voice for the middle.
        Model(
            Pad(Input.UP, Input.DOWN, Input.BACK, Input.SELECT, Input.VOICE),
            listOf(
                Mapping(
                    "cfmoto-1000mtx-standard", "Navigate",
                    mapOf(
                        Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT,
                        Input.BACK to Action.BACK, Input.SELECT to Action.SELECT,
                        Input.VOICE to Action.OVERLAY,
                    ),
                    true, longPress = mapOf(Input.VOICE to Action.VOICE),
                ),
                Mapping(
                    "cfmoto-1000mtx-dpad", "D-pad",
                    mapOf(
                        Input.UP to Action.UP, Input.DOWN to Action.DOWN,
                        Input.BACK to Action.LEFT, Input.SELECT to Action.RIGHT,
                        Input.VOICE to Action.SELECT,
                    ),
                    true, longPress = mapOf(Input.VOICE to Action.OVERLAY),
                ),
            ),
        ) { it.model.equals("FA85", ignoreCase = true) },
    )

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

    private fun model(context: Context, address: String): Model? {
        carryOver(context)
        val o = readMap(context, PREF_DEVICES).optJSONObject(address.uppercase()) ?: return null
        val device = DeviceIdentity(
            o.optStringOrNull("bluetooth"), o.optStringOrNull("name"), o.optStringOrNull("model"),
            o.optStringOrNull("manufacturer"), o.optStringOrNull("vehicle"), o.optStringOrNull("address"),
        )
        return models.firstOrNull { it.matches(device) }
    }

    /** Null until the device has said. */
    private fun declared(context: Context, address: String): Set<Input>? {
        val names = readMap(context, PREF_DEVICES).optJSONObject(address.uppercase())?.optJSONArray(KEY_INPUTS) ?: return null
        val inputs = (0 until names.length()).mapNotNull { i -> Input.entries.firstOrNull { it.name == names.optString(i) } }
        // Voice arrives as a command, so it's never declared.
        return if (inputs.isEmpty()) emptySet() else inputs.toSet() + Input.VOICE
    }

    /** Null when it only has a touchscreen. */
    fun pad(context: Context, address: String): Pad? {
        model(context, address)?.let { return it.pad }
        val declared = declared(context, address) ?: return Pad.ALL
        return if (declared.isEmpty()) null else Pad.of(declared)
    }

    /** The device connected, or last connected. */
    fun activeAddress(context: Context): String? =
        Profiles.activeDeviceAddress()?.uppercase() ?: Profiles.global(context).getString(PREF_LAST, null)

    /** Of [activeAddress]. Cheap: read for every key. */
    fun active(context: Context): Controls {
        val address = activeAddress(context) ?: return Controls(Pad.ALL, listOf(direct))
        cached?.let { (at, controls) -> if (at == address) return controls }
        return controls(context, address).also { cached = address to it }
    }

    fun controls(context: Context, address: String): Controls {
        val known = known(context, address)
        val saved = readMap(context, PREF_MODES).optJSONArray(address.uppercase())
        val modes = saved?.let { ids -> (0 until ids.length()).mapNotNull { i -> known.firstOrNull { it.id == ids.optString(i) } } }
        return Controls(
            pad(context, address) ?: Pad.ALL,
            modes.orEmpty().distinctBy { it.id }.ifEmpty { defaults(context, address) },
        )
    }

    fun defaults(context: Context, address: String): List<Mapping> = model(context, address)?.modes ?: listOf(direct)

    /** Every mode [address] could have. */
    private fun known(context: Context, address: String) =
        (defaults(context, address) + listOf(direct, step)).distinctBy { it.id } + custom(context)

    /** Modes [address] could add, its model's first. */
    fun addable(context: Context, address: String): List<Mapping> {
        val has = controls(context, address).modes.flatMap { listOf(it.id, it.base) }
        val builtIn = model(context, address)?.modes ?: listOf(direct, step)
        return (builtIn + custom(context)).filter { it.id !in has }
    }

    fun setModes(context: Context, address: String, modes: List<Mapping>) {
        val all = readMap(context, PREF_MODES)
        val ids = modes.map { it.id }
        val default = ids == defaults(context, address).map { it.id }
        if (default) all.remove(address.uppercase()) else all.put(address.uppercase(), JSONArray(ids))
        Profiles.global(context).edit().putString(PREF_MODES, all.toString()).apply()
        cached = null
    }

    /** Saves [changed] in [mode]'s place; a built-in becomes a custom copy. */
    fun change(context: Context, address: String, mode: Mapping, changed: Mapping): Mapping {
        val saved = if (mode.builtIn) changed.copy(id = newId(), builtIn = false, base = mode.id) else changed
        val modes = controls(context, address).modes
        write(context, custom(context).filter { it.id != saved.id } + saved)
        setModes(context, address, modes.map { if (it.id == mode.id) saved else it })
        return saved
    }

    /** The built-in [mode] was changed from. */
    fun original(context: Context, address: String, mode: Mapping): Mapping? =
        mode.base?.let { base -> known(context, address).firstOrNull { it.id == base } }

    /** Puts [mode] back to its [original], which it returns. */
    fun reset(context: Context, address: String, mode: Mapping): Mapping {
        val original = original(context, address, mode) ?: return mode
        setModes(context, address, controls(context, address).modes.map { if (it.id == mode.id) original else it })
        delete(context, mode.id)
        return original
    }

    /** A new custom mode, starting as [from]. */
    fun add(context: Context, address: String, from: Mapping, name: String): Mapping {
        val mode = from.copy(id = newId(), name = name, builtIn = false, base = null)
        write(context, custom(context) + mode)
        setModes(context, address, controls(context, address).modes + mode)
        return mode
    }

    private fun newId() = UUID.randomUUID().toString()

    private fun readMap(context: Context, key: String): JSONObject =
        Profiles.global(context).getString(key, null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()

    /** Once: gives devices their profile's stored choice as the first mode. */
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
            val chosen = known(context, address).firstOrNull { it.id == id } ?: continue
            setModes(context, address, listOf(chosen) + defaults(context, address).filter { it.id != id })
        }
    }

    /** Shared by every device. */
    fun custom(context: Context): List<Mapping> {
        val json = Profiles.global(context).getString(PREF_CUSTOM, null) ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                Mapping(
                    o.getString("id"), o.getString("name"), readActions(o.getJSONObject("actions")), false,
                    doublePress = o.optJSONObject("double")?.let(::readActions).orEmpty(),
                    longPress = o.optJSONObject("long")?.let(::readActions).orEmpty(),
                    base = o.optStringOrNull("base"),
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Custom mappings unreadable", e)
            emptyList()
        }
    }

    /** Devices using it go without. */
    fun delete(context: Context, id: String) = write(context, custom(context).filter { it.id != id })

    private fun write(context: Context, mappings: List<Mapping>) {
        val array = JSONArray()
        for (m in mappings) {
            array.put(
                JSONObject().apply {
                    put("id", m.id)
                    put("name", m.name)
                    put("actions", writeActions(m.actions))
                    put("double", writeActions(m.doublePress))
                    put("long", writeActions(m.longPress))
                    put("base", m.base)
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
