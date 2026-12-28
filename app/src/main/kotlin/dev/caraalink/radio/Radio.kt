package dev.caraalink.radio

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/** What the radio is doing. FAILED keeps trying by itself. */
enum class RadioState { OFF, CONNECTING, PLAYING, PAUSED, FAILED }

/** Plays one station at a time over the phone's internet. Used from the main thread only. */
@SuppressLint("StaticFieldLeak") // it only ever holds the app's own context
object Radio {
    var station: Station? = null
        private set
    var state = RadioState.OFF
        private set

    /** The song, when the station sends its name along. */
    var song: String? = null
        private set

    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var address = 0
    private var failures = 0
    private val clock = Handler(Looper.getMainLooper())
    private val tryAgain = Runnable { connect() }

    val isOn get() = state != RadioState.OFF
    val wantsToPlay get() = state == RadioState.PLAYING || state == RadioState.CONNECTING || state == RadioState.FAILED

    /** What to show below the station's name. [live] is for a station that doesn't tell the song. */
    fun words(live: String) = when (state) {
        RadioState.OFF -> "Tap a station. It uses your phone's data."
        RadioState.CONNECTING -> "Connecting"
        RadioState.PLAYING -> song ?: live
        RadioState.PAUSED -> "Paused"
        RadioState.FAILED -> "Can't reach this station. Trying again."
    }

    fun play(context: Context, wanted: Station) {
        if (wanted == station && state == RadioState.PLAYING) return
        station = wanted
        address = 0
        failures = 0
        if (player == null) open(context.applicationContext)
        connect()
    }

    fun playOrPause() = if (wantsToPlay) pause() else connect()

    fun pause() {
        clock.removeCallbacks(tryAgain)
        player?.stop() // a paused live stream would only fall behind, so it connects again later
        change(RadioState.PAUSED)
    }

    /** [steps] is 1 for the next station and -1 for the one before. After the last comes the first. */
    fun skip(context: Context, steps: Int) = play(context, stationAfter(station, steps))

    fun stop() {
        clock.removeCallbacks(tryAgain)
        player?.release()
        player = null
        session?.release()
        session = null
        station = null
        song = null
        state = RadioState.OFF
    }

    internal fun stationAfter(now: Station?, steps: Int): Station {
        val place = STATIONS.indexOf(now)
        return if (place < 0) STATIONS.first() else STATIONS[Math.floorMod(place + steps, STATIONS.size)]
    }

    private fun connect() {
        val now = station ?: return
        val radio = player ?: return
        clock.removeCallbacks(tryAgain)
        song = null
        radio.setMediaItem(MediaItem.fromUri(now.addresses[address % now.addresses.size]))
        radio.prepare()
        radio.play()
        change(if (failures < now.addresses.size) RadioState.CONNECTING else RadioState.FAILED)
    }

    private fun open(context: Context) {
        val sound = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
        player = ExoPlayer.Builder(context)
            .setAudioAttributes(sound, true) // other music stops, and a phone call silences the radio
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build().apply { addListener(listener) }
        session = MediaSession(context, "My Saga radio").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = connect()
                override fun onPause() = pause()
                override fun onStop() = pause()
                override fun onSkipToNext() = skip(context, 1)
                override fun onSkipToPrevious() = skip(context, -1)
            })
            isActive = true
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) failed() // a live station never ends, so the connection was lost
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                failures = 0
                change(RadioState.PLAYING)
            } else if (state == RadioState.PLAYING) {
                // Another app took over the sound, or the stream has to fill up again.
                if (player?.playWhenReady == false) pause() else change(RadioState.CONNECTING)
            }
        }

        override fun onPlayerError(error: PlaybackException) = failed()

        override fun onMediaMetadataChanged(about: androidx.media3.common.MediaMetadata) {
            song = about.title?.toString()?.trim()?.takeIf { it.length > 2 }
            tellAndroid()
        }
    }

    /** Tries the next address at once, and after all of them waits a little longer every time. */
    private fun failed() {
        val addresses = station?.addresses?.size ?: return
        failures++
        address++
        if (failures >= addresses) change(RadioState.FAILED)
        clock.removeCallbacks(tryAgain)
        clock.postDelayed(tryAgain, waitAfter(failures, addresses))
    }

    internal fun waitAfter(failures: Int, addresses: Int): Long =
        if (failures < addresses) 0 else minOf(30_000L, 2_000L * (failures - addresses + 1))

    private fun change(new: RadioState) {
        state = new
        tellAndroid()
    }

    /** So the buttons on the steering wheel, a headset and the lock screen work too. */
    private fun tellAndroid() {
        val android = session ?: return
        android.setMetadata(MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, station?.name)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, song ?: "Live radio").build())
        val now = when (state) {
            RadioState.PLAYING -> PlaybackState.STATE_PLAYING
            RadioState.CONNECTING, RadioState.FAILED -> PlaybackState.STATE_BUFFERING
            RadioState.PAUSED, RadioState.OFF -> PlaybackState.STATE_PAUSED
        }
        android.setPlaybackState(PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS)
            .setState(now, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f).build())
    }
}
