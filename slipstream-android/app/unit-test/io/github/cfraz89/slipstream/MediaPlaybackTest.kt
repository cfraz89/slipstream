package io.github.cfraz89.slipstream

import android.media.AudioAttributes
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaPlaybackTest {
    @Test
    fun mediaAndPromptsAreCarried() {
        for (usage in listOf(
            AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN,
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, AudioAttributes.USAGE_ASSISTANT,
        )) assertTrue("$usage", MediaPlayback.carried(usage))
    }

    @Test
    fun callsAndThePhonesNoisesArent() {
        for (usage in listOf(
            AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_NOTIFICATION,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE, AudioAttributes.USAGE_ALARM,
            AudioAttributes.USAGE_ASSISTANCE_SONIFICATION,
        )) assertFalse("$usage", MediaPlayback.carried(usage))
    }
}
