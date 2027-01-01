package io.github.cfraz89.slipstream

import android.content.SharedPreferences
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** On is Slipstream mode; the subtitle shows the status. */
class SlipstreamTile : TileService() {
    private val changed = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "mode" || key == "status" || key == "listening") show()
    }

    override fun onStartListening() {
        Profiles.global(this).registerOnSharedPreferenceChangeListener(changed)
        Profiles.prefs(this).also { profile = it }.registerOnSharedPreferenceChangeListener(changed)
        Listening.listeners += listeningChanged
        show()
    }

    private val listeningChanged: () -> Unit = { mainExecutor.execute(::show) }

    override fun onStopListening() {
        Listening.listeners -= listeningChanged
        Profiles.global(this).unregisterOnSharedPreferenceChangeListener(changed)
        profile?.unregisterOnSharedPreferenceChangeListener(changed)
        profile = null
    }

    /** The mode lives in the profile's settings. */
    private var profile: android.content.SharedPreferences? = null

    override fun onClick() {
        SlipstreamMode.setOn(this, !SlipstreamMode.isOn(this), "the Quick Settings tile")
    }

    private fun show() {
        val tile = qsTile ?: return
        tile.state = if (SlipstreamMode.isOn(this)) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(SlipstreamMode.name(this))
        val subtitle = when {
            !SlipstreamMode.isListening(this) -> wording(R.string.off)
            else -> when (Listening.current) {
                is Loadable.Failed -> wording(R.string.error)
                Loadable.Loading -> wording(R.string.not_ready)
                is Loadable.Loaded -> SessionStatus.current.text
            }
        }
        tile.subtitle = subtitle.text(this)
        tile.updateTile()
    }
}
