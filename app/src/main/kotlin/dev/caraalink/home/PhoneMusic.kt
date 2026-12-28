package dev.caraalink.home

import android.content.Context
import android.media.AudioManager
import android.view.KeyEvent

/** Controls whatever music app the phone is using, the same way the buttons on a headset do. */
class PhoneMusic(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)

    val playing get() = audio.isMusicActive

    fun playOrPause() = press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    fun next() = press(KeyEvent.KEYCODE_MEDIA_NEXT)
    fun previous() = press(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

    private fun press(key: Int) {
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }
}
