package app.mysaga.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent

/**
 * Controls whatever music app is playing, the same way the buttons on a headset do.
 * Many music apps also announce the song; those that don't still obey the buttons.
 */
class Music(private val context: Context) {
    var song = ""
        private set
    var artist = ""
        private set
    var playing = false
        private set
    var onChange: () -> Unit = {}

    private val news = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.hasExtra("track")) song = intent.getStringExtra("track").orEmpty()
            if (intent.hasExtra("artist")) artist = intent.getStringExtra("artist").orEmpty()
            playing = intent.getBooleanExtra("playing", playing)
            onChange()
        }
    }

    fun start() {
        context.registerReceiver(news, IntentFilter().apply {
            addAction("com.android.music.metachanged")
            addAction("com.android.music.playstatechanged")
        })
    }

    fun stop() = context.unregisterReceiver(news)

    fun playOrPause() = press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun next() = press(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    private fun press(key: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val button = Intent(Intent.ACTION_MEDIA_BUTTON).putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(action, key))
            context.sendOrderedBroadcast(button, null)
        }
    }
}
