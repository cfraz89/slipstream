package io.github.cfraz89.slipstream

import androidx.annotation.StringRes
import io.github.cfraz89.slipstream.ui.R

/** Where the phone's sound plays. */
enum class SoundOutput(@StringRes val title: Int) { DEVICE(R.string.device), PHONE(R.string.phone) }
