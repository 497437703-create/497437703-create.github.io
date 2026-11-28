package com.aihuiji.meeting.service

import com.aihuiji.meeting.core.model.BarBounds
import kotlin.math.max
import kotlin.math.min

/** The two independent floating windows: the start control (before a meeting) and the live captions. */
enum class PanelKind { START, CAPTION }

data class PxRect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
}

data class PanelSpec(
    val minWDp: Int,
    val minHDp: Int,
    val defaultWDp: Int,
    val defaultHDp: Int,
    val maxHFraction: Float,
    val defaultMaxHFraction: Float,
    /** Where it first appears: the start window floats mid-screen, the caption window is docked to the bottom. */
    val centered: Boolean,
)

object PanelLayout {
    val START = PanelSpec(minWDp = 720, minHDp = 300, defaultWDp = 1180, defaultHDp = 360, maxHFraction = 0.85f, defaultMaxHFraction = 0.5f, centered = true)
    val CAPTION = PanelSpec(minWDp = 900, minHDp = 260, defaultWDp = 1660, defaultHDp = 360, maxHFraction = 0.85f, defaultMaxHFraction = 0.42f, centered = false)

    fun spec(kind: PanelKind) = if (kind == PanelKind.START) START else CAPTION

    /** Exactly one of the two windows is on screen: captions while a meeting runs, the start control otherwise. */
    fun visible(meetingActive: Boolean): PanelKind = if (meetingActive) PanelKind.CAPTION else PanelKind.START

    fun initialRect(spec: PanelSpec, saved: BarBounds, screenW: Int, screenH: Int, density: Float): PxRect {
        val minW = (spec.minWDp * density).toInt()
        val minH = (spec.minHDp * density).toInt()
        val maxH = (screenH * spec.maxHFraction).toInt()
        val w: Int
        val h: Int
        val x: Int
        val y: Int
        if (saved.isSet) {
            w = saved.w.coerceIn(minW, max(minW, screenW))
            h = saved.h.coerceIn(minH, max(minH, maxH))
            x = saved.x.coerceIn(0, max(0, screenW - w))
            y = saved.y.coerceIn(0, max(0, screenH - h))
        } else {
            w = min((spec.defaultWDp * density).toInt(), (screenW * 0.9f).toInt())
            h = min((spec.defaultHDp * density).toInt(), (screenH * spec.defaultMaxHFraction).toInt())
            x = (screenW - w) / 2
            y = if (spec.centered) (screenH - h) / 2 else screenH - h
        }
        return PxRect(x, y, x + w, y + h)
    }
}
