package io.github.cfraz89.slipstream.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable

/** One launchable activity, resolved for display. */
data class AppEntry(
    val component: ComponentName,
    val label: String,
    val icon: Drawable,
)

object AppRepository {
    fun launchableApps(context: Context): List<AppEntry> {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        return pm.queryIntentActivities(query, 0)
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .map { resolved ->
                AppEntry(
                    component = ComponentName(
                        resolved.activityInfo.packageName,
                        resolved.activityInfo.name,
                    ),
                    label = resolved.loadLabel(pm).toString(),
                    icon = resolved.loadIcon(pm),
                )
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}
