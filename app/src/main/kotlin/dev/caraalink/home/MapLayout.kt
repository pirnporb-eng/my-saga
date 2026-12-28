package dev.caraalink.home

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import app.mysaga.looks.dp

/** The map in the shape of the car's screen with a bar below it, and a column of cards on the right. */
@SuppressLint("ViewConstructor")
class MapLayout(context: Context, private val map: View, private val bar: View, private val side: View) : ViewGroup(context) {
    private val gap = context.dp(16)

    init {
        clipChildren = false
        listOf(map, bar, side).forEach(::addView)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(width, height)
        val screen = resources.displayMetrics
        val mapWidth = mapWidth(width - gap - context.dp(SIDE), height - gap - context.dp(BAR), screen.widthPixels, screen.heightPixels)
        val mapHeight = mapWidth * screen.heightPixels / screen.widthPixels
        map.measure(exactly(mapWidth), exactly(mapHeight))
        bar.measure(exactly(mapWidth), exactly(height - gap - mapHeight))
        side.measure(exactly(width - gap - mapWidth), exactly(height))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        map.layout(0, 0, map.measuredWidth, map.measuredHeight)
        bar.layout(0, map.measuredHeight + gap, bar.measuredWidth, b - t)
        side.layout(r - l - side.measuredWidth, 0, r - l, b - t)
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    companion object {
        private const val SIDE = 226 // the least the cards need
        private const val BAR = 112

        /** As wide as there is room for, unless it would then get too high. */
        internal fun mapWidth(roomWide: Int, roomHigh: Int, screenWidth: Int, screenHeight: Int) =
            minOf(roomWide, roomHigh * screenWidth / screenHeight)
    }
}
