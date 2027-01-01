package io.github.cfraz89.slipstream

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Picks an app, returned as [EXTRA_PACKAGE]. */
class AppPickerActivity : ComponentActivity(), ProfileEditor {
    override val editingProfile: String? get() = intent.getStringExtra(Profiles.EXTRA_PROFILE)

    companion object {
        const val EXTRA_PACKAGE = "package"
    }

    private class App(val pkg: String, val label: String, val icon: Drawable)

    private var apps by mutableStateOf<Loadable<List<App>>>(Loadable.Loading)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Thread({
            val found = Loadable.of(::load)
            runOnUiThread { if (!isDestroyed) apps = found }
        }, "slipstream-apps").start()
        setContent {
            SlipstreamTheme {
                Page({ TopBar(stringResource(R.string.choose_app), onBack = { finish() }) }) {
                    Spacer(Modifier.height(12.dp))
                    Loaded(apps, Modifier.fillMaxWidth().padding(vertical = 32.dp)) { all ->
                        SegmentedList {
                            all.forEach { app ->
                                ListItem(
                                    onClick = {
                                        setResult(RESULT_OK, Intent().putExtra(EXTRA_PACKAGE, app.pkg))
                                        finish()
                                    },
                                    leadingContent = { PictureBadge(app.icon) },
                                    shapes = ListItemDefaults.segmentShapes(),
                                    colors = ListItemDefaults.segmentColors(),
                                ) { Text(app.label) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun load(): List<App> {
        val pm = packageManager
        val seen = mutableSetOf<String>()
        return pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0,
        ).mapNotNull { info ->
            val app = info.activityInfo.applicationInfo
            if (app.packageName == packageName || !seen.add(app.packageName)) {
                null
            } else {
                App(app.packageName, app.loadLabel(pm).toString(), app.loadIcon(pm))
            }
        }.sortedBy { it.label.lowercase() }
    }
}
