package app.mysaga.player

/**
 * Which items are on the home pages and on the bottom bar.
 * Only plain lists of ids, so the rules can be tested without a player.
 */
class Layout(home: List<String>, bar: List<String>) {
    val home = home.toMutableList()
    val bar = bar.toMutableList()

    fun toggleHome(id: String) {
        if (id == ITEM_APPS) return // without All Apps there would be no way back to the rest
        if (!home.remove(id) && home.size < TILES_PER_PAGE * MAX_PAGES) home.add(id)
    }

    /** Returns false when the bar is full. */
    fun toggleBar(id: String): Boolean {
        if (bar.remove(id)) return true
        if (bar.size >= MAX_BAR) return false
        bar.add(id)
        return true
    }

    companion object {
        const val TILES_PER_PAGE = 8
        const val MAX_PAGES = 6
        const val MAX_BAR = 5 // next to the Home button, which is always there

        /** For the first start: My Saga's own items, then the player's apps on the first two pages. */
        fun first(apps: List<String>): Layout {
            val own = listOf(ITEM_AUTO, ITEM_APPS, ITEM_CLOCK, ITEM_CHECK)
            return Layout(own + apps.take(2 * TILES_PER_PAGE - own.size), listOf(ITEM_APPS, ITEM_CLOCK, ITEM_CHECK))
        }
    }
}
