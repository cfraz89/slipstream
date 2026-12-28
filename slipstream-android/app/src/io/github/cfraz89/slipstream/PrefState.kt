package io.github.cfraz89.slipstream

import android.content.SharedPreferences
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf

/** What [read] gives, read again as [prefs] change. They hold listeners weakly, so it lasts as long as its owner. */
class PrefState<T>(prefs: SharedPreferences, private val read: () -> T) : State<T> {
    private val state = shared { mutableStateOf(read()) }
    override val value: T get() = state.value

    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> state.value = read() }

    init {
        prefs.registerOnSharedPreferenceChangeListener(changed)
    }
}
