package io.github.cfraz89.slipstream

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** On boot and after an update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SlipstreamMode.listen(context)
    }
}
