package io.github.cfraz89.slipstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The service's headline; [retryable] offers a retry. [address] is the device it's about. */
data class Status(val text: Wording, val retryable: Boolean = false, val address: String? = null)

/** The one copy of [Status], which the notification, phone screen and tile follow. */
object SessionStatus {
    var current by shared { mutableStateOf(Status(SlipstreamService.WAITING)) }
}
