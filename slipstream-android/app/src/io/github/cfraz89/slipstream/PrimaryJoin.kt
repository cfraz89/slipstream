package io.github.cfraz89.slipstream

/** What Android's `cmd wifi` says about switching the phone's WiFi over to a device's AP. */
object PrimaryJoin {
    /** From connect-network's output: 13 and 14 keep it for root. */
    fun refused(output: String) = "SecurityException" in output

    /** From status's output. */
    fun on(ssid: String, status: String) = "Wifi is connected to \"$ssid\"" in status
}
