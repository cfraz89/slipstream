package io.github.cfraz89.slipstream

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.RemoteException
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.Surface
import io.github.cfraz89.slipstream.aa.AndroidAuto
import io.github.cfraz89.slipstream.launcher.HomeActivity
import io.github.cfraz89.slipstream.launcher.HomeBars
import io.github.cfraz89.slipstream.launcher.HomeDash

/** What the device shows, and its input: the shell server's display in Slipstream mode, else Android Auto. */
object DeviceDisplay {
    private const val TAG = "slipstream"
    private const val PHONE_REMOTE = "$APP_ID/$APP_ID.PhoneRemoteActivity"
    private const val LAUNCHER = "$APP_ID/$APP_ID.launcher.HomeActivity"

    /** Null without the shell server in Slipstream mode. */
    fun open(context: Context, width: Int, height: Int, density: Int, target: Surface): Runnable? {
        if (!SlipstreamMode.isOn(context)) {
            val close = AndroidAuto.open(context, width, height, target) { w, h -> ScreenStream.current?.crop(w, h) }
            showRemote(context)
            return Runnable {
                close.run()
                hideRemote()
            }
        }
        // Waits on a start under way from [ServerStarter.wifiAvailable].
        if (!Shell.available()) ServerStarter.start(context.applicationContext)
        val close = Shell.open(target, width, height, density, LAUNCHER)
        if (close == null) {
            Log.e(TAG, "No display: the shell server isn't running")
            return null
        }
        showRemote(context)
        return Runnable {
            hideRemote()
            close.run()
        }
    }

    /** Long enough for a mode change to bring the display back. */
    private const val REMOTE_LINGER_MS = 500L

    /** Brings the app's task forward as it was, keeping settings open over the remote. */
    private fun showRemote(context: Context) {
        val reopened = PhoneRemoteActivity.connected
        PhoneRemoteActivity.connected = true
        // The display reopening mid-session, e.g. on a mode or scale change from settings.
        if (reopened && PhoneRemoteActivity.open) return
        if (SystemClock.uptimeMillis() - hiddenAt < REMOTE_LINGER_MS) return
        if (Shell.available()) {
            Shell.launchOnPhone(PHONE_REMOTE)
        } else {
            // Background activity starts may be refused; the notification opens it then.
            try {
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Couldn't open the phone remote", e)
            }
        }
    }

    private var hiddenAt = Long.MIN_VALUE / 2

    private fun hideRemote() {
        hiddenAt = SystemClock.uptimeMillis()
        PhoneRemoteActivity.connected = false
        Handler(Looper.getMainLooper()).postDelayed(
            // The connection screen stays up, keeping the phone awake for the reconnect.
            { if (!PhoneRemoteActivity.connected) PhoneRemoteActivity.home() }, REMOTE_LINGER_MS,
        )
    }

    /** Into [relay], which this starts. Null without the shell server in Slipstream mode. */
    fun openPreview(context: Context, width: Int, height: Int, density: Int, relay: Relay): Runnable? {
        val target = relay.start()
        if (!SlipstreamMode.isOn(context)) return AndroidAuto.open(context, width, height, target, relay::crop)
        return Shell.openPreview(target, width, height, density, LAUNCHER)
    }

    fun touch(viewX: Int, viewY: Int, viewWidth: Int, viewHeight: Int) =
        Touch { action, pointer, panelX, panelY ->
            if (AndroidAuto.active) {
                return@Touch AndroidAuto.touch(action, pointer, panelX, panelY, viewX, viewY, viewWidth, viewHeight)
            }
            val display = Shell.active ?: return@Touch false
            BarWindow.touched(action, pointer, panelX - viewX, panelY - viewY)
            try {
                display.touch(action, pointer, panelX - viewX, panelY - viewY)
                true
            } catch (e: RemoteException) {
                Log.w(TAG, "Touch lost", e)
                false
            }
        }

    fun switchgear(context: Context, code: Int, down: Boolean) {
        if (AndroidAuto.active) AndroidAuto.key(context, code, down) else Switchgear.key(context, code, down)
    }

    fun remote(context: Context, code: Int, down: Boolean) {
        if (AndroidAuto.active) AndroidAuto.remote(code, down) else Switchgear.remote(context, code, down)
    }

    /** Home as a key would go to the phone's home on an undecorated display. */
    fun key(context: Context, code: Int, down: Boolean) {
        when (code) {
            KeyEvent.KEYCODE_HOME -> if (down) Dash.open(context)
            KeyEvent.KEYCODE_VOICE_ASSIST, KeyEvent.KEYCODE_ASSIST -> if (down) voice()
            else -> inject(code, down, 0)
        }
    }

    fun inject(code: Int, down: Boolean, meta: Int) {
        val display = Shell.active ?: return
        try {
            display.key(code, down, meta)
        } catch (e: RemoteException) {
            Log.w(TAG, "Key $code lost", e)
        }
    }

    fun voice() {
        val display = Shell.active ?: return
        try {
            display.voice()
        } catch (e: RemoteException) {
            Log.w(TAG, "Voice lost", e)
        }
    }

    fun key(context: Context, code: Int) {
        key(context, code, true)
        key(context, code, false)
    }

    /** From Android 14, apps take insets for bars the launcher draws over them. */
    val barsInDisplay = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /** The dash and bars over the display just opened, until the result is run. Off the main thread. */
    fun showHome(context: Context, layout: Navbar.Layout): Runnable {
        HomeDash.landscape = layout.display.run { width() > height() }
        val watch = Dash.watch(context)
        val bars = if (barsInDisplay) BarWindow.show(context, layout) else withoutBars(context, layout)
        return Runnable {
            bars?.run()
            watch.run()
        }
    }

    /** Apps fill the display, whose bars are drawn beside it. */
    private fun withoutBars(context: Context, layout: Navbar.Layout): Runnable? {
        Shell.setApps(null, ComponentName(context, HomeActivity::class.java))
        val dock = HomeBars.Dock(Navbar.side(context, layout), BarWindow.tint)
        val bars = HomeBars.Bars(Shell.displayId ?: return null, Rect(), emptyList(), dock, layout.display)
        val main = Handler(Looper.getMainLooper())
        main.post { HomeBars.current = bars }
        return Runnable { main.post { if (HomeBars.current === bars) HomeBars.current = null } }
    }

    /** [app] is a package or a component; as a launcher icon does, an open task comes to the front. */
    fun switchTo(context: Context, app: String) {
        val component = ComponentName.unflattenFromString(app)
            ?: context.packageManager.getLaunchIntentForPackage(app)?.component
        component?.let { Shell.bringOver(it) }
        HomeDash.close()
    }

    /** The wallpaper to the front, its activity started if it's gone. */
    fun launchHome() = Shell.launch(LAUNCHER)
}
