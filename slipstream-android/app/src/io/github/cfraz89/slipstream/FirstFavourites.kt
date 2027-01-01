package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.cfraz89.slipstream.launcher.ShortcutStore

/** A new install's favourites: the apps used most on the phone. */
object FirstFavourites {
    private const val COUNT = 4

    /** Blocks. */
    fun suggest(context: Context) {
        if (ShortcutStore.chosen(context) || Dash.hasHistory(context)) return
        val pm = context.packageManager
        val home = pm.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        val used = Shell.mostUsed()
        ShortcutStore.suggest(context, pick(used, setOfNotNull(context.packageName, home)) { pm.getLaunchIntentForPackage(it)?.component })
    }

    /** From [used], most first, those with a [launcher] activity. */
    fun pick(used: List<String>, besides: Set<String>, launcher: (String) -> ComponentName?): List<ComponentName> =
        used.asSequence().filter { it !in besides }.mapNotNull(launcher).take(COUNT).toList()
}
