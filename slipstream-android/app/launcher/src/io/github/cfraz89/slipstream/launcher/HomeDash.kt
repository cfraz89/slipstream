package io.github.cfraz89.slipstream.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.ui.R as UiR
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

    /** [open]: its layer shows, under it unless a [QuickSetting.page]. */
    data class Setting(val setting: QuickSetting, val open: Boolean) : ItemLook
    data class Scale(val scale: DashScale, val open: Boolean) : ItemLook

    /** Under its [Setting]. */
    data class Choice(val title: Int, val current: Boolean, val last: Boolean) : ItemLook
    data class Step(val larger: Boolean) : ItemLook

    /** Above a [setting]'s page, by touch back out of it. */
    data class PageTitle(val setting: QuickSetting) : ItemLook
}

/** [inside] are the items of its [ItemKey.inside], in order. */
data class DashItem(val key: ItemKey, val look: ItemLook, val inside: List<DashItem> = emptyList(), val run: () -> Unit = {})

/** Settings' rows. [page]: its layer takes the rows' place. */
enum class QuickSetting(val title: Int, val icon: Int, val page: Boolean = false) {
    /** For a device with buttons. */
    MAPPING(R.string.mapping, UiR.drawable.ic_sl_remote, page = true),
    THEME(R.string.theme, UiR.drawable.ic_sl_brightness),
    SCALE(R.string.scale, UiR.drawable.ic_sl_text_size),
    DISCONNECT(R.string.disconnect, UiR.drawable.ic_sl_power),
}

/** The apps', on the device. */
enum class Theme(val title: Int) { LIGHT(R.string.theme_light), DARK(R.string.theme_dark), SYSTEM(R.string.theme_system) }

data class DashScale(val label: String, val canShrink: Boolean, val canGrow: Boolean)

/** The device's, as Settings shows them. */
data class DashSettings(val theme: Theme, val scale: DashScale)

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

    /** Supplied by the app; null before a display. */
    var settings by shared { mutableStateOf<DashSettings?>(null) }

    /** Supplied by the app: a step up or down in scale, and ending the session. */
    @Volatile var changeTheme: (Theme) -> Unit = {}
    @Volatile var stepScale: (Int) -> Unit = {}
    @Volatile var disconnect: () -> Unit = {}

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
