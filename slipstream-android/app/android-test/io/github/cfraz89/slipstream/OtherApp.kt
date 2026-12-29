package io.github.cfraz89.slipstream

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle

/** Which of [NotesReceiver]'s to post. */
const val NOTE = "note"
/** Two messages from Alex. Marked as read, one titled [READ] takes its place. */
const val CHAT = 1
/** One thing, opening [ImmersiveActivity]. */
const val TICKET = 2
/** Two in a group, which can't be marked as read. */
const val MAIL = 3
const val READ = "Read"
private const val MARK_READ = 4
private const val CHANNEL = "test"

/** Posts notifications as another app. Runs without Kotlin's library, as does [PlayerActivity]. */
class NotesReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Test", NotificationManager.IMPORTANCE_LOW))
        when (intent.getIntExtra(NOTE, 0)) {
            CHAT -> manager.notify(CHAT, chat(context))
            TICKET -> manager.notify(TICKET, ticket(context))
            MAIL -> {
                manager.notify(MAIL, mail(context, "Summary")?.setGroupSummary(true)?.build())
                manager.notify(MAIL + 1, mail(context, "One")?.build())
                manager.notify(MAIL + 2, mail(context, "Two")?.build())
            }
            MARK_READ -> manager.notify(CHAT, plain(context, READ)?.build())
        }
    }

    // Nullable throughout, as Kotlin's library has the checks for what isn't.
    private fun plain(context: Context?, title: String?): Notification.Builder? = Notification.Builder(context, CHANNEL)
        .setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle(title).setContentText("Text")

    private fun mail(context: Context?, title: String?): Notification.Builder? = plain(context, title)?.setGroup("mail")

    private fun ticket(context: Context?): Notification? {
        val open: Intent? = Intent(context, ImmersiveActivity::class.java).putExtra(KEEP_BARS, true)
        val pending: PendingIntent? = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)
        return plain(context, "Ticket")?.setAutoCancel(true)?.setContentIntent(pending)?.build()
    }

    private fun chat(context: Context?): Notification? {
        val alex: Person? = Person.Builder().setName("Alex").build()
        val now = System.currentTimeMillis()
        val mark = Intent(context, NotesReceiver::class.java)
        mark.putExtra(NOTE, MARK_READ)
        val read: PendingIntent? = PendingIntent.getBroadcast(context, 0, mark, PendingIntent.FLAG_IMMUTABLE)
        val none: Icon? = null
        val action: Notification.Action? = Notification.Action.Builder(none, "Read", read)
            .setSemanticAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ).build()
        val messages: Notification.Style? = Notification.MessagingStyle(Person.Builder().setName("Me").build())
            .setConversationTitle("Alex").addMessage("Leaving", now, alex).addMessage("Late", now, alex)
        return plain(context, "Alex")?.setStyle(messages)?.addAction(action)?.build()
    }
}

/** A paused player, on the first of its tracks, until it's left. */
class PlayerActivity : Activity() {
    private var session: MediaSession? = null
    private var track = 1
    private var playing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val started = MediaSession(this, "test")
        started.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = show(track, true)
            override fun onPause() = show(track, false)
            override fun onSkipToNext() = show(track + 1, playing)
            override fun onSkipToPrevious() = show(track - 1, playing)
        })
        session = started
        show(track, playing)
        started.setActive(true)
    }

    private fun show(track: Int, playing: Boolean) {
        this.track = track
        this.playing = playing
        val state = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session?.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Track " + track).build())
        session?.setPlaybackState(PlaybackState.Builder().setState(state, 0, 1f).build())
    }

    override fun onDestroy() {
        session?.release()
        super.onDestroy()
    }
}
