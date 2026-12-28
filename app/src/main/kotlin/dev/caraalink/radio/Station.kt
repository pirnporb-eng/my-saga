package dev.caraalink.radio

/** A radio station on the internet. [addresses] are tried one after the other. */
data class Station(val name: String, val logo: String, val addresses: List<String>)

/**
 * The stations on the radio page, in the order they are shown. The addresses come from the open directory radio-browser.info (2026-12-28).
 * The logos belong to the stations, so they are not part of this app: it loads them from the stations' own sites.
 */
val STATIONS = listOf(
    Station("Suria", "https://media.suria.my/wp-content/uploads/2023/07/31100922/suria-logo.png", listOf("https://playerservices.streamtheworld.com/api/livestream-redirect/SURIA_FM.mp3")),
    Station("Sinar", fishtank("sinar"), revma("azatk0tbv4uvv")),
    Station("Era", fishtank("era"), revma("gs7xxfmbv4uvv")),
    Station("Hitz", fishtank("hitz"), revma("488kt4sbv4uvv")),
    Station("Hot FM", "https://assets-mpa.hotfm.audio/media/Logo/profile_photo_1000x1000-01_v2.jpg", revma("drakdf8mtd3vv")),
    Station("Gegar", "https://d62zl39gesnj2.cloudfront.net/stations/gegar/2025/thr_gegar_square.png", revma("5k0z5ssbv4uvv")),
    Station("Fly FM", "https://assets-mpa.flyfm.audio/media/Logo/profile_photo_1000x1000-04.jpg", revma("q17aka9mtd3vv")),
    Station("Mix", fishtank("mix"), revma("v5pq3htbv4uvv")),
    Station("Lite", fishtank("lite"), revma("bn4ex8sbv4uvv")),
)

/** Most stations send their sound through the same company, as one long stream or cut into small pieces. */
private fun revma(id: String) = listOf("https://stream.rcs.revma.com/$id", "https://stream.rcs.revma.com/$id/hls.m3u8")

private fun fishtank(name: String) = "https://media2.fishtank.my/stations/$name/2025/${name}_square_updated.png"
