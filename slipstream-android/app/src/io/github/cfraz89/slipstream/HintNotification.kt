package io.github.cfraz89.slipstream

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap

fun Notification.Builder.buildNotice(context: Context, notice: Notice): Notification {
    val hint = notice.hint
    setChannelId(if (notice.liveUpdate) SlipstreamService.RIDE_CHANNEL else SlipstreamService.CHANNEL)
    // Android 16.0 reads the extra before the platform builder exposes its setter.
    extras.putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, notice.liveUpdate)
    setContentTitle(notice.title.text(context))
    val icon: Bitmap? = notice.iconPackage?.let { Taskbar.icon(context, it)?.toBitmap(128, 128) }
    setLargeIcon(icon)
    when (hint) {
        is Hint.Known -> setContentText(hint.summary.text(context)).setStyle(null)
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

fun connectAction(context: Context, device: HomeDevice): Notification.Action = Notification.Action.Builder(
    null, context.getString(R.string.connect_device, device.title), SlipstreamService.connect(context, device.address),
).build()
