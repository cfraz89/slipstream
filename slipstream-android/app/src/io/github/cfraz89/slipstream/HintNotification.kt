package io.github.cfraz89.slipstream

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.roundToInt

/** As many as fit a notification's height, with a last row for the rest. */
private const val KNOWN_ROWS = 4

fun Notification.Builder.buildNotice(context: Context, notice: Notice): Notification {
    val hint = notice.hint
    setChannelId(if (notice.liveUpdate) SlipstreamService.RIDE_CHANNEL else SlipstreamService.CHANNEL)
    // Android 16.0 reads the extra before the platform builder exposes its setter.
    extras.putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, notice.liveUpdate)
    val title = notice.title.text(context)
    setContentTitle(title)
    setLargeIcon(notice.streamingTo?.disc(context))
    setCustomBigContentView((hint as? Hint.Known)?.let { known(context, title, it.devices) })
    when (hint) {
        is Hint.Known -> setContentText(hint.summary.text(context)).setStyle(Notification.DecoratedCustomViewStyle())
        is Hint.Text -> hint.text.text(context).let { text ->
            setContentText(text.substringBefore('\n'))
                .setStyle(text.takeIf { '\n' in it }?.let { Notification.BigTextStyle().bigText(it) })
        }
        null -> setContentText(null).setStyle(null)
    }
    val standard = setColorized(false).build()
    // Early Android 16 requires colorization for promotion; later releases reject it.
    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.BAKLAVA && notice.liveUpdate && !standard.hasPromotableCharacteristics()) {
        return setColorized(true).build().takeIf { it.hasPromotableCharacteristics() } ?: standard
    }
    return standard
}

/** As [DeviceDisc], to show on a light or dark notification. */
private fun DeviceIcon.disc(context: Context): Bitmap {
    val size = 128
    val glyph = (size * DEVICE_GLYPH / LOGO_DISC).roundToInt()
    val inset = (size - glyph) / 2f
    return createBitmap(size, size).applyCanvas {
        drawCircle(size / 2f, size / 2f, size / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(UiR.color.sl_icon_background) })
        drawBitmap(checkNotNull(context.getDrawable(res)).mutate().apply { setTint(Color.WHITE) }.toBitmap(glyph, glyph), inset, inset, null)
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
        row.setContentDescription(R.id.known_device, context.getString(R.string.connect_device, device.title))
        row.setOnClickPendingIntent(R.id.known_device, SlipstreamService.connect(context, device.address))
        list.addView(R.id.known_devices, row)
    }
    if (shown.size < devices.size) {
        val more = RemoteViews(context.packageName, R.layout.known_device)
        more.setTextViewText(R.id.name, context.getString(R.string.count_more, devices.size - shown.size))
        more.setViewVisibility(R.id.connect, View.GONE)
        list.addView(R.id.known_devices, more)
    }
    return list
}
