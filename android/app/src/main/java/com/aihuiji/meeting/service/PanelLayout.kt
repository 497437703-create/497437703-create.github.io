package com.aihuiji.meeting.service

import com.aihuiji.meeting.core.model.BarBounds
import kotlin.math.max
import kotlin.math.min

/**
 * The floating windows: the start control (before a meeting), and during a meeting the opaque caption bar
 * plus the orb (with its radial menu) that floats on the right.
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

    /**
     * Density the overlay windows lay out and draw with. The mockups are 1920 design dp across the screen; the boss found
     * that too large on a 10.1" tablet and on the large panel, so the overlay is drawn at 70-80% of that
     * (never larger than 0.8 of the device density-independent size, never below 0.7 so text stays readable).
     */
    fun overlayDensity(deviceDensity: Float, screenWidthPx: Int): Float {
        val design = screenWidthPx / (DESIGN_WIDTH_DP * deviceDensity)
        return deviceDensity * (OVERLAY_SCALE * design).coerceIn(OVERLAY_SCALE_MIN, OVERLAY_SCALE)
    }

    const val DESIGN_WIDTH_DP = 1920f
    const val OVERLAY_SCALE = 0.8f
    const val OVERLAY_SCALE_MIN = 0.7f

    /** 转写中 v5.3c: the control window is the orb alone ; the radial menu grows the window around it. */
    const val ORB_WINDOW_DP = 112
    val CONTROL = PanelSpec(
        minWDp = ORB_WINDOW_DP, minHDp = ORB_WINDOW_DP, defaultWDp = ORB_WINDOW_DP, defaultHDp = ORB_WINDOW_DP,
        maxHFraction = 1f, defaultMaxHFraction = 1f, centered = false,
    )

    /** Room the radial menu (and its status chip) needs around the collapsed orb window. */
    const val RADIAL_EXT_LEFT_DP = 240
    const val RADIAL_EXT_TOP_DP = 190
    const val RADIAL_EXT_BOTTOM_DP = 130

    /** Orb centre sits 92 dp from the right edge and 40% down the display (1920 x 1080 mockup, 1 px = 1 dp). */
    const val ORB_MARGIN_RIGHT_DP = 24
    const val ORB_CENTER_Y_FRACTION = 0.4f

    /** Gap between the caption bar and the navigation bar. */
    const val CAPTION_NAV_GAP_DP = 2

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
     * The orb window keeps a fixed size. Unplaced, it sits at the right edge about 40% down; a saved position is
     * restored and kept where the radial menu still fits on screen.
     */
    fun controlRect(saved: BarBounds, screenW: Int, screenH: Int, density: Float): PxRect {
        val size = (ORB_WINDOW_DP * density).toInt()
        val minX = (RADIAL_EXT_LEFT_DP * density).toInt()
        val minY = (RADIAL_EXT_TOP_DP * density).toInt()
        val maxY = max(minY, screenH - size - (RADIAL_EXT_BOTTOM_DP * density).toInt())
        val x: Int
        val y: Int
        if (saved.isSet && saved.w == size) {
            x = saved.x.coerceIn(min(minX, max(0, screenW - size)), max(0, screenW - size))
            y = saved.y.coerceIn(minY, maxY)
        } else {
            x = screenW - (ORB_MARGIN_RIGHT_DP * density).toInt() - size
            y = ((screenH * ORB_CENTER_Y_FRACTION).toInt() - size / 2).coerceIn(minY, maxY)
        }
        return PxRect(x, y, x + size, y + size)
    }
}
