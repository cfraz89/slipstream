package io.github.cfraz89.slipstream.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.SoundOutput
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.steppedScale
import io.github.cfraz89.slipstream.ui.R as UiR
import io.github.cfraz89.slipstream.updatedBy
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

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

    data class Setting(val setting: QuickSetting) : ItemLook
    data class ThemeChoice(val theme: Theme, val current: Boolean) : ItemLook
    data class ViewChoice(val view: AppsView, val current: Boolean) : ItemLook
    data class SoundChoice(val title: String, val icon: Int, val current: Boolean) : ItemLook
    data class Choice(val title: Int, val icon: Int, val destructive: Boolean) : ItemLook

    /** [HomeDash.settings]'s, moved by its [Step]s. */
    data object Scale : ItemLook
    data class Step(val larger: Boolean) : ItemLook

    /** Above a [setting]'s page, by touch back out of it. */
    data class PageTitle(val setting: QuickSetting) : ItemLook
}

/** Over the first of the items kept with a device or profile, named [of]. */
data class Heading(val title: Int, val of: String?)

/** [inside] are the items of its [ItemKey.inside], in order. */
data class DashItem(
    val key: ItemKey, val look: ItemLook, val inside: List<DashItem> = emptyList(), val heading: Heading? = null, val run: () -> Unit = {},
)

/** Settings' rows, each with a page; [views] is the section whose [AppsView] it is. */
enum class QuickSetting(val title: Int, val icon: Int, val views: Section? = null) {
    /** For a device with buttons. */
    MAPPING(R.string.mapping, UiR.drawable.ic_sl_remote),
    THEME(R.string.theme, UiR.drawable.ic_sl_brightness),
    SHORTCUTS_VIEW(R.string.shortcuts_view, UiR.drawable.ic_sl_shortcuts, Section.SHORTCUTS),
    APPS_VIEW(R.string.apps_view, UiR.drawable.ic_sl_apps, Section.ALL_APPS),
    SCALE(R.string.scale, UiR.drawable.ic_sl_text_size),
    SOUND(R.string.sound, UiR.drawable.ic_sl_music),
    DISCONNECT(R.string.disconnect, UiR.drawable.ic_sl_power),
}

/** How a section lays out its apps. */
enum class AppsView(val title: Int, val icon: Int) {
    LIST(R.string.view_list, UiR.drawable.ic_sl_rows),
    GRID(R.string.view_grid, UiR.drawable.ic_sl_apps),
}

/** The apps', on the device. */
enum class Theme(val title: Int) { LIGHT(R.string.theme_light), DARK(R.string.theme_dark), SYSTEM(R.string.theme_system) }

/** All in percent. */
data class DashScale(val percent: Int, val range: IntRange, val step: Int) {
    fun stepped(by: Int) = steppedScale(percent, by, range, step)
}

/** A device's [output], and its name and icon. */
data class DashSound(val output: SoundOutput, private val device: String, private val deviceIcon: Int) {
    fun title(output: SoundOutput) = when (output) {
        SoundOutput.DEVICE -> device
        SoundOutput.PHONE -> output.title
    }


    fun icon(output: SoundOutput) = when (output) {
        SoundOutput.DEVICE -> deviceIcon
        SoundOutput.PHONE -> UiR.drawable.ic_sl_phone
    }
}

/** As Settings shows them: [profile]'s [theme] and [views], and [device]'s [scale] and [sound], each by name. */
data class DashSettings(
    val theme: Theme, val scale: DashScale, val device: String?, val profile: String, val views: Map<Section, AppsView>, val sound: DashSound?,
)

/** On home, and over the apps that cover it. Also holds what the dash lists on any screen. */
object HomeDash : DashScreen(DashState.Open(), keyed = true) {
    /** Home, while it's up to draw it. */
    @Volatile internal var host: Any? = null
    val hosted get() = host != null

    private var homeInFront by shared { mutableStateOf(false) }

    /** Supplied by the app: an app is over home. */
    var underApp by shared { mutableStateOf(false) }

    override val covered get() = underApp && !homeInFront
    override val layered get() = pad?.current?.layered == true

    /** Told by home, which knows before the app does. */
    @Synchronized
    internal fun homeInFront(on: Boolean) = Snapshot.withMutableSnapshot {
        homeInFront = on
        when {
            on && !isOpen -> {
                open()
                openedByHome = state
            }
            // An app came up before home was told it was in front.
            !on && underApp && state === openedByHome -> close()
        }
    }

    private var openedByHome: DashState? = null

    /** Supplied by the app: the apps to list; the [DashApp.entry] they start on. */
    var apps by shared { mutableStateOf(emptyList<DashApp>()) }
    var previous by shared { mutableStateOf<String?>(null) }

    /** Supplied by the app: the device's buttons, null with none. */
    var pad by shared { mutableStateOf<DashPad?>(null) }

    /** Supplied by the app, to open an [DashApp.entry] and to change to an [DashMode.id]. */
    @Volatile var launch: (String) -> Unit = {}
    @Volatile var changeMode: (String) -> Unit = {}

    /** Supplied by the app: something was chosen with the device's buttons. */
    @Volatile var chosen: () -> Unit = {}

    /** Supplied by the app; null before a display. */
    var settings by shared { mutableStateOf<DashSettings?>(null) }

    /** Supplied by the app: the scale in percent, given the current one; and ending the session. */
    @Volatile var changeTheme: (Theme) -> Unit = {}
    @Volatile var changeView: (Section, AppsView) -> Unit = { _, _ -> }
    @Volatile var changeSound: (SoundOutput) -> Unit = {}
    @Volatile var changeScale:((DashScale) -> Int) -> Unit = {}
    @Volatile var disconnect: () -> Unit = {}

    internal fun view(section: Section) = settings?.views?.get(section) ?: AppsView.LIST

    /** Supplied by the app: how an [DashApp.entry] last looked, null where there's no telling. Blocks. */
    @Volatile var snapshot: (String) -> Bitmap? = { null }

    /** The mode just changed to, shown for a moment. */
    var mode by shared { mutableStateOf<DashMode?>(null) }

    /** Ends [shown]'s moment, unless another [mode] has replaced it. */
    internal suspend fun expire(shown: DashMode) {
        delay(MODE_MS)
        if (mode === shown) mode = null
    }

    private const val MODE_MS = 1_800L

    /** Supplied by home. */
    @Volatile internal var openNotification: (Note) -> Unit = {}

    internal var allApps by shared { mutableStateOf<Loadable<List<AppEntry>>>(Loadable.Loading) }
        private set

    internal fun loadApps(context: Context) {
        val app = context.applicationContext
        thread(name = "slipstream-apps") { allApps = allApps.updatedBy(Loadable.of { AppRepository.launchableApps(app) }) }
    }
}
