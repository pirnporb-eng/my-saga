package app.mysaga.player

import android.app.Activity
import android.app.ActivityManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.media.MediaCodecList
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.DisplayMetrics
import java.io.File
import javax.net.ssl.SSLContext

/** One line of the report. [good] is null when the line is only information. */
class Finding(val name: String, val value: String, val good: Boolean? = null)

/** Looks at what this player can do. It only reads, and changes nothing. */
class PlayerReport(private val activity: Activity) {

    fun findings(): List<Finding> = listOf(
        check("Android") { Finding(it, "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})") },
        check("Model") { Finding(it, "${Build.MANUFACTURER} ${Build.MODEL}, ${Build.HARDWARE}") },
        check("Processor") { Finding(it, "${Build.CPU_ABI}, ${Runtime.getRuntime().availableProcessors()} cores") },
        check("Screen", ::screen),
        check("Memory", ::memory),
        check("Free storage", ::storage),
        check("USB to a phone", ::usbHost),
        check("USB devices now", ::usbDevices),
        check("Video decoder", ::videoDecoder),
        check("Secure connection", ::secureConnection),
        check("Bluetooth for apps", ::bluetooth),
    )

    /** A strange player may refuse any of these questions, and one refusal must not hide the other answers. */
    private fun check(name: String, look: (String) -> Finding): Finding =
        try {
            look(name)
        } catch (error: Throwable) {
            Finding(name, "error: ${error.javaClass.simpleName}", good = false)
        }

    private fun screen(name: String): Finding {
        val size = DisplayMetrics()
        activity.windowManager.defaultDisplay.getRealMetrics(size)
        return Finding(name, "${size.widthPixels} x ${size.heightPixels}, ${size.densityDpi} dpi")
    }

    private fun memory(name: String): Finding {
        val memory = ActivityManager.MemoryInfo()
        (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        return Finding(name, "${memory.availMem / MB} MB free of ${memory.totalMem / MB} MB")
    }

    @Suppress("DEPRECATION") // The newer calls need Android 4.3.
    private fun storage(name: String): Finding {
        val disk = StatFs(Environment.getDataDirectory().path)
        return Finding(name, "${disk.availableBlocks.toLong() * disk.blockSize / MB} MB")
    }

    /** Android Auto needs the player to be the "host", the side of the cable that is in charge. */
    private fun usbHost(name: String): Finding {
        val declared = activity.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val busFolder = File("/dev/bus/usb").exists()
        val value = if (declared) "yes" else if (busFolder) "not declared, but the USB folder is there" else "no"
        return Finding(name, value, good = declared)
    }

    private fun usbDevices(name: String): Finding {
        val devices = (activity.getSystemService(Context.USB_SERVICE) as UsbManager).deviceList.values
        val ids = devices.joinToString { "%04x:%04x".format(it.vendorId, it.productId) }
        return Finding(name, ids.ifEmpty { "none" })
    }

    /** Android Auto sends H.264 video. A name that starts with OMX.google is slow software. */
    @Suppress("DEPRECATION") // The newer calls need Android 5.
    private fun videoDecoder(name: String): Finding {
        val decoders = (0 until MediaCodecList.getCodecCount())
            .map { MediaCodecList.getCodecInfoAt(it) }
            .filter { codec -> !codec.isEncoder && codec.supportedTypes.any { it.equals("video/avc", ignoreCase = true) } }
            .map { it.name }
        return Finding(name, decoders.joinToString().ifEmpty { "none" }, good = decoders.any { !it.startsWith("OMX.google") })
    }

    private fun secureConnection(name: String): Finding {
        val versions = SSLContext.getDefault().supportedSSLParameters.protocols.filter { it.startsWith("TLS") }
        return Finding(name, versions.joinToString().ifEmpty { "none" })
    }

    /** Some car screens keep Bluetooth in a separate chip that apps can't use. An OBD adapter needs it. */
    private fun bluetooth(name: String): Finding {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return Finding(name, "no", good = false)
        if (!adapter.isEnabled) return Finding(name, "there, but off", good = null)
        return Finding(name, "yes", good = true)
    }

    private companion object {
        const val MB = 1024L * 1024L
    }
}
