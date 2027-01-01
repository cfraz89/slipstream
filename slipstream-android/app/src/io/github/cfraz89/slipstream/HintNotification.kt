package io.github.cfraz89.slipstream

import android.app.Notification
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import io.github.cfraz89.slipstream.ui.R as UiR
import kotlin.math.roundToInt

fun Notification.Builder.buildNotice(context: Context, notice: Notice): Notification {
    val hint = notice.hint
    setChannelId(if (notice.liveUpdate) SlipstreamService.RIDE_CHANNEL else SlipstreamService.CHANNEL)
    // Android 16.0 reads the extra before the platform builder exposes its setter.
    extras.putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, notice.liveUpdate)
    setContentTitle(notice.title.text(context))
    setLargeIcon(notice.streamingTo?.disc(context))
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

fun connectAction(context: Context, device: HomeDevice): Notification.Action = Notification.Action.Builder(
    null, context.getString(R.string.connect_device, device.title), SlipstreamService.connect(context, device.address),
).build()
