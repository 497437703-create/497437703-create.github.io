package com.aihuiji.meeting.service

import com.aihuiji.meeting.core.model.BarBounds
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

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

/** Tablet (< ~20") vs large conference panel (>= ~55" or a 4K@2× fallback treated as the 65" class). */
enum class DisplayClass { TABLET, LARGE_SCREEN }

/**
 * Resolved overlay sizes for one display.
 * Start/caption use [overlayDensity] (scales with the 80% panel). Orb/radial use [controlDensity],
 * capped so they stay no larger than the previous adaptive pack (ee5b59f / 50%·36% clamps).
 */
data class OverlaySizing(
    val displayClass: DisplayClass,
    val diagonalInches: Float?,
    val widthDp: Float,
    val heightDp: Float,
    /** True-device-dp width of the start window and caption bar. */
    val panelWidthDp: Float,
    val panelWidthPx: Int,
    /** Scale for start/caption typography vs the pre-0.8 design panel ([PanelLayout.PRE08_PANEL_WIDTH_DP]). */
    val scale: Float,
    /** Density for start/caption ComposeViews (= deviceDensity × [scale]). */
    val overlayDensity: Float,
    /** Scale for orb/radial, capped to the previous adaptive pack. */
    val controlScale: Float,
    /** Density for the control (orb/radial) window (= deviceDensity × [controlScale]). */
    val controlDensity: Float,
    /** Orb window size in control-overlay-dp (× [controlDensity] → px). */
    val orbWindowOverlayDp: Float,
    /** Orb window size in pixels (true-device-dp orb, clamped 80–120). */
    val orbSizePx: Int,
)

object PanelLayout {
    /**
     * Pre-0.8 design defaults (mockup 1920×1080 dp). Adaptive sizing scales these down so the floating
     * panel lands near the design 560 dp band (clamped) on tablets and 65–98" walls.
     */
    const val PRE08_PANEL_WIDTH_DP = 1660f
    const val PRE08_ORB_WINDOW_DP = 136f

    val START = PanelSpec(
        minWDp = 360, minHDp = 200, defaultWDp = PRE08_PANEL_WIDTH_DP.toInt(), defaultHDp = 320,
        maxHFraction = 0.85f, defaultMaxHFraction = 0.42f, centered = false,
    )

    /**
     * 转写中 v3 content style; width follows the adaptive panel width. Default height shows ~2 caption
     * lines at the bottom (bilingual = source on top + translation below as those two lines).
     */
    val CAPTION = PanelSpec(
        minWDp = 360, minHDp = 140, defaultWDp = PRE08_PANEL_WIDTH_DP.toInt(), defaultHDp = 200,
        maxHFraction = 0.5f, defaultMaxHFraction = 0.5f, centered = false, aboveNavigation = true,
    )

    /** Fallback orb constant when sizing has not been resolved yet; runtime uses [OverlaySizing.orbWindowOverlayDp]. */
    const val ORB_WINDOW_DP = 112
    val CONTROL = PanelSpec(
        minWDp = ORB_WINDOW_DP, minHDp = ORB_WINDOW_DP, defaultWDp = ORB_WINDOW_DP, defaultHDp = ORB_WINDOW_DP,
        maxHFraction = 1f, defaultMaxHFraction = 1f, centered = false,
    )

    /** Room the radial menu needs around the collapsed orb (matches RadialV53 extents at scale 1). */
    const val RADIAL_EXT_LEFT_DP = 280
    const val RADIAL_EXT_TOP_DP = 220
    const val RADIAL_EXT_BOTTOM_DP = 200

    /** Orb centre sits near the right edge and 40% down the display. */
    const val ORB_MARGIN_RIGHT_DP = 24
    const val ORB_CENTER_Y_FRACTION = 0.4f

    /** Gap between the caption bar and the navigation bar. */
    const val CAPTION_NAV_GAP_DP = 2

    /**
     * Room above caption text for the top-right status chip (overlay-dp, matches CaptionStatusChip).
     * Kept as a constant so row-height presets clear the chip without clipping bilingual lines.
     */
    const val CAPTION_STATUS_CHIP_CLEARANCE_DP = 44f

    /** Vertical padding inside the caption LazyColumn (BarPadY × 2). */
    const val CAPTION_LIST_PAD_Y_DP = 32f

    const val DESIGN_WIDTH_DP = 1920f
    const val REFERENCE_LARGE_DIAGONAL_IN = 65f

    /** Boss intent: start window + caption bar span about 80% of the screen width on every class. */
    const val PANEL_WIDTH_FRACTION = 0.80f
    /** Floor so a tiny display still gets a usable chrome; never a tight max that fights the 80% target. */
    const val PANEL_WIDTH_MIN_DP = 360f
    /**
     * Soft ceiling for free resize (still allows a bit past 80%). Default placement uses exactly
     * [PANEL_WIDTH_FRACTION]; do not use a 0.90 “almost full” default that reads as too wide.
     */
    const val PANEL_WIDTH_MAX_FRAC = 0.85f
    /**
     * Extra shrink on Compose density so chrome (type, paddings, start controls) reads ~0.8× vs the
     * pre-0.8 design once the panel itself is already 80% wide (老板：整体偏大).
     */
    const val BOSS_CHROME_DENSITY_FACTOR = 0.80f
    /** Orb true-dp band — same as the previous adaptive pack; do not enlarge with the 80% panel. */
    const val ORB_TRUE_DP_MIN = 80f
    const val ORB_TRUE_DP_MAX = 120f
    /** Legacy adaptive (ee5b59f) fractions/clamps — used only to cap orb/radial size. */
    const val LEGACY_TABLET_WIDTH_FRACTION = 0.50f
    const val LEGACY_LARGE_WIDTH_FRACTION = 0.36f
    const val LEGACY_TABLET_WIDTH_MIN_DP = 360f
    const val LEGACY_TABLET_WIDTH_MAX_DP = 640f
    const val LEGACY_LARGE_WIDTH_MIN_DP = 480f
    const val LEGACY_LARGE_WIDTH_MAX_DP = 800f
    const val TABLET_DIAGONAL_MAX_IN = 20f
    const val LARGE_DIAGONAL_MIN_IN = 55f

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

    /**
     * Physical diagonal in inches from the display's reported dpi. Returns null when xdpi/ydpi are missing
     * or absurd (G1-class panels all report the same 1920×1080 dp, so inches are required to tell 65" from 98").
     */
    fun diagonalInches(widthPx: Int, heightPx: Int, xdpi: Float, ydpi: Float): Float? {
        if (xdpi !in DPI_SANE || ydpi !in DPI_SANE) return null
        val inches = hypot(widthPx / xdpi, heightPx / ydpi)
        return inches.takeIf { it in DIAGONAL_SANE }
    }

    private val DPI_SANE = 20f..800f
    private val DIAGONAL_SANE = 5f..120f

    /** True when the panel is a 3840×2160 (or rotated) surface at about 2× density — the G1-class 65" fallback. */
    fun isFourKDoubleDensity(widthPx: Int, heightPx: Int, density: Float): Boolean {
        val landscape = max(widthPx, heightPx) >= 3800 && min(widthPx, heightPx) >= 2100
        return landscape && density in 1.7f..2.5f
    }

    fun displayClass(diagonalInches: Float?, widthPx: Int, heightPx: Int, density: Float): DisplayClass {
        val large = (diagonalInches != null && diagonalInches >= LARGE_DIAGONAL_MIN_IN) ||
            (diagonalInches == null && isFourKDoubleDensity(widthPx, heightPx, density))
        return if (large) DisplayClass.LARGE_SCREEN else DisplayClass.TABLET
    }

    /**
     * Start-window / caption-bar width in true device dp.
     * Both tablet and large screen: exactly [PANEL_WIDTH_FRACTION] (0.80) of [widthDp] (老板：「宽度应该在80%屏宽」).
     * No 65/diagonal shrink on this width — the requested size is a fraction of the screen, the same on 65–98".
     * Light clamp only: min [PANEL_WIDTH_MIN_DP], max [PANEL_WIDTH_MAX_FRAC] of width (side margin).
     * [displayClass] / [diagonalInches] are kept for classification callers; they do not change the width.
     */
    fun panelWidthDp(
        displayClass: DisplayClass,
        widthDp: Float,
        diagonalInches: Float?,
    ): Float {
        val target = widthDp * PANEL_WIDTH_FRACTION
        val maxDp = widthDp * PANEL_WIDTH_MAX_FRAC
        return target.coerceIn(PANEL_WIDTH_MIN_DP, max(PANEL_WIDTH_MIN_DP, maxDp))
    }

    /**
     * Panel width the previous adaptive pack (ee5b59f) would have used — 50% tablet / 36%×(65/diag) large
     * with the old tight clamps. Kept only so orb/radial can be capped to that physical size.
     */
    fun legacyAdaptivePanelWidthDp(
        displayClass: DisplayClass,
        widthDp: Float,
        diagonalInches: Float?,
    ): Float = when (displayClass) {
        DisplayClass.TABLET ->
            (widthDp * LEGACY_TABLET_WIDTH_FRACTION).coerceIn(LEGACY_TABLET_WIDTH_MIN_DP, LEGACY_TABLET_WIDTH_MAX_DP)
        DisplayClass.LARGE_SCREEN -> {
            val diagonal = diagonalInches ?: REFERENCE_LARGE_DIAGONAL_IN
            (widthDp * LEGACY_LARGE_WIDTH_FRACTION * (REFERENCE_LARGE_DIAGONAL_IN / diagonal))
                .coerceIn(LEGACY_LARGE_WIDTH_MIN_DP, LEGACY_LARGE_WIDTH_MAX_DP)
        }
    }

    /**
     * Full adaptive overlay metrics for one display. Prefer real [xdpi]/[ydpi]; when those are unusable on a
     * 4K@2× surface the panel is treated as the 65" class.
     */
    fun resolveOverlay(
        widthPx: Int,
        heightPx: Int,
        density: Float,
        xdpi: Float,
        ydpi: Float,
    ): OverlaySizing {
        require(widthPx > 0 && heightPx > 0 && density > 0f)
        val widthDp = widthPx / density
        val heightDp = heightPx / density
        // Emulators often set xdpi = densityDpi; a 4K@2× surface that then reports <55" is not a real wall panel.
        val rawDiagonal = diagonalInches(widthPx, heightPx, xdpi, ydpi)
        val diagonal = if (rawDiagonal != null && isFourKDoubleDensity(widthPx, heightPx, density) &&
            rawDiagonal < LARGE_DIAGONAL_MIN_IN
        ) null else rawDiagonal
        val klass = displayClass(diagonal, widthPx, heightPx, density)
        val panelDp = panelWidthDp(klass, widthDp, diagonal)
        val scale = (panelDp / PRE08_PANEL_WIDTH_DP).coerceAtLeast(0.01f)
        // Orb/radial stay at the previous adaptive pack size (not enlarged with the 80% panel).
        val legacyPanelDp = legacyAdaptivePanelWidthDp(klass, widthDp, diagonal)
        val controlScale = min(scale, (legacyPanelDp / PRE08_PANEL_WIDTH_DP).coerceAtLeast(0.01f))
        val orbTrueDp = (PRE08_ORB_WINDOW_DP * controlScale).coerceIn(ORB_TRUE_DP_MIN, ORB_TRUE_DP_MAX)
        val orbOverlayDp = orbTrueDp / controlScale
        // Panel width stays 80% of the screen; start/caption Compose density gets an extra 0.8× so
        // type/controls are not huge. Orb/radial keep controlScale alone (already capped 80–120 true-dp).
        val chromeScale = scale * BOSS_CHROME_DENSITY_FACTOR
        return OverlaySizing(
            displayClass = klass,
            diagonalInches = diagonal,
            widthDp = widthDp,
            heightDp = heightDp,
            panelWidthDp = panelDp,
            panelWidthPx = (panelDp * density).roundToInt(),
            scale = scale,
            overlayDensity = density * chromeScale,
            controlScale = controlScale,
            controlDensity = density * controlScale,
            orbWindowOverlayDp = orbOverlayDp,
            orbSizePx = (orbTrueDp * density).roundToInt(),
        )
    }

    /**
     * Caption panel height in overlay-dp for a discrete row preset.
     * Matches [BarCaptionBlock] line metrics: source lineHeight = size×1.2, translation = (size-2)×1.38,
     * vertical block padding = size×0.8. Even row counts pack bilingual pairs (中 above EN).
     */
    fun captionBarHeightDp(
        rows: Int,
        sizeSp: Int,
        bilingual: Boolean,
    ): Float {
        val lines = rows.coerceIn(2, 8)
        val size = sizeSp.toFloat().coerceAtLeast(12f)
        val sourceLh = size * 1.2f
        val transLh = (size - 2f).coerceAtLeast(10f) * 1.38f
        val blockPad = size * 0.8f
        val content = if (bilingual) {
            val pairs = lines / 2
            val rem = lines % 2
            pairs * (blockPad + sourceLh + transLh) + if (rem > 0) (blockPad + sourceLh) else 0f
        } else {
            lines * (blockPad + sourceLh)
        }
        return CAPTION_STATUS_CHIP_CLEARANCE_DP + CAPTION_LIST_PAD_Y_DP + content
    }

    fun captionBarHeightPx(
        rows: Int,
        sizeSp: Int,
        bilingual: Boolean,
        density: Float,
        screenH: Int,
        maxHFraction: Float = CAPTION.maxHFraction,
        minHDp: Int = CAPTION.minHDp,
    ): Int {
        val hDp = captionBarHeightDp(rows, sizeSp, bilingual)
        val minH = (minHDp * density).toInt()
        val maxH = (screenH * maxHFraction).toInt().coerceAtLeast(minH)
        return (hDp * density).roundToInt().coerceIn(minH, maxH)
    }

    /**
     * Fullscreen caption reading layout: source dominates the upper region, translation the lower.
     * Fractions are resolution-agnostic so tablets and 65–98" walls share the same composition.
     */
    fun fullscreenSourceWeight(): Float = 1.12f
    fun fullscreenTranslationWeight(): Float = 1f
    fun fullscreenSourceFraction(): Float =
        fullscreenSourceWeight() / (fullscreenSourceWeight() + fullscreenTranslationWeight())

    fun initialRect(
        spec: PanelSpec,
        saved: BarBounds,
        screenW: Int,
        screenH: Int,
        density: Float,
        bottomInsetPx: Int = 0,
        panelWidthPx: Int? = null,
        /** When set (caption), height follows the row preset instead of a free-resized saved.h. */
        forcedHeightPx: Int? = null,
    ): PxRect {
        val minW = (spec.minWDp * density).toInt()
        val minH = (spec.minHDp * density).toInt()
        val maxH = (screenH * spec.maxHFraction).toInt()
        val w: Int
        val h: Int
        val x: Int
        val y: Int
        val maxW = (screenW * PANEL_WIDTH_MAX_FRAC).toInt().coerceAtLeast(minW)
        if (saved.isSet) {
            // Free resize is allowed up to PANEL_WIDTH_MAX_FRAC — never restore a near-full-bleed width.
            w = saved.w.coerceIn(minW, max(minW, maxW))
            h = (forcedHeightPx ?: saved.h).coerceIn(minH, max(minH, maxH))
            x = saved.x.coerceIn(0, max(0, screenW - w))
            // Keep drag position (top); clamp so the taller preset still fits on screen.
            y = saved.y.coerceIn(0, max(0, screenH - h))
        } else {
            val targetW = panelWidthPx ?: (spec.defaultWDp * density).toInt()
            // Default = ~80% panel width (panelWidthPx), never the old 90% soft cap.
            w = min(targetW, maxW)
            h = (forcedHeightPx
                ?: min((spec.defaultHDp * density).toInt(), (screenH * spec.defaultMaxHFraction).toInt()))
                .coerceIn(minH, max(minH, maxH))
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
    fun controlRect(
        saved: BarBounds,
        screenW: Int,
        screenH: Int,
        density: Float,
        orbWindowDp: Float = ORB_WINDOW_DP.toFloat(),
    ): PxRect {
        val size = (orbWindowDp * density).roundToInt().coerceAtLeast(1)
        // Radial extents in Compose scale with LocalOrbWindowDp / OrbWindow; keep the same factor here
        // so the close satellite is never clipped when the orb is floored to 80 true-dp.
        val extScale = (orbWindowDp / ORB_WINDOW_DP).coerceAtLeast(1f)
        val minX = (RADIAL_EXT_LEFT_DP * extScale * density).toInt()
        val minY = (RADIAL_EXT_TOP_DP * extScale * density).toInt()
        val maxY = max(minY, screenH - size - (RADIAL_EXT_BOTTOM_DP * extScale * density).toInt())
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
