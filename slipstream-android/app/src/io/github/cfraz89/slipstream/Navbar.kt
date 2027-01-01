package io.github.cfraz89.slipstream

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.BatteryManager
import android.telephony.ServiceState
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.toArgb
import io.github.cfraz89.slipstream.launcher.Side
import io.github.cfraz89.slipstream.launcher.Weather
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt

/** Back and home, the taskbar, signal, battery and temperature, on the navbar and status bar: their layout, settings and status. */
object Navbar {
    private const val TAG = "SlipstreamBar"
    const val KEYCODE_BACK = 4
    /** In the display's dp, so it scales with what it sits under; with [PADDING_DP], 52dp for gloves. */
    private const val HEIGHT_DP = 48
    private const val PADDING_DP = 2
    /** Percent. */
    const val KEY_SIZE = "system_bar_size"
    private const val KEY_EDGE = "navbar_edge"

    enum class Edge(@StringRes val title: Int) {
        /** [BOTTOM] of a portrait display, [LEFT] of a landscape one. */
        AUTO(R.string.auto),
        BOTTOM(R.string.bottom),
        LEFT(R.string.left),
        RIGHT(R.string.right),
        TOP(R.string.top),
        ;

        val pref get() = name.lowercase()
    }

    fun edge(context: Context): Edge {
        val pref = Profiles.setting(context, KEY_EDGE, "")
        return Edge.entries.firstOrNull { it.pref == pref } ?: Edge.BOTTOM
    }

    fun setEdge(context: Context, edge: Edge) {
        Profiles.prefs(context).edit().putString(KEY_EDGE, edge.pref).commit()
    }

    /**
     * [NAVBAR] docks along an [Edge]; [STATUS], the slim one, spans the top. [height] in the display's
     * dp, at least [least] px.
     */
    enum class Kind(@StringRes val title: Int, val height: Int, val least: Int, val keyOn: String, val keySize: String) {
        NAVBAR(R.string.navbar, HEIGHT_DP + 2 * PADDING_DP, 32, "system_bar", KEY_SIZE),
        STATUS(R.string.status_bar,28, 12, "status_bar", "status_bar_size"),
    }

    /**
     * [rect] in panel pixels; contents run from its top when [vertical], else from its left.
     * [padding] is across it, either side of the contents.
     */
    data class Bar(val rect: Rect, val vertical: Boolean, val padding: Int, val kind: Kind = Kind.NAVBAR) {
        val thickness get() = if (vertical) rect.width() else rect.height()
        val length get() = if (vertical) rect.height() else rect.width()
    }

    /** A view split between apps and the bars, null when hidden; [display] is [apps] unless [DeviceDisplay.barsInDisplay]. */
    data class Layout(val display: Rect, val bar: Bar?, val status: Bar?, val apps: Rect) {
        val bars get() = listOfNotNull(bar, status)
    }

    /** [scale] as for [ScreenStream.density]. */
    fun layout(context: Context, view: Rect, address: String? = DevicePrefs.current(context), scale: Int? = null): Layout {
        val apps = Rect(view)
        val padding = padding(context, address, scale)
        val top = thickness(context, Kind.STATUS, address, scale)
        apps.top += top
        val status = if (top == 0) null else {
            Bar(Rect(view.left, view.top, view.right, apps.top), vertical = false, padding, Kind.STATUS)
        }
        val thickness = thickness(context, Kind.NAVBAR, address, scale)
        val margin = dockMargin(context, address, scale)
        val strip = thickness + 2 * margin
        val bar = if (thickness == 0) null else {
            val edge = placed(edge(context), view.width(), view.height())
            val dock = Rect(apps)
            when (edge) {
                Edge.TOP -> { apps.top += strip; dock.bottom = apps.top }
                Edge.LEFT -> { apps.left += strip; dock.right = apps.left }
                Edge.RIGHT -> { apps.right -= strip; dock.left = apps.right }
                else -> { apps.bottom -= strip; dock.top = apps.bottom }
            }
            dock.inset(margin, margin)
            Bar(dock, edge == Edge.LEFT || edge == Edge.RIGHT, padding)
        }
        return Layout(if (DeviceDisplay.barsInDisplay) Rect(view) else Rect(apps), bar, status, apps)
    }

    /** A module on a bar; [TASKBAR] and [SPACER] take the room the others leave. */
    enum class Part(val pref: String, @StringRes val title: Int) {
        BUTTONS("system_bar_buttons", R.string.module_buttons),
        TASKBAR("taskbar", R.string.module_taskbar),
        /** The switchgear's mode, for a device with a choice of them. */
        MODE("navbar_mode", R.string.module_mode),
        SIGNAL("system_bar_signal", R.string.module_signal),
        BATTERY("system_bar_battery", R.string.module_battery),
        TEMPERATURE("system_bar_temperature", R.string.module_temperature),
        CLOCK("navbar_clock", R.string.module_clock),
        SPACER("navbar_spacer", R.string.module_spacer),
        ;

        val flexible get() = this == TASKBAR || this == SPACER

        /** Spaced from its status neighbours and the bar's ends. */
        val status get() = !flexible && this != BUTTONS && this != MODE

        /** Seeds the default order while none is saved. */
        fun shown(context: Context) = Profiles.setting(context, pref, "true").toBoolean()
    }

    private const val KEY_MODULES = "bar_modules"

    fun modules(context: Context): BarModules {
        val saved = Profiles.prefs(context).getString(KEY_MODULES, null)
        val held = if (saved == null) {
            BarModules.DEFAULT.mapValues { (_, modules) -> modules.filter { it.shown(context) } }
        } else {
            BarModules.parse(saved)
        }
        return BarModules(
            held,
            Kind.entries.filter { Profiles.setting(context, it.keyOn, "true").toBoolean() }.toSet(),
        )
    }

    fun setModules(context: Context, modules: BarModules) {
        Profiles.prefs(context).edit().apply {
            putString(KEY_MODULES, modules.format())
            Kind.entries.forEach { putString(it.keyOn, (it in modules.on).toString()) }
        }.commit()
    }

    /** Across the grip an immersive app leaves of the bar. */
    private const val GRIP_DP = 20

    /** Along [bar]'s edge of [view], [GRIP_DP] deep; in [view]'s coordinates. */
    fun grip(context: Context, bar: Bar, view: Rect): Rect {
        val depth = (GRIP_DP * ScreenStream.density(context, DevicePrefs.current(context), null) / 160f).roundToInt()
        val r = bar.rect
        return Rect(view).apply {
            when {
                bar.vertical && r.centerX() < view.centerX() -> right = left + depth
                bar.vertical -> left = right - depth
                r.centerY() < view.centerY() -> bottom = top + depth
                else -> top = bottom - depth
            }
        }
    }

    /** What [grip] leaves of [view]. */
    fun beside(view: Rect, grip: Rect?) = Rect(view).apply {
        when {
            grip == null -> {}
            grip.height() == view.height() && grip.left == view.left -> left = grip.right
            grip.height() == view.height() -> right = grip.left
            grip.top == view.top -> top = grip.bottom
            else -> bottom = grip.top
        }
    }

    /** Percent. */
    val SIZES = 50..300
    const val SIZE_STEP = 25

    fun size(context: Context, kind: Kind): Int =
        (Profiles.setting(context, kind.keySize, "100").toIntOrNull() ?: 100).coerceIn(SIZES.first, SIZES.last)

    fun setSize(context: Context, kind: Kind, size: Int) {
        Profiles.prefs(context).edit().putString(kind.keySize, size.coerceIn(SIZES.first, SIZES.last).toString()).apply()
    }

    /** Panel pixels, [padding] included; 0 when hidden. */
    private fun thickness(context: Context, kind: Kind, address: String?, scale: Int?): Int {
        if (!SlipstreamMode.isOn(context) || modules(context).shown(kind).isEmpty()) return 0
        return thicknessAt(context, kind, size(context, kind), address, scale)
    }

    /** At [size] percent, in panel pixels. */
    fun thicknessAt(
        context: Context, kind: Kind, size: Int, address: String? = DevicePrefs.current(context), scale: Int? = null,
    ): Int {
        val padding = 2 * padding(context, address, scale)
        val content = (kind.height - 2 * PADDING_DP) * ScreenStream.density(context, address, scale) / 160f * size / 100
        return maxOf(kind.least, content.roundToInt() + padding)
    }

    /** [edge] on a [width] by [height] screen, [Edge.AUTO] resolved. */
    fun placed(edge: Edge, width: Int, height: Int): Edge =
        edge.takeUnless { it == Edge.AUTO } ?: if (height > width) Edge.BOTTOM else Edge.LEFT

    /** The dash's menus go along the navbar's edge, or where [Edge.AUTO] would put it if it's off. */
    fun side(context: Context, layout: Layout): Side =
        when (placed(if (layout.bar == null) Edge.AUTO else edge(context), layout.display.width(), layout.display.height())) {
            Edge.LEFT -> Side.LEFT
            Edge.TOP -> Side.TOP
            Edge.RIGHT -> Side.RIGHT
            Edge.BOTTOM, Edge.AUTO -> Side.BOTTOM
        }

    /** Above and below the contents, in panel pixels. */
    fun padding(context: Context, address: String? = DevicePrefs.current(context), scale: Int? = null): Int =
        (PADDING_DP * ScreenStream.density(context, address, scale) / 160f).roundToInt()

    /** Around the navbar, which floats as a dock. */
    private const val DOCK_MARGIN_DP = 6

    fun dockMargin(context: Context, address: String? = DevicePrefs.current(context), scale: Int? = null): Int =
        (DOCK_MARGIN_DP * ScreenStream.density(context, address, scale) / 160f).roundToInt()

    /** [bar] with its margin, as [layout] took it off the view. */
    fun strip(context: Context, bar: Bar) = Rect(bar.rect).apply {
        if (bar.kind == Kind.NAVBAR) dockMargin(context).let { inset(-it, -it) }
    }

    private const val SCREEN_CORNER_DP = 16

    /** Of the screen's top corners, which the status bar rounds. */
    fun screenCorner(context: Context): Float = SCREEN_CORNER_DP * ScreenStream.density(context) / 160f

    /** A dock's corner radius for its [thickness]. */
    fun corner(thickness: Int) = thickness * 0.3f

    fun contentHeight(barHeight: Int, padding: Int) = maxOf(1, barHeight - 2 * padding)

    /** [signal] is 0-4, null without service. */
    data class Status(
        val battery: Int?,
        val charging: Boolean,
        val temperature: String?,
        val signal: Int? = null,
        val network: String? = null,
    )

    /** Cached so drawing doesn't wait on the network. */
    private var temperature by shared { mutableStateOf<Loadable<String>>(Loadable.Loading) }

    /** At first and at each change. */
    fun statuses(context: Context): Flow<Status> =
        combine(battery(context.applicationContext), cell(context), snapshotFlow { temperature }) { battery, cell, temperature ->
            Status(battery.level, battery.charging, temperature.getOrNull(), cell.signal, cell.network)
        }.distinctUntilChanged()

    private data class Battery(val level: Int?, val charging: Boolean)

    private fun battery(context: Context) = callbackFlow {
        fun send(intent: Intent?) {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val charging = (intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
            trySend(Battery(if (level < 0) null else level * 100 / scale, charging))
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = send(intent)
        }
        send(context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
        awaitClose { context.unregisterReceiver(receiver) }
    }.conflate()

    private data class Cell(val signal: Int?, val network: String?)

    private fun cell(context: Context) = callbackFlow {
        val phone = context.getSystemService(TelephonyManager::class.java)
        var signal = phone?.signalStrength?.level
        // NSA 5G, which reports as LTE.
        var nrOverride = false
        fun send() {
            trySend(Cell(signal, network(phone, nrOverride)))
        }
        // One each, as each needs its permission.
        val callbacks = listOf(
            object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
                override fun onSignalStrengthsChanged(strength: SignalStrength) {
                    signal = strength.level
                    send()
                }
            },
            object : TelephonyCallback(), TelephonyCallback.DisplayInfoListener {
                override fun onDisplayInfoChanged(info: TelephonyDisplayInfo) {
                    nrOverride = info.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_NSA ||
                        info.overrideNetworkType == TelephonyDisplayInfo.OVERRIDE_NETWORK_TYPE_NR_ADVANCED
                    send()
                }
            },
            object : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
                override fun onServiceStateChanged(state: ServiceState) = send()
            },
        )
        send()
        for (callback in callbacks) {
            try {
                phone?.registerTelephonyCallback(context.mainExecutor, callback)
            } catch (e: SecurityException) {
                Log.w(TAG, "Not told of the phone's network: ${e.message}")
            }
        }
        awaitClose { callbacks.forEach { phone?.unregisterTelephonyCallback(it) } }
    }.conflate()

    /** Data network type, else voice. */
    private fun network(phone: TelephonyManager?, nrOverride: Boolean): String? {
        val type = try {
            if (phone == null) return null
            phone.dataNetworkType.takeIf { it != TelephonyManager.NETWORK_TYPE_UNKNOWN } ?: phone.voiceNetworkType
        } catch (_: SecurityException) {
            null
        }
        return when (type) {
            TelephonyManager.NETWORK_TYPE_NR -> "5G"
            TelephonyManager.NETWORK_TYPE_LTE, TelephonyManager.NETWORK_TYPE_IWLAN -> if (nrOverride) "5G" else "4G"
            TelephonyManager.NETWORK_TYPE_HSPAP -> "H+"
            TelephonyManager.NETWORK_TYPE_HSPA, TelephonyManager.NETWORK_TYPE_HSDPA,
            TelephonyManager.NETWORK_TYPE_HSUPA -> "H"
            TelephonyManager.NETWORK_TYPE_UMTS, TelephonyManager.NETWORK_TYPE_TD_SCDMA,
            TelephonyManager.NETWORK_TYPE_EVDO_0, TelephonyManager.NETWORK_TYPE_EVDO_A,
            TelephonyManager.NETWORK_TYPE_EVDO_B, TelephonyManager.NETWORK_TYPE_EHRPD -> "3G"
            TelephonyManager.NETWORK_TYPE_EDGE -> "E"
            TelephonyManager.NETWORK_TYPE_GPRS, TelephonyManager.NETWORK_TYPE_CDMA,
            TelephonyManager.NETWORK_TYPE_1xRTT, TelephonyManager.NETWORK_TYPE_GSM -> "G"
            else -> null
        }
    }

    /** Blocks. */
    fun refreshTemperature(context: Context) {
        temperature = temperature.updatedBy(Weather.now(context).map { "${it.temperature}${it.unit}" })
    }

    fun signalWidth(height: Int) = 4 * height * 0.075f + 3 * height * 0.045f

    fun batteryWidth(height: Int): Float {
        val bodyHeight = height * 0.32f
        return bodyHeight * 1.9f + bodyHeight * 0.14f + height * 0.04f / 2
    }

    /** Returns its width. */
    fun drawSignal(canvas: Canvas, right: Float, y: Float, height: Int, level: Int?, color: Int): Float {
        val barsHeight = height * 0.38f
        val barWidth = height * 0.075f
        val space = height * 0.045f
        val bottom = y + barsHeight / 2
        val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val dim = Paint(lit).apply { alpha = 0x50 }
        val width = 4 * barWidth + 3 * space
        val left = right - width
        val corner = barWidth * 0.3f
        for (i in 0 until 4) {
            val x = left + i * (barWidth + space)
            val top = bottom - barsHeight * (i + 1) / 4
            canvas.drawRoundRect(x, top, x + barWidth, bottom, corner, corner, if (level != null && i < level) lit else dim)
        }
        return width
    }

    /** Returns its width. */
    fun drawBattery(canvas: Canvas, right: Float, y: Float, height: Int, status: Status, colors: BarColors): Float {
        val color = colors.foreground.toArgb()
        val bodyHeight = height * 0.32f
        val bodyWidth = bodyHeight * 1.9f
        val nub = bodyHeight * 0.14f
        val stroke = height * 0.04f
        val body = RectF(right - nub - bodyWidth, y - bodyHeight / 2, right - nub, y + bodyHeight / 2)
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val corner = bodyHeight * 0.2f
        canvas.drawRoundRect(body, corner, corner, outline)
        canvas.drawRect(right - nub, y - bodyHeight * 0.22f, right, y + bodyHeight * 0.22f, solid)
        val inset = stroke * 1.5f
        val level = (status.battery ?: 0).coerceIn(0, 100) / 100f
        val fill = RectF(body.left + inset, body.top + inset, body.left + inset + (body.width() - 2 * inset) * level, body.bottom - inset)
        if (fill.width() > 0) canvas.drawRect(fill, solid)
        if (status.charging) {
            // Cut out of the fill, then outlined.
            val cx = body.centerX()
            val h = bodyHeight * 1.1f
            val bolt = Path().apply {
                moveTo(cx + h * 0.12f, y - h / 2)
                lineTo(cx - h * 0.22f, y + h * 0.06f)
                lineTo(cx - h * 0.02f, y + h * 0.06f)
                lineTo(cx - h * 0.12f, y + h / 2)
                lineTo(cx + h * 0.22f, y - h * 0.06f)
                lineTo(cx + h * 0.02f, y - h * 0.06f)
                close()
            }
            canvas.drawPath(bolt, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = colors.background.toArgb() })
            canvas.drawPath(bolt, Paint(outline).apply { strokeWidth = stroke * 0.8f })
        }
        return right - body.left + stroke / 2
    }
}
