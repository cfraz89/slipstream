package io.github.cfraz89.slipstream.launcher

import android.app.Notification
import android.app.PendingIntent
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cfraz89.slipstream.shared

/** Lets [NowPlaying] see other apps' media sessions, and feeds [Notifications]. */
class MediaListener : NotificationListenerService() {
    private class App(val name: String, val icon: Drawable?)

    private val apps = HashMap<String, App>()
    /** By notification key and post time. */
    private var pictures = emptyMap<Pair<String, Long>, Drawable?>()

    override fun onListenerConnected() {
        Notifications.listener = this
        refresh()
    }

    override fun onListenerDisconnected() {
        if (Notifications.listener === this) Notifications.listener = null
        Notifications.groups = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = refresh()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = refresh()

    fun dismiss(notes: List<Note>) {
        val posted = active().map { Posted(it.key, it.group, it.isSummary) }
        Posted.leaving(notes.map { it.key }.toSet(), posted).forEach(::cancelNotification)
    }

    private val StatusBarNotification.group get() = "$packageName|$groupKey"
    private val StatusBarNotification.isSummary get() = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

    private fun active() = runCatching { activeNotifications }.getOrNull().orEmpty().toList()

    private fun refresh() {
        val active = active()
            .filter { it.isClearable && !it.isOngoing && it.packageName != packageName }
            .filter { !it.isSummary }
        val notes = active.mapNotNull(::read)
        pictures = notes.associate { (it.key to it.time) to it.picture }
        Notifications.groups = NotificationGroup.of(notes)
    }

    private fun read(sbn: StatusBarNotification): Note? {
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return null
        val app = apps.getOrPut(sbn.packageName) {
            val name = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() }
            App(name.getOrDefault(title), runCatching { packageManager.getApplicationIcon(sbn.packageName) }.getOrNull())
        }
        val messages = messages(extras)
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT)
        val among = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION) || messages.distinctBy { it.senderPerson?.name }.size > 1
        return Note(
            key = sbn.key,
            group = sbn.group,
            conversation = messages.isNotEmpty(),
            title = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString() ?: title,
            lines = messages.map { NoteLine(it.senderPerson?.name?.toString().takeIf { among }, it.text?.toString().orEmpty()) }
                .ifEmpty { listOf(NoteLine(null, text?.toString().orEmpty())) },
            app = app.name,
            icon = app.icon,
            picture = pictures.getOrElse(sbn.key to sbn.postTime) {
                load(sbn.notification.getLargeIcon()) ?: load(messages.lastOrNull()?.senderPerson?.icon)
            },
            time = sbn.postTime,
            open = sbn.notification.contentIntent,
            goesOnceOpened = sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0,
            read = sbn.notification.actions.orEmpty().firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ }?.actionIntent,
        )
    }

    /** The others' since the user's last reply. */
    @Suppress("DEPRECATION")
    private fun messages(extras: Bundle): List<Notification.MessagingStyle.Message> {
        val all = Notification.MessagingStyle.Message.getMessagesFromBundleArray(extras.getParcelableArray(Notification.EXTRA_MESSAGES))
        return all.takeLastWhile { it.senderPerson != null }.ifEmpty { all.takeLast(1) }
    }

    private fun load(icon: Icon?) = icon?.let { runCatching { it.loadDrawable(this) }.getOrNull() }
}

/** A notification up on the phone; an app may post a [summary] of a [group]'s others. */
data class Posted(val key: String, val group: String, val summary: Boolean) {
    companion object {
        /** [dismissed], and the summaries that leaves with nothing to sum up. */
        fun leaving(dismissed: Set<String>, posted: List<Posted>): Set<String> {
            val (going, staying) = posted.filter { !it.summary }.partition { it.key in dismissed }
            val emptied = going.map { it.group }.toSet() - staying.map { it.group }.toSet()
            return dismissed + posted.filter { it.summary && it.group in emptied }.map { it.key }
        }
    }
}

/** Something a notification says, [from] one of several people. */
data class NoteLine(val from: String?, val text: String)

/** Another app's notification; [read] marks it as read, where the app offers that. */
data class Note(
    val key: String,
    /** Shared by those the phone would group. */
    val group: String,
    /** With a person or people, whose messages are its [lines]. */
    val conversation: Boolean,
    val title: String,
    val lines: List<NoteLine>,
    val app: String,
    val time: Long,
    val icon: Drawable? = null,
    val picture: Drawable? = null,
    val open: PendingIntent? = null,
    val goesOnceOpened: Boolean = false,
    val read: PendingIntent? = null,
)

/** A conversation, or an app's related [notes], latest first; [lines] are oldest first. */
data class NotificationGroup(val id: String, val title: String, val lines: List<NoteLine>, val notes: List<Note>) {
    val latest get() = notes.first()

    /** Whether it can be marked as read, rather than dismissed. */
    val readable get() = notes.all { it.read != null }

    companion object {
        /** Grouped as the phone's shade does, but a conversation is always its own; latest first. */
        fun of(notes: List<Note>): List<NotificationGroup> = notes.sortedByDescending { it.time }
            .groupBy { if (it.conversation) it.key else it.group }
            .map { (id, together) ->
                val only = together.singleOrNull()
                if (only != null) {
                    NotificationGroup(id, only.title, only.lines, together)
                } else {
                    NotificationGroup(id, together.first().app, together.reversed().map { NoteLine(it.title, it.lines.last().text) }, together)
                }
            }
    }
}

/** Other apps' clearable notifications; main thread. */
object Notifications {
    var groups by shared { mutableStateOf(emptyList<NotificationGroup>()) }
        internal set

    internal var listener: MediaListener? = null

    fun opened(note: Note) {
        if (note.goesOnceOpened) listener?.dismiss(listOf(note))
    }

    fun dismiss(groups: List<NotificationGroup>) {
        listener?.dismiss(groups.flatMap { it.notes })
    }

    fun markRead(group: NotificationGroup) {
        // An app that's gone can't be told.
        for (note in group.notes) runCatching { note.read?.send() }.onFailure { listener?.cancelNotification(note.key) }
    }
}
