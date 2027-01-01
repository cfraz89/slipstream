package io.github.cfraz89.slipstream

import android.view.Display
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.cfraz89.slipstream.HomeDisplay.Companion.APP
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash
import io.github.cfraz89.slipstream.launcher.PhoneDash
import io.github.cfraz89.slipstream.launcher.Place
import io.github.cfraz89.slipstream.launcher.Section
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The phone remote's navbar, with the device's off. */
@RunWith(AndroidJUnit4::class)
class RemoteNavbarTest {
    @get:Rule(order = 0) val home = HomeDisplay()
    @get:Rule(order = 1) val screen = createEmptyComposeRule()

    /** Exactly, as the device's dash names its buttons too. */
    private fun tap(button: String) = screen.onNode(hasContentDescriptionExactly(button) and hasClickAction()).performClick()

    @Test
    fun itWorksTheDeviceWithItsNavbarOff() {
        val context = home.context
        val modules = Navbar.modules(context)
        val rows = RemoteControl.rows(context)
        Navbar.setModules(context, modules.turned(Navbar.Kind.NAVBAR, false))
        RemoteControl.setRows(context, listOf(listOf(RemoteControl.NAVBAR)))
        try {
            home.reconnect()
            home.waitFor("home, with the status bar alone") { HomeBars.current?.panels?.size == 1 && HomeDash.isOpen }
            onRemote {
                home.waitFor("the favourites") { Dash.favourites.isNotEmpty() }
                screen.waitForIdle()
                tap(context.packageManager.run { getApplicationLabel(getApplicationInfo(APP, 0)).toString() })
                home.waitFor("the favourite in front") { Dash.front == APP && !HomeDash.isOpen }
                tap("Dash")
                home.waitFor("the dash on the phone") { PhoneDash.isOpen }
                assertFalse("the device's opened too", HomeDash.isOpen)
                PhoneDash.close()
                Dash.open(context)
                screen.waitForIdle()
                tap("Back")
                home.waitFor("the menus") { HomeDash.place == Place.OnMenu(Section.SHORTCUTS) }
                tap("Back")
                home.waitFor("the app again") { !HomeDash.isOpen }
                assertEquals(APP, Dash.front)
                screen.waitForIdle()
                screen.mainClock.advanceTimeBy(NAMED_MS)
                fun mode() = HomeDash.pad!!.current.name.text(context)
                val before = mode()
                val app = HomeDash.front!!.label
                tap("Switchgear - $app: $before")
                home.waitFor("another mode") { mode() != before }
                val name = "$app - ${mode()}"
                fun named() = screen.onAllNodesWithText(name).fetchSemanticsNodes()
                    .any { (it.root as ViewRootForTest).view.display?.displayId == Display.DEFAULT_DISPLAY }
                home.waitFor("$name on the phone") { named() }
                screen.mainClock.advanceTimeBy(NAMED_MS)
                home.waitFor("it to go") { !named() }
            }
        } finally {
            Modes.choose(context, APP, Mapping.DPAD.id)
            PhoneDash.close()
            RemoteControl.setRows(context, rows)
            Navbar.setModules(context, modules)
            home.reconnect()
        }
    }

    @Test
    fun editingModulesKeepsTheAppsInTheTaskbar() {
        val context = home.context
        val modules = Navbar.modules(context)
        val rows = RemoteControl.rows(context)
        val parts = listOf(Navbar.Part.BUTTONS, Navbar.Part.TASKBAR)
        val navbar = modules.turned(Navbar.Kind.NAVBAR, false).with(Navbar.Kind.NAVBAR, parts)
        Navbar.setModules(context, navbar)
        RemoteControl.setRows(context, listOf(listOf(RemoteControl.NAVBAR)))
        try {
            home.reconnect()
            onRemote {
                val label = context.packageManager.run { getApplicationLabel(getApplicationInfo(APP, 0)).toString() }
                val app = screen.onNode(hasContentDescriptionExactly(label) and hasClickAction())
                home.waitFor("the favourites") { Dash.favourites.isNotEmpty() }
                app.assertExists()
                DeviceDisplay.switchTo(context, APP)
                home.waitFor("an app to have a mode") { HomeDash.front != null }
                val mode = screen.onNode(hasContentDescription("Switchgear - $label: ", substring = true) and hasClickAction())
                for (edited in listOf(parts + Navbar.Part.MODE, parts)) {
                    screen.runOnIdle {
                        Navbar.setModules(context, navbar.with(Navbar.Kind.NAVBAR, edited))
                        Modes.next(context, APP)
                    }
                    if (Navbar.Part.MODE in edited) mode.assertExists() else mode.assertDoesNotExist()
                    app.assertExists()
                }
            }
        } finally {
            Modes.choose(context, APP, Mapping.DPAD.id)
            RemoteControl.setRows(context, rows)
            Navbar.setModules(context, modules)
            home.reconnect()
        }
    }

    private companion object {
        /** Longer than a mode is named for. */
        const val NAMED_MS = 3_000L
    }
}
