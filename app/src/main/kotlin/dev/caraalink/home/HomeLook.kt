package dev.caraalink.home

/** How the first page is arranged. */
enum class HomeLook(val title: String) {
    /** Android Auto live in a big window. */
    MAP("Map"),

    /** A big clock, the weather and three cards. */
    CARDS("Cards");

    companion object {
        fun named(name: String?) = entries.find { it.name == name } ?: MAP
    }
}
