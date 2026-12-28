package io.github.cfraz89.slipstream

import android.content.Context
import android.util.Log
import androidx.annotation.DrawableRes
import io.github.cfraz89.slipstream.launcher.Gesture
import io.github.cfraz89.slipstream.launcher.PadPress
import io.github.cfraz89.slipstream.ui.R as UiR
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Key codes as the core reports them. [unmapped] is what one does in a mode that doesn't say. */
enum class Input(val code: Int, val title: String, @param:DrawableRes val icon: Int? = null, val unmapped: Action = Action.NONE) {
    UP(19, "Up"),
    DOWN(20, "Down"),
    LEFT(21, "Left"),
    RIGHT(22, "Right"),
    SELECT(23, "Select"),
    BACK(4, "Back", UiR.drawable.ic_sl_nav_back),
    HOME(3, "Home", UiR.drawable.ic_sl_home),
    VOICE(231, "Voice", R.drawable.ic_sl_voice),
    PREVIOUS_TRACK(88, "Previous track", R.drawable.ic_sl_skip_previous, Action.PREVIOUS_TRACK),
    NEXT_TRACK(87, "Next track", R.drawable.ic_sl_skip_next, Action.NEXT_TRACK);

    companion object {
        /** On a steering wheel or handlebar as often as by the pad, so they don't tell which pad it is. */
        val TRACKS = setOf(PREVIOUS_TRACK, NEXT_TRACK)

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
    VOICE("Voice assistant"),
    PREVIOUS_TRACK("Previous track"),
    NEXT_TRACK("Next track"),
    NONE("Nothing");

    companion object {
        /** Released as HOME. */
        fun saved(name: String) = if (name == "HOME") OVERLAY else entries.firstOrNull { it.name == name }
    }
}

/** See [Presses]. A custom one has its built-in [base], and the [SwitchgearLayout.id] it suits; null suits any. */
data class Mapping(
    val id: String,
    val name: String,
    val actions: Map<Input, Action>,
    val builtIn: Boolean,
    val doublePress: Map<Input, Action> = emptyMap(),
    val longPress: Map<Input, Action> = emptyMap(),
    val base: String? = null,
    val layout: String? = null,
) {
    fun action(input: Input) = actions[input] ?: input.unmapped

    fun suits(layout: SwitchgearLayout) = this.layout == null || this.layout == layout.id
}

/** A device's [layout] and its [modes] for it, never empty. */
data class Controls(val layout: SwitchgearLayout, val modes: List<Mapping>) {
    fun mode(id: String?) = modes.firstOrNull { it.id == id } ?: modes.first()

    fun after(mode: Mapping) = modes[(modes.indexOfFirst { it.id == mode.id } + 1) % modes.size]

    /** The overlay's while in [mode], by place on the pad. */
    fun overlay(mode: Mapping): Mapping {
        val opensFromMiddle = layout.places[PadPlace.MIDDLE]?.let(mode::action) == Action.OVERLAY
        val turns = layout.shape == PadShape.KNOB
        // What opens it goes round the menus; else left and right do, and it closes.
        val cycles = opensFromMiddle || turns || PadPlace.LEFT !in layout.places || PadPlace.RIGHT !in layout.places
        val opener = if (cycles) Action.OVERLAY else Action.BACK
        val places = layout.places.entries.associate { (place, input) ->
            input to when (place) {
                PadPlace.UP -> Action.UP
                PadPlace.DOWN -> Action.DOWN
                PadPlace.LEFT -> if (turns) Action.UP else if (cycles) Action.BACK else Action.LEFT
                PadPlace.RIGHT -> if (turns) Action.DOWN else if (cycles) Action.SELECT else Action.RIGHT
                PadPlace.MIDDLE -> if (opensFromMiddle) Action.OVERLAY else Action.SELECT
            }
        }
        val beside = layout.buttons.associateWith { if (mode.action(it) == Action.OVERLAY) opener else Mappings.direct.action(it) }
        fun Map<Input, Action>.opening() = filterValues { it == Action.OVERLAY }.mapValues { opener }
        return Mapping("overlay", "Overlay", places + beside, true, mode.doublePress.opening(), mode.longPress.opening())
    }

    /**
     * What does [action] in [mapping], by a press, else a double press, else a hold; null if nothing does.
     * The pad's come first: devices declare buttons they don't have, but not a pad.
     */
    fun press(mapping: Mapping, action: Action): PadPress? {
        fun of(inputs: Map<Input, Action>, gesture: Gesture) =
            layout.inputs.filter { inputs[it] == action }.map { PadPress(title(it, gesture), layout.place(it), gesture) }
        val ways = of(mapping.actions, Gesture.PRESS) + of(mapping.doublePress, Gesture.TWICE) + of(mapping.longPress, Gesture.HOLD)
        return ways.firstOrNull { it.place != null } ?: ways.firstOrNull()
    }

    private fun title(input: Input, gesture: Gesture): String {
        val name = layout.title(input)
        return when {
            gesture == Gesture.PRESS -> name
            gesture == Gesture.TWICE -> "$name twice"
            layout.shape == PadShape.KNOB && layout.place(input) != null -> "$name and hold"
            else -> "Hold ${name.lowercase()}"
        }
    }

    /** Those that move the selection in [mode]. */
    fun moves(mode: Mapping) = layout.places.filterValues { mode.action(it) in MOVES }.keys

    /** What opens the overlay in [mode]. */
    fun opener(mode: Mapping) = press(mode, Action.OVERLAY)

    /** What [mode] does by place, as the drawing has it. */
    fun labels(mode: Mapping): Map<PadPlace, PadLabel> = layout.places.mapValues { (_, input) -> label(mode, input) }

    fun label(mode: Mapping, input: Input) = PadLabel(
        mode.action(input).title,
        listOfNotNull(mode.doublePress[input]?.let { "Twice: ${it.title}" }, mode.longPress[input]?.let { "Hold: ${it.title}" }),
    )

    private companion object {
        val MOVES = setOf(Action.PREVIOUS, Action.NEXT, Action.UP, Action.DOWN, Action.LEFT, Action.RIGHT)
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

/** Each device's layout and modes. */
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
    /** Of a device: the layout the user chose. */
    private const val KEY_LAYOUT = "layout"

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

    /** Up and down step through what's on screen. */
    val step = Mapping(
        "step", "Standard", direct.actions + mapOf(Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT),
        true, longPress = direct.longPress,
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

    /** [address]'s record, as [identified], [declared] and [chooseLayout] left it. */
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

    fun buttons(context: Context, address: String): DeviceButtons =
        device(context, address).let { Layouts.of(identity(it), inputs(it), it.optStringOrNull(KEY_LAYOUT)) }

    /** The layouts the user can say [address] has. */
    fun layouts(context: Context, address: String): List<SwitchgearLayout> =
        device(context, address).let { Layouts.fitting(identity(it), inputs(it)) }

    fun chooseLayout(context: Context, address: String, layout: SwitchgearLayout) =
        updateDevice(context, address.uppercase()) { put(KEY_LAYOUT, layout.id) }

    /** The device connected, or last connected. */
    fun activeAddress(context: Context): String? =
        Profiles.activeDeviceAddress()?.uppercase() ?: Profiles.global(context).getString(PREF_LAST, null)

    /** Of [activeAddress]. Cheap: read for every key. */
    fun active(context: Context): Controls {
        val address = activeAddress(context) ?: return Layouts.any.let { Controls(it, it.modes) }
        cached?.let { (at, controls) -> if (at == address) return controls }
        return controls(context, address).also { cached = address to it }
    }

    fun controls(context: Context, address: String): Controls {
        val layout = layout(context, address)
        val known = known(context, layout)
        val saved = readMap(context, PREF_MODES).optJSONArray(address.uppercase())
        val modes = saved?.let { ids -> (0 until ids.length()).mapNotNull { i -> known.firstOrNull { it.id == ids.optString(i) } } }
        // Built-in ones alone may be another layout's.
        val fits = modes.orEmpty().any { !it.builtIn || it in layout.modes }
        return Controls(layout, if (fits) modes.orEmpty().distinctBy { it.id } else layout.modes)
    }

    private fun layout(context: Context, address: String) = buttons(context, address).layout ?: Layouts.any

    /** Every mode a device with [layout] could have. */
    private fun known(context: Context, layout: SwitchgearLayout) =
        (layout.modes + listOf(direct, step)).distinctBy { it.id } + custom(context).filter { it.suits(layout) }

    /** Modes [address] could add, its layout's first. */
    fun addable(context: Context, address: String): List<Mapping> {
        val (layout, modes) = controls(context, address)
        val has = modes.flatMap { listOf(it.id, it.base) }
        return (layout.modes + custom(context).filter { it.suits(layout) }).filter { it.id !in has }
    }

    fun setModes(context: Context, address: String, modes: List<Mapping>) {
        val all = readMap(context, PREF_MODES)
        val ids = modes.map { it.id }
        val default = ids == layout(context, address).modes.map { it.id }
        if (default) all.remove(address.uppercase()) else all.put(address.uppercase(), JSONArray(ids))
        Profiles.global(context).edit().putString(PREF_MODES, all.toString()).apply()
        cached = null
    }

    /** Saves [changed] in [mode]'s place; a built-in becomes a custom copy. */
    fun change(context: Context, address: String, mode: Mapping, changed: Mapping): Mapping {
        val (layout, modes) = controls(context, address)
        val saved = if (mode.builtIn) changed.copy(id = newId(), builtIn = false, base = mode.id, layout = layout.id) else changed
        write(context, custom(context).filter { it.id != saved.id } + saved)
        setModes(context, address, modes.map { if (it.id == mode.id) saved else it })
        return saved
    }

    /** The built-in [mode] was changed from. */
    fun original(context: Context, address: String, mode: Mapping): Mapping? =
        mode.base?.let { base -> known(context, layout(context, address)).firstOrNull { it.id == base } }

    /** Puts [mode] back to its [original], which it returns. */
    fun reset(context: Context, address: String, mode: Mapping): Mapping {
        val original = original(context, address, mode) ?: return mode
        setModes(context, address, controls(context, address).modes.map { if (it.id == mode.id) original else it })
        delete(context, mode.id)
        return original
    }

    /** A new custom mode, starting as [from]. */
    fun add(context: Context, address: String, from: Mapping, name: String): Mapping {
        val (layout, modes) = controls(context, address)
        val mode = from.copy(id = newId(), name = name, builtIn = false, base = null, layout = layout.id)
        write(context, custom(context) + mode)
        setModes(context, address, modes + mode)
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
            val layout = layout(context, address)
            val chosen = known(context, layout).firstOrNull { it.id == id } ?: continue
            setModes(context, address, listOf(chosen) + layout.modes.filter { it.id != id })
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
                    layout = o.optStringOrNull("layout"),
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
                    put("layout", m.layout)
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
