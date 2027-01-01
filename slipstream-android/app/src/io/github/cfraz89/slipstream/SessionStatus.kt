package io.github.cfraz89.slipstream

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** A failure, with a retry: of one attempt, or lasting until it's fixed. */
enum class Fault { ONE_OFF, LASTING }

/** The service's headline; [fault] is set where it's a failure. [address] is the device it's about. */
data class Status(val text: Wording, val fault: Fault? = null, val address: String? = null)

/** The one copy of [Status], which the notification, phone screen and tile follow. */
object SessionStatus {
    var current by shared { mutableStateOf(Status(SlipstreamService.WAITING)) }
}
