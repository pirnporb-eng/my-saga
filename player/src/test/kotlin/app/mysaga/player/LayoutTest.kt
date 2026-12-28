package app.mysaga.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private val apps = (1..30).map { "app$it" }

    @Test
    fun `the first start fills two pages`() {
        val layout = Layout.first(apps)
        assertEquals(16, layout.home.size)
        assertEquals(ITEM_AUTO, layout.home.first())
        assertEquals("app12", layout.home.last())
    }

    @Test
    fun `an item can be taken off home and put back`() {
        val layout = Layout.first(apps)
        layout.toggleHome("app1")
        assertFalse("app1" in layout.home)
        layout.toggleHome("app1")
        assertEquals("app1", layout.home.last())
    }

    @Test
    fun `all apps always stays on home`() {
        val layout = Layout.first(apps)
        layout.toggleHome(ITEM_APPS)
        assertTrue(ITEM_APPS in layout.home)
    }

    @Test
    fun `a full bar refuses more, and removing makes room`() {
        val layout = Layout(emptyList(), listOf("a", "b", "c", "d", "e"))
        assertFalse(layout.toggleBar("f"))
        assertTrue(layout.toggleBar("a"))
        assertTrue(layout.toggleBar("f"))
        assertEquals(listOf("b", "c", "d", "e", "f"), layout.bar)
    }

    @Test
    fun `home never gets more than six pages`() {
        val layout = Layout((1..48).map { "x$it" }, emptyList())
        layout.toggleHome("one more")
        assertEquals(48, layout.home.size)
    }
}
