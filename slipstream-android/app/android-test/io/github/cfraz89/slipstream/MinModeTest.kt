package io.github.cfraz89.slipstream

import android.view.Display
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** An app on the device with its power saving screen on the phone. */
@RunWith(AndroidJUnit4::class)
class MinModeTest {
    @get:Rule val home = HomeDisplay()

    @Before
    fun saving() {
        home.sh("am start --display ${Shell.displayId} -f 0x18000000 -n $APP")
        home.waitFor("the app on the device") { on(Shell.displayId, APP) && Shell.seen?.front == PACKAGE }
        home.sh("am start --display 0 -a com.android.systemui.action.START_MINMODE -f $FLAGS -n $SAVING")
        home.waitFor("its power saving screen on the phone") { on(Display.DEFAULT_DISPLAY, SAVING) }
        letServerHear()
    }

    /** It looks after the phone changes, and nothing says when. */
    private fun letServerHear() = Thread.sleep(3_000)

    @After
    fun close() {
        home.sh("input -d 0 keyevent KEYCODE_HOME")
        home.sh("am stack list").lines().filter { " $APP " in it || " $SAVING " in it }
            .forEach { home.sh("am stack remove ${it.substringAfter("taskId=").substringBefore(':')}") }
    }

    @Test
    fun theAppStaysOnTheDeviceAsItCloses() {
        openOnPhone()
        home.waitFor("the app back on the device") { on(Shell.displayId, APP) && Shell.seen?.front == PACKAGE }
        home.waitFor("the power saving screen still on the phone") { on(Display.DEFAULT_DISPLAY, SAVING) }
    }

    @Test
    fun anotherAppStaysInFront() {
        DeviceDisplay.switchTo(home.context, HomeDisplay.APP)
        home.waitFor("another app in front") { Shell.seen?.front == HomeDisplay.APP }
        letServerHear()
        openOnPhone()
        home.waitFor("the app back under the other") {
            on(Shell.displayId, APP) && Shell.seen?.run { front == HomeDisplay.APP && PACKAGE in recent } == true
        }
    }

    @Test
    fun openingTheAppLeavesItOnThePhone() {
        home.sh("input -d 0 keyevent KEYCODE_HOME")
        home.waitFor("the phone's home") { !home.taskVisible(SAVING) }
        letServerHear()
        openOnPhone()
        home.waitFor("the app on the phone") { on(Display.DEFAULT_DISPLAY, APP) }
        DeviceDisplay.switchTo(home.context, APP)
        home.waitFor("the app on the device") { on(Shell.displayId, APP) && home.taskVisible(APP) }
        home.waitFor("its power saving screen on the phone") { on(Display.DEFAULT_DISPLAY, SAVING) }
    }

    private fun openOnPhone() = home.sh("am start --display 0 -f $FLAGS -n $APP")

    private fun on(display: Int?, component: String) = home.sh("am stack list").split("RootTask id=")
        .any { "displayId=$display " in it && " $component " in it }

    private companion object {
        const val PACKAGE = "$APP_ID.test"
        const val APP = "$PACKAGE/$APP_ID.StayingActivity"
        const val SAVING = "$PACKAGE/$APP_ID.MinModeActivity"
        /** NEW_TASK | NO_ANIMATION. */
        const val FLAGS = "0x10010000"
    }
}
