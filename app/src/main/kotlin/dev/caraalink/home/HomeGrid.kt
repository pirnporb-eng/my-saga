package dev.caraalink.home

import kotlin.math.abs

/** How many cells of the home page a widget takes. */
data class Size(val wide: Int, val high: Int) {
    override fun toString() = "${wide}x$high"
}

/** What can be on the home page, and in which sizes. The first size is the one it gets when it is added. */
enum class Widget(val title: String, vararg sizes: Size) {
    /** Only sizes with the shape of the car's screen, so the picture isn't cropped. */
    MAP("Live map", Size(2, 2), Size(3, 3)),
    CLOCK("Clock", Size(1, 1), Size(2, 1), Size(1, 2), Size(2, 2), Size(3, 2)),
    WEATHER("Weather", Size(1, 1), Size(1, 2), Size(2, 1)),
    MUSIC("Music", Size(2, 1), Size(3, 1), Size(4, 1), Size(1, 2), Size(2, 2), Size(3, 2)),
    SPEED("Speed", Size(1, 1), Size(1, 2), Size(2, 1), Size(2, 2)),
    RADIO("Radio", Size(1, 1), Size(1, 2), Size(2, 1)),
    TRIPS("Trips", Size(1, 1), Size(1, 2), Size(2, 1)),
    AUTO("Android Auto", Size(1, 1), Size(1, 2), Size(2, 1));

    val sizes = sizes.toList()
}

/** A widget and its place. Column 0, row 0 is the top left cell. */
data class Spot(val widget: Widget, val col: Int, val row: Int, val size: Size) {
    /** One bit for each cell it covers. */
    val cells: Int = (row until row + size.high).sumOf { r -> (col until col + size.wide).sumOf { c -> 1 shl (r * HomeGrid.SIDE + c) } }
}

/** The rules for moving widgets on 4 by 4 cells. Every answer is a page without overlaps, or null when there is no room. */
object HomeGrid {
    const val SIDE = 4

    /** Every cell [widget] can move to, with the page as it would then be. The others make room and move as little as possible. */
    fun moves(page: List<Spot>, widget: Widget): Map<Pair<Int, Int>, List<Spot>> {
        val now = page.first { it.widget == widget }
        return places(now.size).mapNotNull { (col, row) -> makeRoom(now.copy(col = col, row = row), page - now)?.let { (col to row) to it } }.toMap()
    }

    /** Every size [widget] can get, with the page as it would then be. It stays where it is if it can. */
    fun resizes(page: List<Spot>, widget: Widget): Map<Size, List<Spot>> {
        val now = page.first { it.widget == widget }
        return widget.sizes.mapNotNull { size ->
            places(size).sortedBy { (col, row) -> abs(col - now.col) + abs(row - now.row) }
                .firstNotNullOfOrNull { (col, row) -> makeRoom(Spot(widget, col, row, size), page - now) }
                ?.let { size to it }
        }.toMap()
    }

    fun add(page: List<Spot>, widget: Widget): List<Spot>? {
        if (page.any { it.widget == widget }) return page
        return widget.sizes.firstNotNullOfOrNull { size ->
            places(size).mapNotNull { (col, row) -> makeRoom(Spot(widget, col, row, size), page) }.minByOrNull { distance(page, it) }
        }
    }

    private fun places(size: Size) = (0..SIDE - size.high).flatMap { row -> (0..SIDE - size.wide).map { col -> col to row } }

    private fun distance(from: List<Spot>, to: List<Spot>) = from.sumOf { old -> to.first { it.widget == old.widget }.let { abs(it.col - old.col) + abs(it.row - old.row) } }

    /** Keeps [fixed] where it is, and finds the places for [others] that need the fewest steps. */
    private fun makeRoom(fixed: Spot, others: List<Spot>): List<Spot>? {
        if (others.none { it.cells and fixed.cells != 0 }) return others + fixed
        if ((others + fixed).sumOf { it.size.wide * it.size.high } > SIDE * SIDE) return null
        val order = others.sortedByDescending { it.size.wide * it.size.high } // the big ones are the hardest to place
        val choices = order.map { spot ->
            places(spot.size).map { (col, row) -> spot.copy(col = col, row = row) to abs(col - spot.col) + abs(row - spot.row) }.sortedBy { it.second }
        }
        var best: List<Spot>? = null
        var bestSteps = Int.MAX_VALUE
        fun place(index: Int, taken: Int, steps: Int, sofar: List<Spot>) {
            if (index == order.size) {
                best = sofar
                bestSteps = steps
                return
            }
            for ((spot, more) in choices[index]) {
                if (steps + more >= bestSteps) return
                if (spot.cells and taken == 0) place(index + 1, taken or spot.cells, steps + more, sofar + spot)
            }
        }
        place(0, fixed.cells, 0, listOf(fixed))
        return best
    }

    // --- saving ---

    fun write(page: List<Spot>) = page.joinToString(";") { "${it.widget.name},${it.col},${it.row},${it.size}" }

    /** Null when the text isn't a page this version can show. */
    fun read(text: String?): List<Spot>? {
        if (text == null) return null
        if (text.isEmpty()) return emptyList() // every widget was removed
        val page = text.split(";").map { part ->
            val words = part.split(",")
            val widget = Widget.entries.find { it.name == words[0] } ?: return null
            val size = widget.sizes.find { it.toString() == words.getOrNull(3) } ?: return null
            val col = words[1].toIntOrNull() ?: return null
            val row = words[2].toIntOrNull() ?: return null
            if (col !in 0..SIDE - size.wide || row !in 0..SIDE - size.high) return null
            Spot(widget, col, row, size)
        }
        var taken = 0
        for (spot in page) {
            if (spot.cells and taken != 0) return null
            taken = taken or spot.cells
        }
        return page.takeIf { it.distinctBy(Spot::widget).size == it.size }
    }
}
