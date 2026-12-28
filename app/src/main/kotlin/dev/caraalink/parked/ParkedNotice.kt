package dev.caraalink.parked

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import dev.caraalink.MainActivity
import dev.caraalink.R

/** The "Car parked" notification: walk to the car, or write down the floor. */
object ParkedNotice {
    private const val CHANNEL = "parked"
    private const val ID = 4
    const val NOTE = "note"

    fun show(context: Context, spot: ParkedSpot) = post(context, spot)

    /** Only when it is still there. One that was swiped away doesn't come back. */
    fun update(context: Context, spot: ParkedSpot) {
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == ID }
        if (shown) post(context, spot)
    }

    fun hide(context: Context) = context.getSystemService(NotificationManager::class.java).cancel(ID)

    private fun post(context: Context, spot: ParkedSpot) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.parked_title), NotificationManager.IMPORTANCE_DEFAULT))
        val words = listOfNotNull(
            context.getString(R.string.parked_saved, Parked.hour(context, spot)), Parked.place(context, spot), spot.note,
        ).joinToString(". ")
        val map = if (spot.hasMap) MapPicture.load(ParkedStore.picture(context), MapPicture.NOTICE_HEIGHT) else null
        val fixed = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val walk = PendingIntent.getActivity(context, 1, Parked.walkIntent(context, spot), fixed)
        val app = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), fixed)
        // Android writes the typed words into this one, so it can't be fixed.
        val open = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val note = PendingIntent.getBroadcast(context, 3, Intent(context, ParkedNoteReceiver::class.java), open)
        val ask = RemoteInput.Builder(NOTE).setLabel(context.getString(R.string.parked_note_hint)).build()
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_car)
            .setContentTitle(context.getString(R.string.parked_notice))
            .setContentText(words)
            .setWhen(spot.time)
            .setContentIntent(app)
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.parked_walk), walk)
            .addAction(NotificationCompat.Action.Builder(0, context.getString(R.string.parked_note), note).addRemoteInput(ask).build())
            .apply { if (map != null) setStyle(NotificationCompat.BigPictureStyle().bigPicture(map).setSummaryText(words)) }
            .build()
        runCatching { manager.notify(ID, notification) }
    }
}

/** Gets the note that was typed in the notification. */
class ParkedNoteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val note = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ParkedNotice.NOTE) ?: return
        ParkedStore.setNote(context, note.toString())
        ParkedStore.spot(context)?.let { ParkedNotice.show(context, it) } // showing it again also ends the "sending" circle
    }
}
