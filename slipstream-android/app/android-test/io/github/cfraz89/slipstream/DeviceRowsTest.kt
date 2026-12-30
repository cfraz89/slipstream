package io.github.cfraz89.slipstream

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.launcher.LauncherTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's devices as buttons. */
@RunWith(AndroidJUnit4::class)
class DeviceRowsTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val devices = listOf(
        HomeDevice("AA:BB:CC:DD:EE:01", "Bike", DeviceIcon.BIKE, enabled = true),
        HomeDevice("AA:BB:CC:DD:EE:02", "Car", DeviceIcon.CAR, enabled = false),
    )
    private val new = NearbyDevice("AA:BB:CC:DD:EE:03", "New", NearbyDevice.State.UNPAIRED)

    /** Home's, not started, so nothing moves but where a test opens it. */
    private val home = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }

    private var detected by mutableStateOf(emptySet<String>())
    private var connecting by mutableStateOf<DeviceRow.Connecting?>(null)
    private val tapped = mutableListOf<Pair<String, DeviceAction>>()
    private val edited = mutableListOf<String>()
    private val removed = mutableListOf<String>()
    private lateinit var activity: ComponentActivity

    @Before
    fun open() {
        activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        moveHome(Lifecycle.State.CREATED)
        instrumentation.runOnMainSync {
            activity.setContent {
                LauncherTheme {
                    val rows = DeviceRow.of(devices, listOf(new), detected, connecting)
                    CompositionLocalProvider(LocalLifecycleOwner provides home) {
                        DeviceRows(RemoteTones(activity), rows, { edited += it.title }, { removed += it.title }) { device, action ->
                            tapped += device.title to action
                        }
                    }
                }
            }
        }
    }

    @After
    fun close() = instrumentation.runOnMainSync { activity.finish() }

    private fun moveHome(state: Lifecycle.State) = instrumentation.runOnMainSync { home.lifecycle.currentState = state }

    private fun count(description: String) = screen.onAllNodes(hasContentDescription(description)).fetchSemanticsNodes().size

    private fun swipe(title: String) {
        screen.onNodeWithText(title).performTouchInput { swipeLeft() }
        screen.waitForIdle()
    }

    @Test
    fun aDeviceIsAButtonUntilOneConnects() {
        screen.onNodeWithText("Bike").assertHasClickAction().performClick()
        screen.onNodeWithText("Car").performClick()
        screen.onNodeWithText("New").performClick()
        assertEquals(
            listOf("Bike" to DeviceAction.CONNECT, "Car" to DeviceAction.CONNECT, "New" to DeviceAction.PAIR),
            tapped,
        )
        assertEquals(1, count("Autoconnect"))

        screen.onNodeWithText("Nearby").assertDoesNotExist()
        detected = setOf(devices[0].address)
        screen.waitUntil(5_000) { screen.onAllNodes(hasText("Bike") and hasText("Nearby")).fetchSemanticsNodes().size == 1 }

        connecting = DeviceRow.Connecting(devices[0].address)
        screen.waitUntil(5_000) { screen.onAllNodes(hasStateDescription("Connecting")).fetchSemanticsNodes().size == 1 }
        screen.onNodeWithText("Bike").assertHasNoClickAction()
        screen.onNodeWithText("Car").assertHasNoClickAction()
    }

    @Test
    fun aSwipeRevealsEditAndRemoveOnOneDevice() {
        screen.onNodeWithContentDescription("Edit Car").assertDoesNotExist()
        swipe("Car")
        screen.onNodeWithContentDescription("Edit Car").performClick()
        assertEquals(listOf("Car"), edited)
        screen.waitUntil(5_000) { count("Edit Car") == 0 }

        swipe("Car")
        swipe("Bike")
        screen.waitUntil(5_000) { count("Edit Car") == 0 && count("Edit Bike") == 1 }
        screen.onNodeWithText("Bike").performClick()
        screen.waitUntil(5_000) { count("Edit Bike") == 0 }
        assertEquals(emptyList<Any>(), tapped)

        swipe("New")
        screen.onNodeWithContentDescription("Edit New").assertDoesNotExist()
    }

    @Test
    fun removingAsksFirst() {
        swipe("Car")
        screen.onNodeWithContentDescription("Remove Car").performClick()
        screen.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<String>(), removed)
        screen.waitUntil(5_000) { count("Remove Car") == 0 }

        swipe("Car")
        screen.onNodeWithContentDescription("Remove Car").performClick()
        screen.onNodeWithText("Remove").performClick()
        assertEquals(listOf("Car"), removed)
    }

    @Test
    fun aScreenReaderHasTheActionsWithoutSwiping() {
        fun config(title: String) = screen.onNodeWithText(title).fetchSemanticsNode().config
        fun actions(title: String) = config(title).getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
        assertEquals(listOf("Edit", "Remove"), actions("Car"))
        assertEquals(emptyList<String>(), actions("New"))
        assertEquals("Connect", config("Car")[SemanticsActions.OnClick].label)
    }

    @Test
    fun theFirstDeviceSlidesALittleEachTimeHomeOpens() {
        fun width(title: String) = screen.onNodeWithText(title).fetchSemanticsNode().size.width
        val rest = width("Bike")
        screen.mainClock.autoAdvance = false
        fun awaitFrame(condition: () -> Boolean) = screen.waitUntil(5_000) {
            screen.mainClock.advanceTimeByFrame()
            condition()
        }
        repeat(2) {
            moveHome(Lifecycle.State.STARTED)
            awaitFrame { width("Bike") < rest }
            assertEquals(rest, width("Car"))
            awaitFrame { width("Bike") == rest }
            moveHome(Lifecycle.State.CREATED)
        }
    }
}
