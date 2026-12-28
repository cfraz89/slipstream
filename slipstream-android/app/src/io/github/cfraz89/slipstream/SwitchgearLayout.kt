package io.github.cfraz89.slipstream

/**
 * The buttons a device physically has, whatever they're mapped to: [places] on its pad, drawn as
 * [shape], and [buttons] beside it. [modes] are its built-in ones, the default first.
 */
data class SwitchgearLayout(
    val id: String,
    val name: String,
    val shape: PadShape,
    val places: Map<PadPlace, Input>,
    val buttons: List<Input>,
    val modes: List<Mapping>,
) {
    val inputs get() = places.values + buttons

    /** What a rider would call [input]. */
    fun title(input: Input) = place(input)?.let(shape::title) ?: input.title

    fun place(input: Input) = places.entries.firstOrNull { it.value == input }?.key
}

/** What's known of a device's buttons. */
sealed interface DeviceButtons {
    /** To work with; null when there are none. */
    val layout: SwitchgearLayout?

    /** It hasn't connected to say, so it may have any. */
    data object Unheard : DeviceButtons {
        override val layout get() = Layouts.any
    }

    /** Only a touchscreen. */
    data object None : DeviceButtons {
        override val layout = null
    }

    data class Known(override val layout: SwitchgearLayout, val by: By) : DeviceButtons

    /** Several fit, [candidates], the likeliest first: only the user can tell. */
    data class Unsure(val candidates: List<SwitchgearLayout>) : DeviceButtons {
        override val layout get() = candidates.first()
    }

    /** What settled it: the device's model, its declared buttons, or the user. */
    enum class By { MODEL, INPUTS, USER }
}

/** The layouts there are, and which a device has. */
object Layouts {
    /** A layout known from a real device; [declares] is what one says it has. */
    private class Model(
        val layout: SwitchgearLayout,
        val models: Set<String>,
        /** In what a device from its maker calls itself. */
        val maker: String,
        val declares: Set<Input>,
    )

    private val models = listOf(
        // Its pad sends back for left, select for right and voice for the middle.
        Model(
            SwitchgearLayout(
                "cfmoto-pad", "CFMoto pad", PadShape.CFMOTO,
                mapOf(
                    PadPlace.UP to Input.UP, PadPlace.RIGHT to Input.SELECT, PadPlace.DOWN to Input.DOWN,
                    PadPlace.LEFT to Input.BACK, PadPlace.MIDDLE to Input.VOICE,
                ),
                emptyList(),
                listOf(
                    Mapping(
                        "cfmoto-1000mtx-standard", "Standard",
                        mapOf(
                            Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT,
                            Input.BACK to Action.BACK, Input.SELECT to Action.SELECT,
                            Input.VOICE to Action.OVERLAY,
                        ),
                        true,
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
            ),
            models = setOf("FA85"),
            maker = "cfmoto",
            declares = setOf(Input.UP, Input.DOWN, Input.BACK, Input.SELECT),
        ),
    )

    val any = ring(Input.entries.toSet())

    /** Arrows round select. */
    private fun ring(inputs: Set<Input>) = generic(
        "ring", "D-pad", PadShape.RING, inputs,
        mapOf(
            PadPlace.UP to Input.UP, PadPlace.RIGHT to Input.RIGHT, PadPlace.DOWN to Input.DOWN,
            PadPlace.LEFT to Input.LEFT, PadPlace.MIDDLE to Input.SELECT,
        ),
        listOf(Mappings.direct, Mappings.step),
    )

    /** Some report a hold as a tap, so with no other button for the overlay, pressing twice opens it. */
    private fun knob(inputs: Set<Input>): SwitchgearLayout {
        val alone = Input.BACK !in inputs && Input.HOME !in inputs
        return generic(
            "knob", "Dial", PadShape.KNOB, inputs,
            mapOf(PadPlace.LEFT to Input.UP, PadPlace.RIGHT to Input.DOWN, PadPlace.MIDDLE to Input.SELECT),
            listOf(if (alone) Mappings.step.copy(doublePress = Mappings.step.longPress, longPress = emptyMap()) else Mappings.step),
        )
    }

    /** Those of [inputs] not on its [pad] are beside it. */
    private fun generic(
        id: String, name: String, shape: PadShape, inputs: Set<Input>, pad: Map<PadPlace, Input>, modes: List<Mapping>,
    ) = SwitchgearLayout(id, name, shape, pad.filterValues { it in inputs }, inputs.filter { it !in pad.values }.sorted(), modes)

    /** Which [device] has, given the inputs it [declared], null until it has, and the id of any the user has [chosen]. */
    fun of(device: DeviceIdentity?, declared: Set<Input>?, chosen: String?): DeviceButtons {
        val fitting = fitting(device, declared)
        fitting.firstOrNull { it.id == chosen }?.let { return DeviceButtons.Known(it, DeviceButtons.By.USER) }
        val model = device?.model?.uppercase()
        models.firstOrNull { model in it.models }?.let { return DeviceButtons.Known(it.layout, DeviceButtons.By.MODEL) }
        return when {
            declared == null -> DeviceButtons.Unheard
            fitting.isEmpty() -> DeviceButtons.None
            fitting.size == 1 -> DeviceButtons.Known(fitting.single(), DeviceButtons.By.INPUTS)
            else -> DeviceButtons.Unsure(fitting)
        }
    }

    /** Those [device] could have, the likeliest first. */
    fun fitting(device: DeviceIdentity?, declared: Set<Input>?): List<SwitchgearLayout> {
        val exact = models.filter { device?.model?.uppercase() in it.models }
        val inputs = declared ?: exact.firstOrNull()?.declares ?: return emptyList()
        val pad = inputs - Input.VOICE - Input.TRACKS
        if (pad.isEmpty()) return exact.map { it.layout }
        // Voice arrives as a command, so it's never declared.
        val heard = inputs + Input.VOICE
        val dial = Input.UP in inputs && Input.DOWN in inputs && Input.LEFT !in inputs && Input.RIGHT !in inputs
        val generic = if (dial) listOf(knob(heard), ring(heard)) else listOf(ring(heard))
        val alike = models.filter { it.declares == pad && it !in exact }
        val (made, others) = alike.partition { device != null && device.madeBy(it.maker) }
        return (exact + made).map { it.layout } + generic + others.map { it.layout }
    }

    private fun DeviceIdentity.madeBy(maker: String) =
        listOf(bluetoothName, name, manufacturer, vehicle).any { it?.contains(maker, ignoreCase = true) == true }
}
