package com.aihuiji.meeting.service

import com.aihuiji.meeting.core.model.BarBounds
import kotlin.math.max
import kotlin.math.min

/**
 * The floating windows: the start control (before a meeting), and during a meeting the opaque caption bar
 * plus the small control panel that floats on the right.
 */
enum class PanelKind { START, CAPTION, CONTROL }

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
    /** Where it first appears: the start and caption windows are docked to the bottom of the display. */
    val centered: Boolean,
    /** Docks above the system navigation bar / taskbar instead of behind it. */
    val aboveNavigation: Boolean = false,
)

object PanelLayout {
    val START = PanelSpec(minWDp = 720, minHDp = 260, defaultWDp = 1660, defaultHDp = 320, maxHFraction = 0.85f, defaultMaxHFraction = 0.42f, centered = false)

    /** 转写中 v3: 1610 × 187 caption bar (1920 × 1080 mockup, 1 mockup px = 1 dp on a 320 dpi 3840 × 2160 panel). */
    val CAPTION = PanelSpec(
        minWDp = 640, minHDp = 130, defaultWDp = 1610, defaultHDp = 187,
        maxHFraction = 0.5f, defaultMaxHFraction = 0.5f, centered = false, aboveNavigation = true,
    )

    /** 转写中 v3: control panel that floats on the right; it does not resize, it only moves. */
    val CONTROL = PanelSpec(
        minWDp = 278, minHDp = 208, defaultWDp = 278, defaultHDp = 208,
        maxHFraction = 1f, defaultMaxHFraction = 1f, centered = false,
    )

    /** Gap between the caption bar and the navigation bar, and the control panel's margin to the right edge. */
    const val CAPTION_NAV_GAP_DP = 2
    const val CONTROL_MARGIN_RIGHT_DP = 30
    const val CONTROL_MARGIN_TOP_DP = 44
    const val CONTROL_GAP_ABOVE_CAPTION_DP = 20

    fun spec(kind: PanelKind) = when (kind) {
        PanelKind.START -> START
        PanelKind.CAPTION -> CAPTION
        PanelKind.CONTROL -> CONTROL
    }

    /** Exactly one of the two modes is on screen: captions while a meeting runs, the start control otherwise. */
    fun visible(meetingActive: Boolean): PanelKind = if (meetingActive) PanelKind.CAPTION else PanelKind.START

    /** The windows that make up a mode: start control alone, or caption bar plus control panel. */
    fun windows(meetingActive: Boolean): Set<PanelKind> =
        if (meetingActive) setOf(PanelKind.CAPTION, PanelKind.CONTROL) else setOf(PanelKind.START)

    fun initialRect(spec: PanelSpec, saved: BarBounds, screenW: Int, screenH: Int, density: Float, bottomInsetPx: Int = 0): PxRect {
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
            val floor = if (spec.aboveNavigation) screenH - bottomInsetPx - (CAPTION_NAV_GAP_DP * density).toInt() else screenH
            y = if (spec.centered) (screenH - h) / 2 else floor - h
        }
        return PxRect(x, y, x + w, y + h)
    }

    /**
     * The control panel keeps a fixed size. Unplaced, it sits on the right edge, vertically centred in the
     * space above the caption bar; placed, only its position is restored.
     */
    fun controlRect(saved: BarBounds, caption: PxRect, screenW: Int, screenH: Int, density: Float): PxRect {
        val w = (CONTROL.defaultWDp * density).toInt()
        val h = (CONTROL.defaultHDp * density).toInt()
        val x: Int
        val y: Int
        if (saved.isSet) {
            x = saved.x.coerceIn(0, max(0, screenW - w))
            y = saved.y.coerceIn(0, max(0, screenH - h))
        } else {
            val top = (CONTROL_MARGIN_TOP_DP * density).toInt()
            val bottom = caption.top - (CONTROL_GAP_ABOVE_CAPTION_DP * density).toInt()
            x = screenW - (CONTROL_MARGIN_RIGHT_DP * density).toInt() - w
            y = (top + max(0, (bottom - top - h) / 2)).coerceIn(0, max(0, screenH - h))
        }
        return PxRect(x, y, x + w, y + h)
    }
}
