package dev.caraalink.home

/** Two home pages to start from. Each keeps its own changes. */
enum class HomeLook(val title: String, val start: List<Spot>) {
    /** Android Auto live in a big window. */
    MAP("Map", listOf(
        Spot(Widget.MAP, 0, 0, Size(3, 3)),
        Spot(Widget.CLOCK, 3, 0, Size(1, 1)),
        Spot(Widget.SPEED, 3, 1, Size(1, 2)),
        Spot(Widget.MUSIC, 0, 3, Size(3, 1)),
        Spot(Widget.WEATHER, 3, 3, Size(1, 1)),
    )),

    /** A big clock, the weather and three cards. */
    CARDS("Cards", listOf(
        Spot(Widget.CLOCK, 0, 0, Size(3, 2)),
        Spot(Widget.WEATHER, 3, 0, Size(1, 2)),
        Spot(Widget.AUTO, 0, 2, Size(1, 2)),
        Spot(Widget.MUSIC, 1, 2, Size(2, 2)),
        Spot(Widget.SPEED, 3, 2, Size(1, 2)),
    ));

    companion object {
        fun named(name: String?) = entries.find { it.name == name } ?: MAP
    }
}
