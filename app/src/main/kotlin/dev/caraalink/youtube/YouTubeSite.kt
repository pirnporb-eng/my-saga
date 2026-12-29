package dev.caraalink.youtube

import java.net.URI
import java.net.URLEncoder

/** The addresses of YouTube's own website, which the page shows. */
object YouTubeSite {
    /** The preview build puts a pretend one here. */
    internal var home = "https://m.youtube.com/"

    fun search(words: String) = home + "results?search_query=" + URLEncoder.encode(words.trim(), "UTF-8")

    /** Links to other sites and apps don't open on the car's screen. */
    fun isAllowed(address: String): Boolean {
        val link = runCatching { URI(address) }.getOrNull() ?: return address.startsWith(home)
        val host = link.host ?: return false
        if (link.scheme == URI(home).scheme && host == URI(home).host) return true
        return link.scheme == "https" && (host == "youtube.com" || host.endsWith(".youtube.com") || host == "consent.google.com")
    }
}
