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
     * Density the overlay windows (start, caption, orb, radial) lay out and draw with.
     *
     * The mockups assume a 1920×1080 design dp canvas (4K@320 dpi). Real deployments span ~10" tablets through
     * 65–98" 4K conference panels, so the overlay scale is continuous and driven by the shorter side in dp,
     * then soft-capped so the default start window stays within [START_WIDTH_FRAC_MIN, START_WIDTH_FRAC_MAX]
     * of the screen width. Clamped to [SCALE_MIN, SCALE_MAX] so text stays readable and wall panels never
     * get an oversized chrome.
     */
    fun overlayDensity(deviceDensity: Float, screenWidthPx: Int, screenHeightPx: Int): Float =
        deviceDensity * overlayScale(deviceDensity, screenWidthPx, screenHeightPx)

    /** Scale multiplier applied on top of the device density (1f = mockup size at that density). */
    fun overlayScale(deviceDensity: Float, screenWidthPx: Int, screenHeightPx: Int): Float {
        require(deviceDensity > 0f && screenWidthPx > 0 && screenHeightPx > 0)
        val widthDp = screenWidthPx / deviceDensity
        val heightDp = screenHeightPx / deviceDensity
        val shortestDp = min(widthDp, heightDp)
        val byShort = scaleForShortestDp(shortestDp)
        // Soft cap: keep the default start window from spanning more than START_WIDTH_FRAC_MAX of the width.
        val byWidth = START_WIDTH_FRAC_MAX * widthDp / START.defaultWDp
        return min(byShort, byWidth).coerceIn(SCALE_MIN, SCALE_MAX)
    }

    /** Piecewise-linear continuous curve: shortest side (dp) → scale. */
    fun scaleForShortestDp(shortestDp: Float): Float {
        if (shortestDp <= SCALE_BUCKETS.first().first) return SCALE_BUCKETS.first().second
        if (shortestDp >= SCALE_BUCKETS.last().first) return SCALE_BUCKETS.last().second
        for (i in 0 until SCALE_BUCKETS.lastIndex) {
            val (aDp, aScale) = SCALE_BUCKETS[i]
            val (bDp, bScale) = SCALE_BUCKETS[i + 1]
            if (shortestDp in aDp..bDp) {
                val t = (shortestDp - aDp) / (bDp - aDp)
                return aScale + t * (bScale - aScale)
            }
        }
        return SCALE_BUCKETS.last().second
    }

    /** Design canvas width used by the mockups (4K@320 dpi → 1920 dp). */
    const val DESIGN_WIDTH_DP = 1920f

    /** Floor / ceiling for the overlay scale multiplier. */
    const val SCALE_MIN = 0.45f
    const val SCALE_MAX = 0.90f

    /** Soft band for the default start window as a fraction of screen width. */
    const val START_WIDTH_FRAC_MIN = 0.52f
    const val START_WIDTH_FRAC_MAX = 0.70f

    /**
     * Shortest-side anchors (dp → scale). Covers ~10" tablets (~800–900) through the design reference
     * (1080) and large 4K walls (1350–2160+).
     */
    val SCALE_BUCKETS: List<Pair<Float, Float>> = listOf(
        720f to 0.88f,
        900f to 0.72f,
        1080f to 0.62f,
        1350f to 0.52f,
        1800f to 0.46f,
        2160f to 0.45f,
    )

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
