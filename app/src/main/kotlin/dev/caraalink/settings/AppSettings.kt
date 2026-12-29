package dev.caraalink.settings

import dev.caraalink.carphone.LinkedPhone
import dev.caraalink.wireless.RememberedCar
import android.content.Context
import android.content.SharedPreferences
import app.mysaga.looks.Theme
import dev.caraalink.home.HomeGrid
import dev.caraalink.home.HomeLook
import dev.caraalink.home.Spot
import androidx.preference.PreferenceManager

/**
 * Typed reads over the app's preferences. The Advanced screen
 * (ui/AdvancedScreen.kt) writes the same keys with the same defaults.
 */
object AppSettings {

    enum class ResolutionMode { AUTO, CUSTOM }
    enum class UsbRoleOverride { AUTO, FORCE_ACCESSORY, FORCE_HOST }
    enum class AaAudioRoute { BT_PREFERRED, DEVICE_ONLY, PHONE_DIRECT }
    enum class CarOrientation { AUTO, LANDSCAPE, PORTRAIT }
    enum class AaFillMode { FIT, FILL }

    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun setupComplete(context: Context): Boolean = prefs(context).getBoolean("setup_complete", false)
    fun setSetupComplete(context: Context, value: Boolean) = prefs(context).edit().putBoolean("setup_complete", value).apply()
    fun devModeConfirmed(context: Context): Boolean = prefs(context).getBoolean("dev_mode_confirmed", false)
    fun setDevModeConfirmed(context: Context, value: Boolean) = prefs(context).edit().putBoolean("dev_mode_confirmed", value).apply()
    fun carConnectedOnce(context: Context): Boolean = prefs(context).getBoolean("car_connected_once", false)
    fun setCarConnectedOnce(context: Context) = prefs(context).edit().putBoolean("car_connected_once", true).apply()

    fun supportHelped(context: Context): Boolean = prefs(context).getBoolean("support_helped", false)
    fun setSupportHelped(context: Context) = prefs(context).edit().putBoolean("support_helped", true).apply()
    fun supported(context: Context): Boolean = prefs(context).getBoolean("support_supported", false)
    fun setSupported(context: Context) = prefs(context).edit().putBoolean("support_supported", true).apply()
    fun supportPopupShownAt(context: Context): Long = prefs(context).getLong("support_popup_shown_at", 0L)
    fun setSupportPopupShownAt(context: Context, at: Long) = prefs(context).edit().putLong("support_popup_shown_at", at).apply()
    fun supportCarPageShownAt(context: Context): Long = prefs(context).getLong("support_car_page_shown_at", 0L)
    fun setSupportCarPageShownAt(context: Context, at: Long) = prefs(context).edit().putLong("support_car_page_shown_at", at).apply()

    /** Developer tools: as if Android Auto just worked and no ask was ever shown. */
    fun resetSupportAsks(context: Context) = prefs(context).edit()
        .putBoolean("support_helped", true).putBoolean("support_supported", false)
        .putLong("support_popup_shown_at", 0L).putLong("support_car_page_shown_at", 0L).apply()

    fun wirelessCar(context: Context): RememberedCar? {
        val p = prefs(context)
        val address = p.getString("wireless_car_address", null) ?: return null
        return RememberedCar(p.getString("wireless_car_name", null) ?: address, address)
    }

    fun setWirelessCar(context: Context, car: RememberedCar?) = prefs(context).edit()
        .putString("wireless_car_name", car?.name).putString("wireless_car_address", car?.address).apply()

    /** On the driver's own phone: the spare phone in the car that this one is linked with. */
    fun linkedCarPhone(context: Context): LinkedPhone? = LinkedPhone.fromJson(prefs(context).getString("linked_car_phone", null))
    fun setLinkedCarPhone(context: Context, phone: LinkedPhone?) = prefs(context).edit()
        .putString("linked_car_phone", phone?.toJson()).remove("car_phone_for").apply()

    /** On the spare phone: whose car phone this is. While set, the cable to the car is passed on instead of used here. */
    fun carPhoneFor(context: Context): LinkedPhone? = LinkedPhone.fromJson(prefs(context).getString("car_phone_for", null))
    fun setCarPhoneFor(context: Context, phone: LinkedPhone?) = prefs(context).edit()
        .putString("car_phone_for", phone?.toJson()).remove("linked_car_phone").apply()

    /** The name the owner gave this phone, or its model. */
    fun phoneName(context: Context): String =
        (runCatching { android.provider.Settings.Global.getString(context.contentResolver, android.provider.Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: android.os.Build.MODEL).take(40)

    /** The paired Bluetooth device (the car) whose connection starts the wireless search; null when off. */
    fun autoStartDevice(context: Context): RememberedCar? {
        val p = prefs(context)
        val address = p.getString("auto_start_bt_address", null) ?: return null
        return RememberedCar(p.getString("auto_start_bt_name", null) ?: address, address)
    }

    fun setAutoStartDevice(context: Context, device: RememberedCar?) = prefs(context).edit()
        .putString("auto_start_bt_name", device?.name).putString("auto_start_bt_address", device?.address).apply()

    /** Off by default: when on, typing, setup, long messages and moving widgets work at any speed. Video stays locked. */
    fun unlockWhileMoving(context: Context): Boolean = prefs(context).getBoolean("allow_typing_moving", false)
    fun setUnlockWhileMoving(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean("allow_typing_moving", value).apply()

    /** Off by default: the car starts on the home screen, with Android Auto getting ready behind it. */
    fun openAutoFirst(context: Context): Boolean = prefs(context).getBoolean("open_auto_first", false)
    fun setOpenAutoFirst(context: Context, value: Boolean) = prefs(context).edit().putBoolean("open_auto_first", value).apply()

    fun carTheme(context: Context): Theme = Theme.named(prefs(context).getString(CAR_THEME, null))
    fun setCarTheme(context: Context, theme: Theme) = prefs(context).edit().putString(CAR_THEME, theme.name).apply()

    fun homeLook(context: Context): HomeLook = HomeLook.named(prefs(context).getString(HOME_LOOK, null))
    fun setHomeLook(context: Context, look: HomeLook) = prefs(context).edit().putString(HOME_LOOK, look.name).apply()

    /** The widgets of a home screen, where the driver put them. */
    fun homePage(context: Context, look: HomeLook): List<Spot> = HomeGrid.read(prefs(context).getString(HOME_PAGE + look.name, null)) ?: look.start
    fun setHomePage(context: Context, look: HomeLook, page: List<Spot>) =
        prefs(context).edit().putString(HOME_PAGE + look.name, HomeGrid.write(page)).apply()

    /** Calls [changed] when a theme or a home screen is chosen, on the car or on the phone. Keep the result: it is what [stopWatching] needs. */
    fun watchCarLook(context: Context, changed: () -> Unit) =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == CAR_THEME || key == HOME_LOOK) changed() }
            .also(prefs(context)::registerOnSharedPreferenceChangeListener)

    fun stopWatching(context: Context, watcher: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(watcher)

    private const val CAR_THEME = "car_theme"
    private const val HOME_LOOK = "home_look"
    private const val HOME_PAGE = "home_page_"

    /** The car screen's size and frame rate from its last connection, shown in Advanced settings. */
    fun lastCarScreen(context: Context): Triple<Int, Int, Int>? {
        val p = prefs(context)
        val w = p.getInt("last_car_width", 0)
        val h = p.getInt("last_car_height", 0)
        return if (w > 0 && h > 0) Triple(w, h, p.getInt("last_car_fps", 0)) else null
    }
    fun setLastCarScreen(context: Context, width: Int, height: Int, fps: Int) = prefs(context).edit()
        .putInt("last_car_width", width).putInt("last_car_height", height).putInt("last_car_fps", fps).apply()

    fun resolutionMode(context: Context): ResolutionMode =
        when (prefs(context).getString("video_resolution_mode", "auto")) {
            "custom" -> ResolutionMode.CUSTOM
            else -> ResolutionMode.AUTO
        }

    /** Only meaningful when [resolutionMode] is CUSTOM; null falls back to AUTO behavior. */
    fun customResolution(context: Context): Pair<Int, Int>? {
        val w = prefs(context).getString("video_resolution_custom_width", null)?.toIntOrNull()
        val h = prefs(context).getString("video_resolution_custom_height", null)?.toIntOrNull()
        return if (w != null && h != null) w to h else null
    }

    /**
     * Shape of the actual head unit panel -- picks which AA resolution set
     * is valid. Defaults to AUTO, which goes by what the car itself reported
     * in its `CONFIG_CAPTURE` ([dev.caraalink.link.CarScreenInfo]); the
     * manual landscape/portrait options stay for when that hasn't happened
     * yet (e.g. the on-phone preview before ever connecting to a car) or the
     * car is wrong/unavailable.
     */
    fun carOrientation(context: Context): CarOrientation =
        when (prefs(context).getString("car_orientation", "auto")) {
            "landscape" -> CarOrientation.LANDSCAPE
            "portrait" -> CarOrientation.PORTRAIT
            else -> CarOrientation.AUTO
        }

    fun frameRate(context: Context): Int =
        frameRateFor(prefs(context).getString("video_frame_rate", "auto"), dev.caraalink.link.CarScreenInfo.wantFps)

    /** Automatic is 60 unless the car itself asks for less; a car that can't keep up skips frames instead of lagging. */
    internal fun frameRateFor(setting: String?, carWantFps: Int): Int = when (setting) {
        "30" -> 30
        "60" -> 60
        else -> if (carWantFps in 1..59) 30 else 60
    }

    /** Sends the car a picture with less compression than it asks for. */
    fun bestPicture(context: Context): Boolean = prefs(context).getBoolean("best_picture", true)
    fun setBestPicture(context: Context, value: Boolean) = prefs(context).edit().putBoolean("best_picture", value).apply()

    fun videoBitrateKbps(context: Context): Int =
        prefs(context).getString("video_bitrate_kbps", "6000")?.toIntOrNull() ?: 6000

    /**
     * Auto-detect replicates the exact formula CarDisplay.attach() already
     * uses for the car's own virtual display -- scaled off the video's own
     * [width]x[height], not the phone's screen density (that sized the car
     * home screen correctly; the phone's own density has nothing to do with
     * how big things render on the car's panel). Manual is a straight AA
     * `density` value.
     */
    fun videoDpi(context: Context, width: Int, height: Int): Int {
        if (videoDpiAuto(context)) {
            return (minOf(width, height) / 720f * 213).toInt().coerceIn(120, 320)
        }
        return manualVideoDpi(context)
    }

    /** True if the auto-DPI formula is in use; false means a manual value was set. */
    fun videoDpiAuto(context: Context): Boolean = prefs(context).getBoolean("video_dpi_auto", true)

    fun manualVideoDpi(context: Context): Int =
        prefs(context).getString("video_dpi_manual", "160")?.toIntOrNull() ?: 160

    fun audioSampleRateHz(context: Context): Int =
        prefs(context).getString("audio_sample_rate", "48000")?.toIntOrNull() ?: 48000

    fun audioStereo(context: Context): Boolean =
        prefs(context).getBoolean("audio_stereo", true)

    fun autoReconnectUsb(context: Context): Boolean =
        prefs(context).getBoolean("auto_reconnect_usb", true)

    /** Debug-only. USB role is CONFIRMED (phone = accessory) — see claude/roadmap.md. */
    fun usbRoleOverride(context: Context): UsbRoleOverride =
        when (prefs(context).getString("usb_role_override", "auto")) {
            "accessory" -> UsbRoleOverride.FORCE_ACCESSORY
            "host" -> UsbRoleOverride.FORCE_HOST
            else -> UsbRoleOverride.AUTO
        }

    fun verboseLogging(context: Context): Boolean =
        prefs(context).getBoolean("debug_verbose_logging", false)

    fun debugOverlay(context: Context): Boolean =
        prefs(context).getBoolean("debug_overlay", false)

    fun autoSaveCrashLog(context: Context): Boolean =
        prefs(context).getBoolean("auto_save_crash_log", true)

    /**
     * When on (default), `AaServiceDiscovery.configFromSettings()` computes
     * `width_margin`/`height_margin` automatically from the car's real
     * reported screen size (CarScreenInfo) vs. the chosen AA resolution's
     * aspect ratio, instead of leaving it at 0 (plain letterbox/pillarbox)
     * or requiring a manually-typed debug value. The per-side-vs-total
     * semantics of the wire field are still unconfirmed (claude/roadmap.md)
     * -- turn this off if a live test shows the crop going the wrong way.
     */
    fun aaAutoCrop(context: Context): Boolean =
        prefs(context).getBoolean("aa_auto_crop", true)

    /**
     * Separate from Custom resolution (which is an exact owner-typed WxH):
     * a one-tap "send AA a smaller frame" toggle. AA's own adaptive bitrate
     * is out of our control (confirmed: no bitrate field in its
     * VideoConfiguration proto at all -- see AaServiceDiscovery docs), so
     * the one lever left for blockiness is fewer pixels per frame at the
     * same bitrate. Only applies to the plain auto-resolution path --
     * Custom resolution still wins outright when it's set.
     */
    fun videoDownscale720p(context: Context): Boolean =
        prefs(context).getBoolean("video_downscale_720p", true)

    /** Moves every install once onto 720p with automatic smoothness. */
    fun applyFastVideoDefaults(context: Context) {
        val p = prefs(context)
        if (p.getBoolean("smooth_video_defaults", false)) return
        p.edit().putBoolean("video_downscale_720p", true).putString("video_frame_rate", "auto")
            .putBoolean("smooth_video_defaults", true).apply()
    }

    /**
     * AA only offers 9 fixed resolutions (see AaServiceDiscovery), none of
     * which matches CarbitLink's own 2.67:1 panel (confirmed: 1920x720) --
     * so AA's video can never exactly fill that screen no matter which of
     * the 9 is picked. FIT (default) letterboxes/pillarboxes so nothing is
     * ever cropped; FILL scales up to cover the whole panel at the cost of
     * clipping some of AA's UI off the top/bottom or sides.
     */
    fun aaFillMode(context: Context): AaFillMode =
        when (prefs(context).getString("aa_fill_mode", "fit")) {
            "fill" -> AaFillMode.FILL
            else -> AaFillMode.FIT
        }

    fun aaAudioRoute(context: Context): AaAudioRoute =
        when (prefs(context).getString("aa_audio_route", "phone_direct")) {
            "device_only" -> AaAudioRoute.DEVICE_ONLY
            "bt_preferred" -> AaAudioRoute.BT_PREFERRED
            else -> AaAudioRoute.PHONE_DIRECT
        }
}
