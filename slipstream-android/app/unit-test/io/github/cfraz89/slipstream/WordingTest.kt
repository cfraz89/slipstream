package io.github.cfraz89.slipstream

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "es")
class WordingTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun itsTheLanguageItsShownIn() {
        val failed = wording(R.string.title_reason, wording(R.string.couldnt_connect, "Dash"), Wording.Plain("adb: closed"))
        assertEquals("No se ha podido conectar con Dash: adb: closed", failed.text(context))
        assertEquals("Couldn't connect to Dash: adb: closed",failed.text(context.inEnglish()))
    }

    @Test
    fun aPartIsLowercaseMidSentence() {
        val hold = wording(R.string.gesture_hold, Wording.Lowercase(wording(R.string.middle)))
        assertEquals("Mantener centro", hold.text(context))
        assertEquals("Hold middle", hold.text(context.inEnglish()))
    }

    @Test
    fun anExceptionSaysItsReasonElseItsMessage() {
        val reason = wording(R.string.no_answer)
        assertEquals(reason, UserError(wording(R.string.couldnt_connect, "Dash"), reason).reason())
        assertEquals(Wording.Plain("closed"), IOException("closed").reason())
        assertNull(IOException().reason())
    }
}
