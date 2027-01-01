package io.github.cfraz89.slipstream

/** Manual instructions for each setup issue. */
object SetupHelp {
    private val WHY = wording(R.string.help_why)

    val developerOptions = Help(
        R.string.help_developer_options, wording(R.string.help_developer_options_why, WHY), R.array.help_developer_options_steps,
    )

    val wirelessDebugging = Help(
        R.string.help_wireless_debugging, wording(R.string.help_wireless_debugging_why, WHY), R.array.help_wireless_debugging_steps,
    )

    val pair = Help(R.string.help_pair, wording(R.string.help_pair_why, WHY), R.array.help_pair_steps)

    fun serverStopped(error: Wording?): Help {
        val why = wording(R.string.help_server_stopped_why)
        return Help(
            R.string.help_server_stopped, error?.let { wording(R.string.help_server_stopped_last, why, it) } ?: why,
            R.array.help_server_stopped_steps,
        )
    }

    val installAndroidAuto = Help(R.string.help_install_aa, wording(R.string.help_install_aa_why), R.array.help_install_aa_steps)

    val headUnitServer = Help(R.string.help_aa_server, wording(R.string.help_aa_server_why), R.array.help_aa_server_steps)

    val permissions = Help(R.string.help_permissions, wording(R.string.help_permissions_why), R.array.help_permissions_steps)

    val usbDebugging = Help(R.string.help_usb_debugging, wording(R.string.help_usb_debugging_why), R.array.help_usb_debugging_steps)

    val settingsRefused = Help(
        R.string.help_settings_refused, wording(R.string.help_settings_refused_why), R.array.help_settings_refused_steps,
    )

    val inputBlocked = Help(R.string.help_input_blocked, wording(R.string.help_input_blocked_why), R.array.help_input_blocked_steps)

    val blockRefused = Help(R.string.help_block_refused, wording(R.string.help_block_refused_why), R.array.help_block_refused_steps)

    val blockDisables = Help(R.string.help_block_disables, wording(R.string.help_block_disables_why), R.array.help_block_disables_steps)

    val bluetooth = Help(R.string.help_bluetooth, wording(R.string.help_bluetooth_why), R.array.help_bluetooth_steps)

    val tailscale = Help(R.string.tailscale, wording(R.string.help_tailscale_why), R.array.help_tailscale_steps)

    val vpn = Help(R.string.vpn, wording(R.string.help_vpn_why), R.array.help_vpn_steps)
}
