package io.github.cfraz89.slipstream

import android.app.Notification
import android.content.Context
import android.widget.RemoteViews

/** As many as fit a notification's height, with a last row for the rest. */
private const val KNOWN_ROWS = 5

/** [hint] under [title], in full once expanded. */
fun Notification.Builder.setHint(context: Context, title: CharSequence, hint: Hint?): Notification.Builder {
    setContentTitle(title)
    return when (hint) {
        is Hint.Known -> setContentText(hint.summary).setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomBigContentView(known(context, title, hint.devices))
        is Hint.Text -> setContentText(hint.text.substringBefore('\n')).setCustomBigContentView(null)
            .setStyle(hint.text.takeIf { '\n' in it }?.let { Notification.BigTextStyle().bigText(it) })
        null -> setContentText(null).setCustomBigContentView(null).setStyle(null)
    }
}

/** Android drops icons from a notification's text, so these are views. */
private fun known(context: Context, title: CharSequence, devices: List<HomeDevice>): RemoteViews {
    val list = RemoteViews(context.packageName, R.layout.known_devices)
    list.setTextViewText(R.id.title, title)
    val shown = if (devices.size > KNOWN_ROWS) devices.take(KNOWN_ROWS - 1) else devices
    for (device in shown) {
        val row = RemoteViews(context.packageName, if (device.enabled) R.layout.known_device else R.layout.known_device_disabled)
        row.setImageViewResource(R.id.icon, device.icon.res)
        row.setTextViewText(R.id.name, device.title)
        if (!device.enabled) row.setContentDescription(R.id.name, "${device.title}, Autoconnect off")
        list.addView(R.id.known_devices, row)
    }
    if (shown.size < devices.size) {
        val more = RemoteViews(context.packageName, R.layout.known_device)
        more.setTextViewText(R.id.name, "${devices.size - shown.size} more")
        list.addView(R.id.known_devices, more)
    }
    return list
}
