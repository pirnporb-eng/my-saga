package app.mysaga.player

import android.graphics.Bitmap

/** One thing that can be opened: a part of My Saga, or another app on the player. */
class Item(val id: String, val name: String, val icon: Bitmap, val open: () -> Unit)

/** The parts of My Saga itself. */
const val ITEM_HOME = "home"
const val ITEM_AUTO = "auto"
const val ITEM_APPS = "apps"
const val ITEM_CLOCK = "clock"
const val ITEM_CHECK = "check"
