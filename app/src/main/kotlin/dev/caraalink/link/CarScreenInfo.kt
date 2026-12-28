package dev.caraalink.link

/**
 * The head unit's real screen shape, learned from its own `CONFIG_CAPTURE`
 * (see [CaptureConfig.width]/[height] -- values the car itself reports, not
 * a guess). Set once CarSession gets that message; read by
 * `AaServiceDiscovery.configFromSettings()` so "auto" orientation can pick
 * a landscape or portrait AA resolution without the user having to tell it
 * which their car is.
 */
object CarScreenInfo {
    @Volatile var isPortrait: Boolean? = null
        private set
    @Volatile var width: Int = 0
        private set
    @Volatile var height: Int = 0
        private set

    /** Frames per second the car asks for; 0 when it just takes each frame as it's ready. */
    @Volatile var wantFps: Int = 0
        private set

    fun update(width: Int, height: Int, wantFps: Int) {
        this.wantFps = wantFps
        if (width > 0 && height > 0) {
            isPortrait = height > width
            this.width = width
            this.height = height
        }
    }
}
