package io.github.cfraz89.slipstream.scenarios

import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.util.UUID
import java.util.regex.Pattern

/** The device as adb's shell user, and Slipstream on it. */
object Device {
    const val PKG = "io.github.cfraz89.slipstream"
    private const val PORT = 47231

    /** SetupIssue's texts while the server is down. */
    const val DEVELOPER_OPTIONS = "Developer options off"
    const val WIRELESS_DEBUGGING = "Wireless debugging off"
    const val NOT_PAIRED = "Not paired with wireless debugging"
    const val SERVER_STOPPED = "Slipstream's service not running"
    val SERVER_ISSUES = listOf(DEVELOPER_OPTIONS, WIRELESS_DEBUGGING, NOT_PAIRED, SERVER_STOPPED)
    const val PERMISSIONS = "Slipstream needs permissions"

    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    val ui: UiDevice by lazy { UiDevice.getInstance(instrumentation) }

    /** Pushed there by run.sh. */
    private val apk: String
        get() = InstrumentationRegistry.getArguments().getString("apk", "/data/local/tmp/slipstream.apk")

    /** [script] through sh as the shell user; its output. */
    fun sh(script: String): String {
        val (out, input) = instrumentation.uiAutomation.executeShellCommandRw("sh")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write("$script\n".toByteArray()) }
        return ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
    }

    fun ok(script: String) = sh("($script) >/dev/null 2>&1 && echo ok").trim() == "ok"

    fun waitFor(what: String, timeoutMs: Long = 20_000, check: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) throw AssertionError("Timed out waiting for $what")
            Thread.sleep(250)
        }
    }

    private var mark = ""

    /** Starts [logs] from here. */
    fun mark() {
        mark = "scenarios mark ${UUID.randomUUID()}"
        sh("log -t slipstream '$mark'")
    }

    /** The app's and the server's, both tagged slipstream. */
    fun logs(): String = sh("logcat -d -s slipstream").substringAfter(mark, "")

    fun awaitLog(text: String) = waitFor("\"$text\" in the log") { text in logs() }

    fun install() = assertTrue("installed $apk", "Success" in sh("pm install -r -t $apk 2>&1"))

    fun freshInstall() {
        sh("pm uninstall $PKG")
        install()
    }

    fun apkPath(): String = sh("pm path $PKG").lineSequence().first { it.startsWith("package:") }.removePrefix("package:")

    fun settings(developerOptions: Boolean, wirelessDebugging: Boolean) {
        sh("settings put global development_settings_enabled ${if (developerOptions) 1 else 0}")
        sh("settings put global adb_wifi_enabled ${if (wirelessDebugging) 1 else 0}")
        if (!wirelessDebugging) return
        // SystemUI turns it back off until the network's allowed.
        ui.wait(Until.findObject(By.res("android:id/alwaysUse")), 3_000)?.let { always ->
            if (!always.isChecked) always.click()
            ui.findObject(By.res("android:id/button1")).click()
        }
        waitFor("wireless debugging on", 5_000) { sh("settings get global adb_wifi_enabled").trim() == "1" }
    }

    fun granted(permission: String) = "$permission: granted=true" in sh("dumpsys package $PKG")

    fun listening() = ok("nc -z 127.0.0.1 $PORT")

    /** What the app does to fetch the server's binder. */
    fun knock() {
        listening()
    }

    fun awaitClosed() = waitFor("the server to close") { !listening() }

    fun stopServers() {
        sh("pkill -f 'slipstream-serve[r]'")
        awaitClosed()
    }

    /** As ServerStarter does, with ShellServer.command's command line. */
    fun startServer(token: String?) {
        val path = apkPath()
        sh(
            "CLASSPATH='$path' setsid /system/bin/app_process /system/bin --nice-name=slipstream-server " +
                "$PKG.ShellServer '$path' ${token?.let { "'$it'" }.orEmpty()} </dev/null >/dev/null 2>&1 &",
        )
        waitFor("the server to listen", 5_000) { listening() }
    }

    /** Replaces one of the app's SharedPreferences files, the app stopped so it rereads it. */
    private fun writePrefs(name: String, entry: String) {
        sh("am force-stop $PKG")
        val xml = "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    $entry\n</map>"
        sh("run-as $PKG sh -c 'mkdir -p shared_prefs && cat > shared_prefs/$name.xml' <<'EOF'\n$xml\nEOF")
    }

    /** As Server.token keeps it. */
    fun setToken(token: String) = writePrefs("server", "<string name=\"token\">$token</string>")

    /** As ServerStarter.setPaired keeps it. */
    fun setPaired() = writePrefs("adb", "<boolean name=\"paired\" value=\"true\" />")

    /** A server started with this install's token, connected. */
    fun connectedServer() {
        val token = UUID.randomUUID().toString()
        stopServers()
        setToken(token)
        mark()
        startServer(token)
        awaitLog("Server connected")
    }

    fun openApp() {
        sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; am start -W -n $PKG/.PhoneRemoteActivity")
    }

    /** Every text showing, for failure messages. */
    private fun screen() = ui.findObjects(By.text(Pattern.compile(".+"))).mapNotNull {
        try {
            it.text
        } catch (_: StaleObjectException) {
            null
        }
    }

    /** Whether [text] shows, read afresh: the cached tree can miss a changed text. */
    private fun shows(text: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) instrumentation.uiAutomation.clearCache()
        return ui.hasObject(By.textContains(text))
    }

    private fun await(timeoutMs: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (!check()) {
            if (SystemClock.uptimeMillis() > end) return false
            SystemClock.sleep(POLL_MS)
        }
        return true
    }

    fun awaitText(text: String, timeoutMs: Long = 20_000) =
        assertTrue("\"$text\" not on screen: ${screen()}", await(timeoutMs) { shows(text) })

    fun awaitGone(text: String, timeoutMs: Long = 20_000) =
        assertTrue("\"$text\" still on screen: ${screen()}", await(timeoutMs) { !shows(text) })

    fun assertNoText(text: String) = assertFalse("\"$text\" on screen: ${screen()}", shows(text))

    private const val POLL_MS = 500L

    /** [issue] shown, and none of the other server issues. */
    fun assertServerIssue(issue: String) {
        awaitText(issue)
        (SERVER_ISSUES - issue).forEach(::assertNoText)
    }
}
