package io.github.cfraz89.slipstream

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import io.github.cfraz89.slipstream.hidden.AudioMixBuilder
import io.github.cfraz89.slipstream.hidden.AudioMixingRuleBuilder
import io.github.cfraz89.slipstream.hidden.AudioPolicyBuilder
import io.github.cfraz89.slipstream.hidden.Hidden
import io.github.cfraz89.slipstream.hidden.HiddenAudioAttributesBuilder
import io.github.cfraz89.slipstream.hidden.HiddenAudioManager
import io.github.cfraz89.slipstream.hidden.HiddenAudioRecordBuilder

/**
 * Sends what the device's speakers carry to a recording in place of the phone's speaker, at full
 * level whatever the phone's volume.
 */
internal class MediaRoute(private val shell: Context, private val format: AudioFormat) : AutoCloseable {
    private val audio = Hidden.wrap<HiddenAudioManager>(shell.getSystemService(AudioManager::class.java))

    private val mix = run {
        val rule = Hidden.new<AudioMixingRuleBuilder>("$POLICY.AudioMixingRule\$Builder")
        for (usage in MediaPlayback.CARRIED) {
            rule.addMixRule(RULE_MATCH_ATTRIBUTE_USAGE, AudioAttributes.Builder().setUsage(usage).build())
        }
        val builder = Hidden.new<AudioMixBuilder>("$POLICY.AudioMix\$Builder", rule.build())
        builder.setFormat(format)
        builder.setRouteFlags(ROUTE_FLAG_LOOP_BACK)
        builder.build()
    }

    private val policy = run {
        val builder = Hidden.new<AudioPolicyBuilder>("$POLICY.AudioPolicy\$Builder", shell)
        builder.addMix(mix)
        builder.build()
    }

    init {
        val status = audio.registerAudioPolicy(policy)
        check(status == SUCCESS) { "Audio policy refused: $status" }
    }

    fun record(bufferBytes: Int): AudioRecord {
        val source = AudioAttributes.Builder()
        Hidden.wrap<HiddenAudioAttributesBuilder>(source).run {
            setInternalCapturePreset(REMOTE_SUBMIX)
            // Which submix, as AudioPolicy.createAudioRecordSink names it.
            addTag("addr=${mix.getRegistration()}")
        }
        val builder = AudioRecord.Builder().setContext(shell).setAudioFormat(format).setBufferSizeInBytes(bufferBytes)
        Hidden.wrap<HiddenAudioRecordBuilder>(builder).setAudioAttributes(source.build())
        return builder.build()
    }

    override fun close() = audio.unregisterAudioPolicy(policy)

    private companion object {
        const val POLICY = "android.media.audiopolicy"
        /** AudioManager.SUCCESS */
        const val SUCCESS = 0
        /** AudioMixingRule.RULE_MATCH_ATTRIBUTE_USAGE */
        const val RULE_MATCH_ATTRIBUTE_USAGE = 1
        /** AudioMix.ROUTE_FLAG_LOOP_BACK */
        const val ROUTE_FLAG_LOOP_BACK = 2
        /** MediaRecorder.AudioSource.REMOTE_SUBMIX */
        const val REMOTE_SUBMIX = 8
    }
}
