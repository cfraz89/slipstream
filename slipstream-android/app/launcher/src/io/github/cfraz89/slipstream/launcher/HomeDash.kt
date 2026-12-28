package io.github.cfraz89.slipstream.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.updatedBy
import kotlin.concurrent.thread

/** An app as the taskbar names it: a component or a package. */
data class DashApp(val entry: String, val label: String, val icon: Drawable?, val current: Boolean = false)

/** What an item is, for drawing it. */
sealed interface ItemLook {
    /** [current]: the app in front on the device. */
    data class App(val title: String, val icon: Drawable?, val current: Boolean) : ItemLook

    /** [expanded] shows all its lines, and is followed by its [GroupAction]s. */
    data class Group(val group: NotificationGroup, val expanded: Boolean) : ItemLook
    data class GroupAction(val title: Int, val app: String, val last: Boolean) : ItemLook
    data object ClearAll : ItemLook
    data class Media(val control: String) : ItemLook
    data class Mode(val mode: DashMode, val current: Boolean) : ItemLook
}

data class DashItem(val key: ItemKey, val look: ItemLook, val run: () -> Unit)

/** Over whatever's on the device. Also holds what the dash lists on any screen. */
object HomeDash : DashScreen(DashState.Open(), keyed = true) {
    /** Home, while it's up to draw it. */
    @Volatile internal var host: Any? = null
    val hosted get() = host != null

    /** Supplied by the app: [covered] with an app behind; the apps to list; the [DashApp.entry] they start on. */
    override var covered by shared { mutableStateOf(false) }
    var apps by shared { mutableStateOf(emptyList<DashApp>()) }
    var previous by shared { mutableStateOf<String?>(null) }

    /** Supplied by the app: the device's buttons, null with none. */
    var pad by shared { mutableStateOf<DashPad?>(null) }

    /** Supplied by the app, to open an [DashApp.entry] and to change to an [DashMode.id]. */
    @Volatile var launch: (String) -> Unit = {}
    @Volatile var changeMode: (String) -> Unit = {}

    /** Supplied by the app: how an [DashApp.entry] last looked, null where there's no telling. Blocks. */
    @Volatile var snapshot: (String) -> Bitmap? = { null }

    /** The mode just changed to, shown for a moment. */
    var mode by shared { mutableStateOf<DashMode?>(null) }

    /** Supplied by home. */
    @Volatile internal var openNotification: (Note) -> Unit = {}

    internal var allApps by shared { mutableStateOf<Loadable<List<AppEntry>>>(Loadable.Loading) }
        private set

    internal fun loadApps(context: Context) {
        val app = context.applicationContext
        thread(name = "slipstream-apps") { allApps = allApps.updatedBy(Loadable.of { AppRepository.launchableApps(app) }) }
    }
}
