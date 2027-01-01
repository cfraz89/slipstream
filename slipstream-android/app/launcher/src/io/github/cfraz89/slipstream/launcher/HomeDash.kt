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
import io.github.cfraz89.slipstream.Wording
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.steppedScale
import io.github.cfraz89.slipstream.ui.R as UiR
import io.github.cfraz89.slipstream.updatedBy
import io.github.cfraz89.slipstream.wording
import kotlin.concurrent.thread
import kotlinx.coroutines.delay

/** An app as the taskbar names it: a component or a package. */
data class DashApp(val entry: String, val label: String, val icon: Drawable?, val current: Boolean = false) {
    val app get() = entry.substringBefore('/')
}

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
    data class SoundChoice(val title: Wording, val icon: Int, val current: Boolean) : ItemLook
    data class Choice(val title: Int, val icon: Int, val destructive: Boolean) : ItemLook

    /** [HomeDash.scale], moved by its [Step]s. */
    data object Scale : ItemLook
    data class Step(val larger: Boolean) : ItemLook
}

/** [setting]'s page, or a section's [items] where it's null. */
internal data class DashPage(val setting: QuickSetting?, val items: List<DashItem>)

/** Over the first of its items. */
data class Heading(val title: Wording, val icon: Drawable? = null)

/** [inside] are the items of its [ItemKey.inside], in order. */
data class DashItem(
    val key: ItemKey, val look: ItemLook, val inside: List<DashItem> = emptyList(), val heading: Heading? = null, val run: () -> Unit = {},
)

/** Settings' rows, each with a page. [ofApp]: [HomeDash.front]'s, there only with one. */
enum class QuickSetting(val title: Int, val icon: Int, val ofApp: Boolean = false) {
    /** For a device with buttons. */
    MAPPING(R.string.switchgear, UiR.drawable.ic_sl_remote, ofApp = true),
    SCALE(R.string.scale, UiR.drawable.ic_sl_text_size, ofApp = true),
    THEME(R.string.theme, UiR.drawable.ic_sl_brightness),
    SOUND(R.string.sound, UiR.drawable.ic_sl_music),
    DISCONNECT(R.string.disconnect, UiR.drawable.ic_sl_power),
}

/** The apps', on the device. */
enum class Theme(val title: Int) { LIGHT(R.string.theme_light), DARK(R.string.theme_dark), SYSTEM(R.string.theme_system) }

/** An app's, or the [default] it takes, all in percent. */
data class DashScale(val percent: Int, val default: Int, val range: IntRange, val step: Int) {
    fun stepped(by: Int) = steppedScale(percent, by, range, step)
}

/** A device's [default], and the [apps] with another, by package. */
data class DashScales(private val default: Int, private val apps: Map<String, Int>, private val range: IntRange, private val step: Int) {
    fun of(app: String) = DashScale(apps[app] ?: default, default, range, step)
}

/** A device's [output], and its name and icon. */
data class DashSound(val output: SoundOutput, private val device: String, private val deviceIcon: Int) {
    fun title(output: SoundOutput) = when (output) {
        SoundOutput.DEVICE -> Wording.Plain(device)
        SoundOutput.PHONE -> wording(output.title)
    }


    fun icon(output: SoundOutput) = when (output) {
        SoundOutput.DEVICE -> deviceIcon
        SoundOutput.PHONE -> UiR.drawable.ic_sl_phone
    }
}

/** As Settings shows them: the profile's [theme], and the device's [scales] and [sound]. */
data class DashSettings(val theme: Theme, val scales: DashScales, val sound: DashSound?)

/** On home, and over the apps that cover it. Also holds what the dash lists on any screen. */
object HomeDash : DashScreen(DashState.Open(), keyed = true) {
    /** Home, while it's up to draw it. */
    @Volatile internal var host: Any? = null
    val hosted get() = host != null

    private var homeInFront by shared { mutableStateOf(false) }

    /** Supplied by the app: an app is over home. */
    var underApp by shared { mutableStateOf(false) }

    /** Supplied by the app: the app in front hides the system bars, and stops at the grip. */
    var immersive by shared { mutableStateOf(false) }

    /** Supplied by the app: the display is wider than it's tall. */
    var landscape by shared { mutableStateOf(false) }

    override val covered get() = underApp && !homeInFront
    override val layered get() = pad?.layered == true
    override val startsOnMenu get() = layered && !landscape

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

    /** The app in front on the device, null on home. */
    val front get() = apps.firstOrNull { it.current }

    /** Supplied by the app: the device's buttons, null with none. */
    var pad by shared { mutableStateOf<DashPad?>(null) }

    /** Last worked by touch, not the device's buttons. */
    var byTouch by shared { mutableStateOf(false) }

    /** Supplied by the app, to open an [DashApp.entry] and to change the [front] app to an [DashMode.id]. */
    @Volatile var launch: (String) -> Unit = {}
    @Volatile var changeMode: (String) -> Unit = {}

    /** Supplied by the app: something was chosen with the device's buttons. */
    @Volatile var chosen: () -> Unit = {}

    /** Supplied by the app; null before a display. */
    var settings by shared { mutableStateOf<DashSettings?>(null) }

    /** The [front] app's, null without one. */
    val scale get() = front?.let { settings?.scales?.of(it.app) }

    /** Supplied by the app: the [front] app's scale in percent, given the current one; and ending the session. */
    @Volatile var changeTheme: (Theme) -> Unit = {}
    @Volatile var changeSound: (SoundOutput) -> Unit = {}
    @Volatile var changeScale:((DashScale) -> Int) -> Unit = {}
    @Volatile var disconnect: () -> Unit = {}

    /** Supplied by the app: how an [DashApp.entry] last looked, null where there's no telling. Blocks. */
    @Volatile var snapshot: (String) -> Bitmap? = { null }

    /** The mode just changed to, shown for a moment. */
    var named by shared { mutableStateOf<NamedMode?>(null) }

    /** Ends [shown]'s moment, unless another has replaced it. */
    internal suspend fun expire(shown: NamedMode) {
        delay(MODE_MS)
        if (named === shown) named = null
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
