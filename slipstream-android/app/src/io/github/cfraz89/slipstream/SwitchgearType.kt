package io.github.cfraz89.slipstream

import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.launcher.Gesture

/** Where a device's buttons are, whatever they're mapped to: on its [pad], and [beside] it. */
sealed interface SwitchgearLayout {
    val pad: Map<PadPlace, Input>
    val beside: List<Input>

    val inputs get() = pad.values + beside

    fun place(input: Input) = pad.entries.firstOrNull { it.value == input }?.key

    /** Up, down, left and right round a middle button. */
    data class FourWay(override val pad: Map<PadPlace, Input>, override val beside: List<Input>) : SwitchgearLayout

    /** Turns left and right, and presses in the middle. */
    data class Dial(override val pad: Map<PadPlace, Input>, override val beside: List<Input>) : SwitchgearLayout
}

/**
 * A kind of switchgear. [mappings] are its built-in ones, the default first. [instant] are the inputs it
 * reports as a tap however long they're pressed.
 */
sealed class SwitchgearType(
    /** Saved. */
    val id: String,
    @StringRes val name: Int,
    val illustration: Illustration,
    val layout: SwitchgearLayout,
    val mappings: List<Mapping.BuiltIn>,
    private val instant: Set<Input> = emptySet(),
) {
    /** What a rider would call [input]. */
    @StringRes
    fun title(input: Input) = layout.place(input)?.let(illustration::title) ?: input.title

    fun canHold(input: Input) = input !in instant

    fun gestures(input: Input) = Gesture.entries.filter { it != Gesture.HOLD || canHold(input) }

    /** For [dashDefault]. */
    protected open val dashGesture get() = Gesture.HOLD

    /**
     * What can open the dash. The pad's outer buttons move through it, and its middle can only be spared
     * where right can select.
     */
    val dashChoices: List<ButtonPress> by lazy {
        val middle = layout.pad[PadPlace.MIDDLE]
        val spared = layout is SwitchgearLayout.FourWay && PadPlace.LEFT in layout.pad && PadPlace.RIGHT in layout.pad
        (listOfNotNull(middle) + layout.beside.filter { it != Input.HOME })
            .flatMap { input -> gestures(input).map { ButtonPress(input, it) } }
            .filter { it.input != middle || it.gesture != Gesture.PRESS || spared }
    }

    /** What opens the dash until the user says, on the middle button if there is one. */
    val dashDefault get() = dashChoices.firstOrNull { it.gesture == dashGesture } ?: dashChoices.firstOrNull()

    /** How to tell a real device has it: its [models], its [maker] in what it calls itself, and what it [declares]. */
    class Signature(val models: Set<String>, val maker: String, val declares: Set<Input>)

    /** The 1000MT-X's. Its pad sends back for left, select for right and voice for the middle. */
    data object CfmotoPad : SwitchgearType(
        "cfmoto-pad", R.string.cfmoto_pad,
        Illustration.CfmotoPad,
        SwitchgearLayout.FourWay(
            mapOf(
                PadPlace.UP to Input.UP, PadPlace.RIGHT to Input.SELECT, PadPlace.DOWN to Input.DOWN,
                PadPlace.LEFT to Input.BACK, PadPlace.MIDDLE to Input.VOICE,
            ),
            emptyList(),
        ),
        listOf(
            Mapping.BuiltIn(
                "cfmoto-1000mtx-dpad", R.string.d_pad,
                mapOf(
                    Input.UP to Action.UP, Input.DOWN to Action.DOWN,
                    Input.BACK to Action.LEFT, Input.SELECT to Action.RIGHT,
                    Input.VOICE to Action.SELECT,
                ),
                doublePress = mapOf(Input.VOICE to Action.BACK),
            ),
            Mapping.BuiltIn(
                "cfmoto-1000mtx-standard", R.string.group_navigation,
                mapOf(
                    Input.UP to Action.PREVIOUS, Input.DOWN to Action.NEXT,
                    Input.BACK to Action.BACK, Input.SELECT to Action.SELECT,
                    Input.VOICE to Action.SELECT,
                ),
            ),
        ),
        instant = setOf(Input.UP, Input.DOWN, Input.BACK, Input.SELECT),
    ) {
        val signature = Signature(setOf("FA85"), "cfmoto", setOf(Input.UP, Input.DOWN, Input.BACK, Input.SELECT))
    }

    /** Of any device with these [heard]. */
    data class DPad(val heard: Set<Input>) : SwitchgearType(
        "ring", R.string.d_pad,
        Illustration.DPad,
        SwitchgearLayout.FourWay(ARROWS.having(heard), heard.beside(ARROWS)),
        listOf(Mapping.DPAD, Mapping.NAVIGATION),
    )

    /** Likewise. */
    data class Dial(val heard: Set<Input>) : SwitchgearType(
        "knob", R.string.dial,
        Illustration.Dial,
        SwitchgearLayout.Dial(TURNS.having(heard), heard.beside(TURNS)),
        listOf(Mapping.NAVIGATION),
        instant = setOf(Input.UP, Input.DOWN),
    ) {
        /** Some report a hold as a tap, so with no other button for the dash, pressing twice opens it. */
        override val dashGesture get() = if (Input.BACK in heard || Input.HOME in heard) Gesture.HOLD else Gesture.TWICE
    }

    companion object {
        /** For a device that hasn't said. */
        val any: SwitchgearType = DPad(Input.entries.toSet())

        /** Which [device] has, given the inputs it [declared], null until it has, and the id of any the user has [chosen]. */
        fun of(device: DeviceIdentity?, declared: Set<Input>?, chosen: String?): DeviceSwitchgear {
            val fitting = fitting(device, declared)
            fitting.firstOrNull { it.id == chosen }?.let { return DeviceSwitchgear.Known(it, DeviceSwitchgear.By.USER) }
            if (device.isModelOf(CfmotoPad.signature)) return DeviceSwitchgear.Known(CfmotoPad, DeviceSwitchgear.By.MODEL)
            return when {
                declared == null -> DeviceSwitchgear.Unheard
                fitting.isEmpty() -> DeviceSwitchgear.None
                fitting.size == 1 -> DeviceSwitchgear.Known(fitting.single(), DeviceSwitchgear.By.INPUTS)
                else -> DeviceSwitchgear.Unsure(fitting)
            }
        }

        /** Those [device] could have, the likeliest first. */
        fun fitting(device: DeviceIdentity?, declared: Set<Input>?): List<SwitchgearType> {
            val signature = CfmotoPad.signature
            val exact = device.isModelOf(signature)
            val inputs = declared ?: if (exact) signature.declares else return emptyList()
            val pad = inputs - Input.VOICE - Input.TRACKS
            if (pad.isEmpty()) return if (exact) listOf(CfmotoPad) else emptyList()
            // Voice arrives as a command, so it's never declared.
            val heard = inputs + Input.VOICE
            val dial = Input.UP in inputs && Input.DOWN in inputs && Input.LEFT !in inputs && Input.RIGHT !in inputs
            val generic = if (dial) listOf(Dial(heard), DPad(heard)) else listOf(DPad(heard))
            return when {
                exact || pad == signature.declares && device.isFrom(signature.maker) -> listOf(CfmotoPad) + generic
                pad == signature.declares -> generic + CfmotoPad
                else -> generic
            }
        }

        private fun DeviceIdentity?.isModelOf(signature: Signature) = this?.model?.uppercase() in signature.models

        private fun DeviceIdentity?.isFrom(maker: String) =
            this != null && listOf(bluetoothName, name, manufacturer, vehicle).any { it?.contains(maker, ignoreCase = true) == true }
    }
}

private val ARROWS = mapOf(
    PadPlace.UP to Input.UP, PadPlace.RIGHT to Input.RIGHT, PadPlace.DOWN to Input.DOWN,
    PadPlace.LEFT to Input.LEFT, PadPlace.MIDDLE to Input.SELECT,
)
private val TURNS = mapOf(PadPlace.LEFT to Input.UP, PadPlace.RIGHT to Input.DOWN, PadPlace.MIDDLE to Input.SELECT)

private fun Map<PadPlace, Input>.having(heard: Set<Input>) = filterValues { it in heard }

/** Those not on the [pad]. */
private fun Set<Input>.beside(pad: Map<PadPlace, Input>) = filter { it !in pad.values }.sorted()

/** What's known of a device's switchgear. */
sealed interface DeviceSwitchgear {
    /** To work with; null when there's none. */
    val type: SwitchgearType?

    /** It hasn't connected to say, so it may have any. */
    data object Unheard : DeviceSwitchgear {
        override val type get() = SwitchgearType.any
    }

    /** Only a touchscreen. */
    data object None : DeviceSwitchgear {
        override val type = null
    }

    data class Known(override val type: SwitchgearType, val by: By) : DeviceSwitchgear

    /** Several fit, [candidates], the likeliest first: only the user can tell. */
    data class Unsure(val candidates: List<SwitchgearType>) : DeviceSwitchgear {
        override val type get() = candidates.first()
    }

    /** What settled it: the device's model, its declared buttons, the user, or a [SwitchgearOverride]. */
    enum class By { MODEL, INPUTS, USER, OVERRIDE }
}
