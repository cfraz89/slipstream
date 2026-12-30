package io.github.cfraz89.slipstream

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.cfraz89.slipstream.launcher.LauncherTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Home's list of devices. */
@RunWith(AndroidJUnit4::class)
class DeviceRowsTest {
    @get:Rule val screen = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val new = NearbyDevice("AA:BB:CC:DD:EE:03", "New", NearbyDevice.State.UNPAIRED)

    private var devices by mutableStateOf(
        listOf(
            HomeDevice("AA:BB:CC:DD:EE:01", "Bike", DeviceIcon.BIKE, enabled = true),
            HomeDevice("AA:BB:CC:DD:EE:02", "Car", DeviceIcon.CAR, enabled = false),
        ),
    )
    private var detected by mutableStateOf(emptySet<String>())
    private var connecting by mutableStateOf<DeviceRow.Connecting?>(null)
    private val tapped = mutableListOf<Pair<String, DeviceAction>>()
    private val edited = mutableListOf<String>()
    private val removed = mutableListOf<String>()
    private lateinit var activity: ComponentActivity

    private val edits = DeviceEdits(
        onAutoconnect = { row, on -> devices = devices.map { if (it.address == row.address) it.copy(enabled = on) else it } },
        onEdit = { edited += it.title },
        onRemove = { removed += it.title },
    )

    @Before
    fun open() {
        // Keeps the permissions ungranted, for [ErrorCardTest].
        SetupActions.settingUp = true
        activity = instrumentation.startActivitySync(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as ComponentActivity
        instrumentation.runOnMainSync {
            activity.setContent {
                LauncherTheme {
                    DeviceRows(RemoteTones(activity), DeviceRow.of(devices, listOf(new), detected, connecting), edits) { device, action ->
                        tapped += device.title to action
                    }
                }
            }
        }
    }

    @After
    fun close() = instrumentation.runOnMainSync { activity.finish() }

    private fun count(title: String, description: String) =
        screen.onAllNodes(hasText(title) and hasContentDescription(description)).fetchSemanticsNodes().size

    private fun openSheet(title: String) {
        screen.onNodeWithContentDescription("$title options").performClick()
        screen.waitForIdle()
    }

    private fun awaitSheetClosed() = screen.waitUntil(5_000) { screen.onAllNodes(hasText("Edit")).fetchSemanticsNodes().isEmpty() }

    @Test
    fun aTapDoesWhatADeviceOffersUntilOneConnects() {
        screen.onNodeWithText("Bike").assertIsEnabled().performClick()
        screen.onNodeWithText("Car").performClick()
        screen.onNodeWithText("New").performClick()
        assertEquals(
            listOf("Bike" to DeviceAction.CONNECT, "Car" to DeviceAction.CONNECT, "New" to DeviceAction.PAIR),
            tapped,
        )
        assertEquals("Connect", screen.onNodeWithText("Car").fetchSemanticsNode().config[SemanticsActions.OnClick].label)

        connecting = DeviceRow.Connecting(devices[0].address)
        screen.waitUntil(5_000) { screen.onAllNodes(hasStateDescription("Connecting")).fetchSemanticsNodes().size == 1 }
        screen.onNodeWithText("Bike").assertIsNotEnabled()
        screen.onNodeWithText("Car").assertIsNotEnabled()
    }

    @Test
    fun iconsSayWhichAutoconnectAndWhichAreNearby() {
        assertEquals(1, count("Bike", "Autoconnect"))
        assertEquals(0, count("Car", "Autoconnect"))
        assertEquals(0, count("Car", "Nearby"))
        detected = setOf(devices[1].address)
        screen.waitUntil(5_000) { count("Car", "Nearby") == 1 }
        assertEquals(0, count("Bike", "Nearby"))
    }

    @Test
    fun theSheetTurnsAutoconnectOnAndOff() {
        openSheet("Car")
        screen.onNodeWithText("Autoconnect").assertIsOff().performClick()
        screen.waitForIdle()
        screen.onNodeWithText("Autoconnect").assertIsOn().performClick()
        screen.waitForIdle()
        screen.onNodeWithText("Autoconnect").assertIsOff()
        assertEquals(emptyList<Any>(), tapped)
    }

    @Test
    fun theSheetEditsAndRemoves() {
        screen.onNodeWithContentDescription("New options").assertDoesNotExist()
        openSheet("Car")
        screen.onNodeWithText("Edit").performClick()
        awaitSheetClosed()
        assertEquals(listOf("Car"), edited)

        for (answer in listOf("Cancel", "Remove")) {
            openSheet("Car")
            screen.onNodeWithText("Remove").performClick()
            awaitSheetClosed()
            assertEquals(emptyList<String>(), removed)
            screen.onNodeWithText("Remove Car?").assertExists()
            screen.onNodeWithText(answer).performClick()
            screen.waitForIdle()
        }
        assertEquals(listOf("Car"), removed)
    }
}
