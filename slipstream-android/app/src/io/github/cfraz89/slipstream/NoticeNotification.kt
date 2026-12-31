package io.github.cfraz89.slipstream

import android.app.Notification
import android.os.Build
import androidx.core.app.NotificationCompat

fun Notification.Builder.buildNotice(notice: Notice): Notification {
    val text = notice.text
    setContentTitle(notice.title).setContentText(text?.substringBefore('\n'))
        .setStyle(text?.takeIf { '\n' in it }?.let { Notification.BigTextStyle().bigText(it) })
    // Android 16.0 reads the extra before the platform builder exposes its setter.
    extras.putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, notice.liveUpdate)
    val standard = setColorized(false).build()
    // Early Android 16 requires colorization for promotion; later releases reject it.
    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.BAKLAVA && notice.liveUpdate && !standard.hasPromotableCharacteristics()) {
        return setColorized(true).build().takeIf { it.hasPromotableCharacteristics() } ?: standard
    }
    return standard
}
