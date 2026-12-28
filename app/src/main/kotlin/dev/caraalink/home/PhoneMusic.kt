package dev.caraalink.home

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.view.KeyEvent
import dev.caraalink.BuildConfig
import dev.caraalink.radio.Radio
import dev.caraalink.radio.StationLogos

/** What a music app says it is playing. */
data class Song(val title: String, val artist: String, val player: String, val playing: Boolean)

/**
 * Android only tells an app which song is playing when it has notification access, and access needs a service.
 * This one is empty on purpose: My Saga never reads the notifications themselves.
 */
class SongAccess : NotificationListenerService()

/** Shows and controls whatever music app the phone is using. Without access, only the buttons work. */
class PhoneMusic(private val context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val sessions = context.getSystemService(MediaSessionManager::class.java)
    private var player: MediaController? = null

    /** Sound is coming from the phone, but nothing is known about it. */
    val somethingPlays get() = audio.isMusicActive

    /** The last answer of [song] was My Saga's own radio. */
    var isRadio = false
        private set

    /** The song now, or null when there is none or when My Saga may not know. */
    fun song(): Song? {
        val radio = Radio.station?.let { Song(it.name, Radio.words("Live radio"), "radio ${it.name}", Radio.wantsToPlay) }
        val other = if (radio?.playing == true) null else songOfOtherApp()
        isRadio = radio != null && other?.playing != true
        return if (isRadio) radio else other
    }

    private fun songOfOtherApp(): Song? {
        val songs = controllers().mapNotNull { controller -> songOf(controller)?.let { controller to it } }
        val now = pickSong(songs.map { it.second })
        player = songs.find { it.second === now }?.first
        return now
    }

    /** The logo of the music app, or null when Android won't give it. */
    fun logoOf(player: String): Drawable? = if (isRadio) Radio.station?.let { StationLogos.of(context, it) } else runCatching { context.packageManager.getApplicationIcon(player) }.getOrNull()

    fun playOrPause() {
        if (isRadio) return Radio.playOrPause()
        val controls = player?.transportControls ?: return press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        if (player?.playbackState.isPlaying()) controls.pause() else controls.play()
    }

    fun next() = if (isRadio) Radio.skip(context, 1) else player?.transportControls?.skipToNext() ?: press(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = if (isRadio) Radio.skip(context, -1) else player?.transportControls?.skipToPrevious() ?: press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    private fun controllers(): List<MediaController> =
        if (!mayKnowSongs(context)) emptyList()
        else runCatching { sessions.getActiveSessions(accessName(context)) }.getOrDefault(emptyList()).filter { it.packageName != context.packageName || BuildConfig.DEBUG } // the radio is asked directly

    private fun songOf(controller: MediaController): Song? {
        val about = controller.metadata ?: return null
        fun words(vararg keys: String) = keys.firstNotNullOfOrNull { key -> about.getText(key)?.toString()?.takeIf(String::isNotBlank) }
        val title = words(MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: return null
        val artist = words(MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_ALBUM_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
        return Song(title, artist.orEmpty(), controller.packageName, controller.playbackState.isPlaying())
    }

    private fun PlaybackState?.isPlaying() = this?.state == PlaybackState.STATE_PLAYING || this?.state == PlaybackState.STATE_BUFFERING

    /** The buttons of a headset. They reach the last used music app. */
    private fun press(key: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }

    companion object {
        fun accessName(context: Context) = ComponentName(context, SongAccess::class.java)

        fun mayKnowSongs(context: Context): Boolean =
            context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(accessName(context))

        /** Several apps can hold a song. The one that plays wins, then the one Android lists first, which was used last. */
        internal fun pickSong(songs: List<Song>): Song? = songs.find { it.playing } ?: songs.firstOrNull()
    }
}
