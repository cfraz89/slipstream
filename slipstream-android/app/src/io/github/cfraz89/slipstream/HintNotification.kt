package io.github.cfraz89.slipstream

import android.app.Notification
import android.content.Context
import android.view.View
import android.widget.RemoteViews

/** As many as fit a notification's height, with a last row for the rest. */
private const val KNOWN_ROWS = 5

/** [hint] under [title], in full once expanded. */
fun Notification.Builder.setHint(context: Context, title: CharSequence, hint: Hint?): Notification.Builder {
    setContentTitle(title)
    return when (hint) {
        is Hint.Known -> setContentText(hint.summary.text(context)).setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomBigContentView(known(context, title, hint.devices))
        is Hint.Text -> hint.text.text(context).let { text ->
            setContentText(text.substringBefore('\n')).setCustomBigContentView(null)
                .setStyle(text.takeIf { '\n' in it }?.let { Notification.BigTextStyle().bigText(it) })
        }
        null -> setContentText(null).setCustomBigContentView(null).setStyle(null)
    }
}

/** Each connects on a tap. */
private fun known(context: Context, title: CharSequence, devices: List<HomeDevice>): RemoteViews {
    val list = RemoteViews(context.packageName, R.layout.known_devices)
    list.setTextViewText(R.id.title, title)
    val shown = if (devices.size > KNOWN_ROWS) devices.take(KNOWN_ROWS - 1) else devices
    for (device in shown) {
        val row = RemoteViews(context.packageName, R.layout.known_device)
        row.setImageViewResource(R.id.icon, device.icon.res)
        row.setTextViewText(R.id.name, device.title)
        row.setViewVisibility(R.id.autoconnect, if (device.enabled) View.VISIBLE else View.GONE)
        row.setOnClickPendingIntent(R.id.known_device, SlipstreamService.connect(context, device.address))
        list.addView(R.id.known_devices, row)
    }
    if (shown.size < devices.size) {
        val more = RemoteViews(context.packageName, R.layout.known_device)
        more.setTextViewText(R.id.name, context.getString(R.string.count_more, devices.size - shown.size))
        list.addView(R.id.known_devices, more)
    }
    return list
}
