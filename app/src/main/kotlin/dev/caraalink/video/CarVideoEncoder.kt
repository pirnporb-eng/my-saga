package dev.caraalink.video

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface

/**
 * Surface-input H.264 encoder. Whatever is drawn to [inputSurface] (our car
 * home screen or Android Auto) comes out as Annex-B NAL units,
 * which is what the head unit's mirror data channel carries.
 */
class CarVideoEncoder(
    val width: Int,
    val height: Int,
    private val fps: Int,
    val bitRate: Int,
    private val onFrame: (data: ByteArray, isConfig: Boolean, isKey: Boolean) -> Unit,
    /** The session log file; some phones (vivo) cut off the app's logcat seconds after launch. */
    private val log: (String) -> Unit,
) {
    // Before the thread, which would keep running if the phone has no encoder free.
    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val thread = HandlerThread("CarVideoEncoder", Process.THREAD_PRIORITY_URGENT_DISPLAY).also { it.start() }
    lateinit var inputSurface: Surface
        private set
    @Volatile private var released = false
    private val codecLock = Any()

    fun start() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            // CarbitLink's values: a keyframe every 3 s, and repeats only on a screen static for 100 ms.
            // Repeating every frame interval can slip copies between AA's frames and overflow the pull queue.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 3)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 100_000L)
            setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AVCProfileBaseline)
            setInteger(MediaFormat.KEY_LEVEL, levelFor(width, height, fps))
            setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            // No KEY_PRIORITY / KEY_OPERATING_RATE / QTI low-latency: 1.2.0 added them and two users' encoders
            // then never output a frame, so the car hung on initializing. 1.1.1 ran without them.
        }
        val callback = object : MediaCodec.Callback() {
            override fun onInputBufferAvailable(codec: MediaCodec, index: Int) {}

            override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                try {
                    val bytes = take(codec, index, info)
                    if (bytes != null) {
                        val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        val isKey = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        onFrame(bytes, isConfig, isKey)
                    }
                } catch (e: IllegalStateException) {
                    if (!released) log("encoder output failed: $e")
                }
            }

            override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
                log("encoder error: $e ${e.diagnosticInfo} recoverable=${e.isRecoverable} transient=${e.isTransient}")
            }

            override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
                log("encoder format: $format")
            }
        }
        val handler = Handler(thread.looper)
        codec.setCallback(callback, handler)
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        } catch (e: Exception) {
            // Some encoders reject the baseline/level/low-latency hints; retry plain.
            log("encoder configure with hints failed, retrying plain: $e")
            listOf(MediaFormat.KEY_PROFILE, MediaFormat.KEY_LEVEL, MediaFormat.KEY_LOW_LATENCY).forEach { format.removeKey(it) }
            codec.reset()
            codec.setCallback(callback, handler)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        }
        inputSurface = codec.createInputSurface()
        codec.start()
        log("encoder started: ${codec.name} ${width}x$height ${fps}fps ${bitRate}bps")
    }

    /** Copies one frame. Stopping the encoder meanwhile would pull the memory away and crash the app, so that waits. */
    private fun take(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo): ByteArray? = synchronized(codecLock) {
        if (released) return null
        val buffer = codec.getOutputBuffer(index)
        val bytes = if (buffer != null && info.size > 0) ByteArray(info.size) else null
        if (bytes != null) {
            buffer!!.position(info.offset)
            buffer.get(bytes)
        }
        codec.releaseOutputBuffer(index, false)
        bytes
    }

    fun requestKeyFrame() {
        if (released) return
        runCatching { codec.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) }
    }

    /** While true, new pictures are left out before they are encoded, so the video sent to the car has no gaps. */
    fun skipPictures(skip: Boolean) = set(MediaCodec.PARAMETER_KEY_SUSPEND, if (skip) 1 else 0)

    fun setBitRate(bitsPerSecond: Int) = set(MediaCodec.PARAMETER_KEY_VIDEO_BITRATE, bitsPerSecond)

    private fun set(what: String, value: Int) {
        if (released) return
        runCatching { codec.setParameters(Bundle().apply { putInt(what, value) }) }
            .onFailure { log("encoder refused $what=$value: $it") }
    }

    fun release() {
        synchronized(codecLock) {
            if (released) return
            released = true
            runCatching { codec.stop() }
            runCatching { codec.release() }
        }
        runCatching { inputSurface.release() }
        thread.quitSafely()
    }

    companion object {
        /**
         * The lowest H.264 level that allows this size at this speed. Each level caps the number of
         * 16x16 blocks per second: 3.1 allows 108,000, 3.2 allows 216,000, 4 allows 245,760 (H.264 table A-1).
         */
        internal fun levelFor(width: Int, height: Int, fps: Int): Int {
            val blocks = ((width + 15) / 16) * ((height + 15) / 16)
            val perSecond = blocks * fps
            return when {
                // 1920-wide frames use 4.0 even when 3.x would fit. QDLink 1.9.8 does the same.
                perSecond > 245_760 -> MediaCodecInfo.CodecProfileLevel.AVCLevel42
                maxOf(width, height) >= 1920 || perSecond > 216_000 -> MediaCodecInfo.CodecProfileLevel.AVCLevel4
                perSecond > 108_000 -> MediaCodecInfo.CodecProfileLevel.AVCLevel32
                else -> MediaCodecInfo.CodecProfileLevel.AVCLevel31
            }
        }
    }
}
