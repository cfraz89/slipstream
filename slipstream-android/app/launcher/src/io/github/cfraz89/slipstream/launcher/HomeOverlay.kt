package io.github.cfraz89.slipstream.launcher

import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.Loadable
import io.github.cfraz89.slipstream.PadPlace
import io.github.cfraz89.slipstream.shared
import io.github.cfraz89.slipstream.ui.R as UiR

/** An app as the taskbar names it: a component or a package. */
data class OverlayApp(val entry: String, val label: String, val icon: Drawable?, val current: Boolean = false)

sealed interface OverlayIcon {
    data class Glyph(val res: Int) : OverlayIcon
    data class Picture(val drawable: Drawable?) : OverlayIcon
}

/** A row beside a section. [current]: the app behind the overlay. */
data class OverlayItem(
    val key: ItemKey,
    val title: String,
    val icon: OverlayIcon,
    val text: String = "",
    val current: Boolean = false,
    val run: () -> Unit,
)

/** The switchgear mode just changed to, at [index] of [modes]; [does] by place. */
class ModeNote(val name: String, val does: Map<PadPlace, String>, val modes: List<String>, val index: Int)

/** The overlay over whatever's on the device: what it shows, and acting on its keys and touches from any thread. */
object HomeOverlay {
    /** Enough apps for [Section.ALL_APPS] to go by letter first. */
    private const val LETTERS_FROM = 13

    private val main = Handler(Looper.getMainLooper())

    var state by shared { mutableStateOf<OverlayState>(OverlayState.Open()) }
    val isOpen get() = state is OverlayState.Open
    val place get() = (state as? OverlayState.Open)?.place

    /** Home, while it's up to draw it. */
    @Volatile internal var host: Any? = null
    val hosted get() = host != null

    /** Supplied by the app: [covered] with an app behind; the apps to list; where the middle goes. */
    var covered by shared { mutableStateOf(false) }
    var apps by shared { mutableStateOf(emptyList<OverlayApp>()) }
    var previous by shared { mutableStateOf<OverlayApp?>(null) }

    /** Supplied by the app, to open an [OverlayApp.entry] and the assistant. */
    @Volatile var launch: (String) -> Unit = {}
    @Volatile var assistant: () -> Unit = {}

    /** Shown for a moment. */
    var mode by shared { mutableStateOf<ModeNote?>(null) }

    var guidePad by shared { mutableStateOf(GuidePad(emptySet(), switches = false, opener = null)) }
    var guideStep by shared { mutableStateOf<GuideStep?>(null) }

    /** Supplied by the app: keeps the step, null once done. */
    @Volatile var saveGuide: (GuideStep?) -> Unit = {}

    /** Supplied by home. */
    internal var nowPlaying by shared { mutableStateOf<NowPlaying?>(null) }
    internal var mediaApps by shared { mutableStateOf(emptyList<AppEntry>()) }
    internal var allApps by shared { mutableStateOf<Loadable<List<AppEntry>>>(Loadable.Loading) }
    internal var openNotification: (Notifications.Item) -> Unit = {}
    internal var strings: (Int) -> String = { "" }

    @Synchronized
    fun open() {
        if (isOpen) return
        state = OverlayState.Open()
        if (covered) guide(GuideEvent.Reopened)
    }

    @Synchronized
    fun close() {
        if (isOpen) state = OverlayState.Closed(SystemClock.uptimeMillis())
    }

    @Synchronized
    fun press(key: OverlayKey) {
        val open = state as? OverlayState.Open ?: return
        val out = OverlayNavigation.press(open, key, keys(), covered, SystemClock.uptimeMillis())
        state = out.state
        guide(GuideEvent.Pressed(key))
        when (val effect = out.effect) {
            is OverlayEffect.Choose -> items(effect.section).firstOrNull { it.key.name == effect.key }?.let { main.post(it.run) }
            OverlayEffect.Assistant -> main.post { assistant() }
            OverlayEffect.PreviousApp -> previous?.let { app -> main.post { launch(app.entry) } }
            null -> {}
        }
    }

    internal fun touch(section: Section) {
        guide(GuideEvent.Touched)
        state = OverlayState.Open(Place.OnSection(section))
        if (section == Section.ASSISTANT) press(OverlayKey.IN)
    }

    internal fun touch(section: Section, item: OverlayItem) {
        if (item.key.closes) close() else state = OverlayState.Open(Place.OnItem(section, item.key.name, 0))
        item.run()
    }

    @Synchronized
    fun guide(event: GuideEvent) {
        val step = guideStep ?: return
        val next = Guide.after(step, event, guidePad.steps)
        if (next == step) return
        guideStep = next
        saveGuide(next)
    }

    internal fun skipGuide() {
        guideStep = null
        saveGuide(null)
    }

    private fun keys() = OverlayKeys(
        Section.entries.associateWith { section -> items(section).map { it.key } },
        letters(),
        previousApp = previous != null,
    )

    /** Keys of [Section.ALL_APPS]' items by initial. */
    internal fun letters(): List<Pair<String, List<String>>> {
        val apps = allApps.getOrNull().orEmpty()
        if (apps.size < LETTERS_FROM) return emptyList()
        return apps.groupBy { initial(it.label) }.map { (letter, group) -> letter to group.map { it.component.flattenToString() } }
    }

    private fun initial(label: String) = label.firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() }?.toString() ?: "#"

    internal fun items(section: Section): List<OverlayItem> = when (section) {
        Section.APPS -> apps.map { app ->
            OverlayItem(ItemKey(app.entry), app.label, OverlayIcon.Picture(app.icon), current = app.current) {
                if (!app.current) launch(app.entry)
            }
        }
        Section.MEDIA -> media()
        Section.NOTIFICATIONS -> notifications()
        Section.ASSISTANT -> emptyList()
        Section.ALL_APPS -> allApps.getOrNull().orEmpty().map(::appItem)
    }

    private fun appItem(app: AppEntry): OverlayItem {
        val entry = app.component.flattenToString()
        return OverlayItem(ItemKey(entry), app.label, OverlayIcon.Picture(app.icon)) { launch(entry) }
    }

    private fun media(): List<OverlayItem> {
        val player = nowPlaying
        val track = player?.track
        val controls = if (player == null || track == null) {
            emptyList()
        } else {
            listOf(
                OverlayItem(
                    ItemKey(":toggle", closes = false), track.title,
                    OverlayIcon.Glyph(if (track.playing) UiR.drawable.ic_sl_pause else UiR.drawable.ic_sl_play), track.artist,
                ) { player.toggle() },
                OverlayItem(ItemKey(":next", closes = false), strings(R.string.playing_next), OverlayIcon.Glyph(R.drawable.ic_skip_next)) { player.next() },
                OverlayItem(ItemKey(":previous", closes = false), strings(R.string.playing_previous), OverlayIcon.Glyph(R.drawable.ic_skip_previous)) { player.previous() },
            )
        }
        // The app playing leads.
        return controls + mediaApps.sortedByDescending { it.component.packageName == track?.app }.map(::appItem)
    }

    private fun notifications(): List<OverlayItem> {
        val items = Notifications.items
        if (items.isEmpty()) return emptyList()
        return items.map { item ->
            OverlayItem(ItemKey(item.key), item.title, OverlayIcon.Picture(item.icon), item.text) { openNotification(item) }
        } + OverlayItem(ItemKey(":clear", closes = false), strings(R.string.clear_all), OverlayIcon.Glyph(UiR.drawable.ic_sl_close)) {
            items.forEach(Notifications::dismiss)
        }
    }
}
