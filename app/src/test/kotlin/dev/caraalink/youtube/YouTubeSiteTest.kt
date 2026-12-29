package dev.caraalink.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeSiteTest {
    @Test fun `words become a safe address`() =
        assertEquals("https://m.youtube.com/results?search_query=lagu+raya+%26+rock", YouTubeSite.search(" lagu raya & rock "))

    @Test fun `only YouTube opens`() {
        assertTrue(YouTubeSite.isAllowed("https://m.youtube.com/watch?v=abc"))
        assertTrue(YouTubeSite.isAllowed("https://www.youtube.com/"))
        assertFalse(YouTubeSite.isAllowed("http://www.youtube.com/"))
        assertFalse(YouTubeSite.isAllowed("https://youtube.com.example.org/"))
        assertFalse(YouTubeSite.isAllowed("https://notyoutube.com/"))
        assertFalse(YouTubeSite.isAllowed("vnd.youtube://abc"))
        assertFalse(YouTubeSite.isAllowed("intent://watch#Intent;end"))
        assertFalse(YouTubeSite.isAllowed("https://accounts.google.com/signin"))
    }
}
