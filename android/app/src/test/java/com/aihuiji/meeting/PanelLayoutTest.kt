package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.BarBounds
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.core.model.ServerProfile
import com.aihuiji.meeting.service.DisplayClass
import com.aihuiji.meeting.service.PanelKind
import com.aihuiji.meeting.service.PanelLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PanelLayoutTest {
    private val w = 3840
    private val h = 2160
    private val d = 2f

    @Test
    fun oneModeAtATime() {
        assertEquals(PanelKind.START, PanelLayout.visible(meetingActive = false))
        assertEquals(PanelKind.CAPTION, PanelLayout.visible(meetingActive = true))
        assertEquals(setOf(PanelKind.START), PanelLayout.windows(meetingActive = false))
        assertEquals(setOf(PanelKind.CAPTION, PanelKind.CONTROL), PanelLayout.windows(meetingActive = true))
    }

    @Test
    fun startWindowStaysFlushToTheBottomWhateverTheNavigationInset() {
        val start = PanelLayout.initialRect(PanelLayout.START, BarBounds(), w, h, d, bottomInsetPx = 120)
        assertEquals(h, start.bottom)
        // Without panelWidthPx, defaultWDp is clamped to PANEL_WIDTH_MAX_FRAC of the screen.
        val maxW = (w * PanelLayout.PANEL_WIDTH_MAX_FRAC).toInt()
        assertEquals(minOf((PanelLayout.START.defaultWDp * d).toInt(), maxW), start.width)
        assertEquals((PanelLayout.START.defaultHDp * d).toInt(), start.height)
    }

    @Test
    fun captionBarUsesAdaptivePanelWidthAndSitsAboveTheNavigationBar() {
        val nav = 120
        val panelPx = 691 * 2
        val bar = PanelLayout.initialRect(
            PanelLayout.CAPTION, BarBounds(), w, h, d, bottomInsetPx = nav, panelWidthPx = panelPx,
        )
        assertEquals(panelPx, bar.width)
        assertEquals(200 * 2, bar.height)
        assertEquals((w - bar.width) / 2, bar.left)
        assertEquals(h - nav - PanelLayout.CAPTION_NAV_GAP_DP * 2, bar.bottom)
    }

    @Test
    fun fullscreenCaptionKeepsSourceDominantAndIndependentOfResolution() {
        val frac = PanelLayout.fullscreenSourceFraction()
        assertTrue(frac > 0.5f && frac < 0.6f)
        // Same composition on tablet 1920×1080 and 4K wall — fractions, not fixed px.
        assertEquals(PanelLayout.fullscreenSourceWeight() / PanelLayout.fullscreenTranslationWeight(), 1.12f, 0.001f)
        assertTrue(PanelLayout.CAPTION.maxHFraction < 1f) // floating bar stays capped; fullscreen is a separate mode
    }

    @Test
    fun captionRowPresetsScaleHeightWithoutClippingBilingualPairs() {
        val sizeSp = 34
        val h2 = PanelLayout.captionBarHeightDp(2, sizeSp, bilingual = true)
        val h4 = PanelLayout.captionBarHeightDp(4, sizeSp, bilingual = true)
        val h6 = PanelLayout.captionBarHeightDp(6, sizeSp, bilingual = true)
        val h8 = PanelLayout.captionBarHeightDp(8, sizeSp, bilingual = true)
        assertTrue(h2 in 160f..220f)
        assertTrue(h4 > h2 + 40f)
        assertTrue(h6 > h4 + 40f)
        assertTrue(h8 > h6 + 40f)
        // Forced height overrides saved free-resize height but keeps drag x/y when it still fits.
        val maxW = (w * PanelLayout.PANEL_WIDTH_MAX_FRAC).toInt()
        val forced = PanelLayout.captionBarHeightPx(6, sizeSp, bilingual = true, density = d, screenH = h)
        val savedTop = 900
        val saved = BarBounds(200, savedTop, maxW, 300)
        val r = PanelLayout.initialRect(
            PanelLayout.CAPTION, saved, w, h, d, forcedHeightPx = forced,
        )
        assertEquals(200, r.left)
        assertEquals(savedTop, r.top)
        assertEquals(forced, r.height)
        assertEquals(maxW, r.width)
        // If the taller preset would overflow the bottom, top is clamped (position kept as far as possible).
        val low = PanelLayout.initialRect(
            PanelLayout.CAPTION, BarBounds(200, h - 100, maxW, 300), w, h, d, forcedHeightPx = forced,
        )
        assertEquals(h - forced, low.top)
        assertEquals(forced, low.height)
    }

    @Test
    fun orbWindowSitsAtTheRightEdgeAndTheRadialMenuFitsAroundIt() {
        val orb = PanelLayout.controlRect(BarBounds(), w, h, d)
        assertEquals(PanelLayout.ORB_WINDOW_DP * 2, orb.width)
        assertEquals(PanelLayout.ORB_WINDOW_DP * 2, orb.height)
        assertEquals(w - PanelLayout.ORB_MARGIN_RIGHT_DP * 2, orb.right)
        assertTrue(orb.left >= PanelLayout.RADIAL_EXT_LEFT_DP * 2)
        assertTrue(orb.top >= PanelLayout.RADIAL_EXT_TOP_DP * 2)
        assertTrue(orb.bottom + PanelLayout.RADIAL_EXT_BOTTOM_DP * 2 <= h)
    }

    @Test
    fun orbRestoresItsPositionKeepsRoomForTheMenuAndIgnoresTheOldPanelShape() {
        val size = PanelLayout.ORB_WINDOW_DP * 2
        val moved = PanelLayout.controlRect(BarBounds(1200, 900, size, size), w, h, d)
        assertEquals(1200, moved.left)
        assertEquals(900, moved.top)
        val corner = PanelLayout.controlRect(BarBounds(0, 0, size, size), w, h, d)
        assertEquals(PanelLayout.RADIAL_EXT_LEFT_DP * 2, corner.left)
        assertEquals(PanelLayout.RADIAL_EXT_TOP_DP * 2, corner.top)
        val off = PanelLayout.controlRect(BarBounds(w, h, size, size), w, h, d)
        assertTrue(off.right <= w && off.bottom + PanelLayout.RADIAL_EXT_BOTTOM_DP * 2 <= h)
        val old = PanelLayout.controlRect(BarBounds(200, 300, 278 * 2, 208 * 2), w, h, d)
        assertEquals(w - PanelLayout.ORB_MARGIN_RIGHT_DP * 2, old.right)
    }

    @Test
    fun placeSavedByTheMidScreenVersionIsIgnored() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val old = """{"startBar":{"x":100,"y":500,"w":2360,"h":720}}"""
        val s = json.decodeFromString(AppSettings.serializer(), old)
        assertTrue(!s.startDock.isSet)
        val r = PanelLayout.initialRect(PanelLayout.START, s.startDock, w, h, d)
        assertEquals(h, r.bottom)
    }

    @Test
    fun savedBoundsAreClampedPerWindow() {
        val tiny = PanelLayout.initialRect(PanelLayout.START, BarBounds(10, 10, 100, 100), w, h, d)
        assertEquals((PanelLayout.START.minWDp * d).toInt(), tiny.width)
        assertEquals((PanelLayout.START.minHDp * d).toInt(), tiny.height)
        val off = PanelLayout.initialRect(PanelLayout.CAPTION, BarBounds(w, h, 2000, 600), w, h, d)
        assertTrue(off.right <= w && off.bottom <= h && off.left >= 0 && off.top >= 0)
    }

    @Test
    fun windowsRememberTheirPlaceIndependently() {
        val s = AppSettings(startDock = BarBounds(100, 200, 2400, 700), captionDock = BarBounds(0, 1400, 3200, 700))
        val start = PanelLayout.initialRect(PanelLayout.START, s.startDock, w, h, d)
        val captions = PanelLayout.initialRect(PanelLayout.CAPTION, s.captionDock, w, h, d)
        assertEquals(100, start.left)
        assertEquals(200, start.top)
        assertEquals(1400, captions.top)
        val moved = s.copy(startDock = BarBounds(900, 900, 2400, 700))
        assertEquals(s.captionDock, moved.captionDock)
    }

    @Test
    fun backendReadinessDrivesTheGreenDot() {
        val demo = ServerProfile(id = "e", kind = ProfileKind.PRIVATE_CLOUD, demoBackend = true)
        assertTrue(demo.isReady { false })
        val onPrem = demo.copy(demoBackend = false)
        assertTrue(!onPrem.isReady { true })
        val configured = onPrem.copy(baseUrl = "https://sch900s.corp.local:8443")
        assertTrue(!configured.isReady { false })
        assertTrue(configured.isReady { it == SecretSlot.TOKEN })
        val cloud = ServerProfile(id = "c", kind = ProfileKind.PUBLIC_CLOUD, demoBackend = false, appId = "1250000000")
        assertTrue(!cloud.isReady { it == SecretSlot.API_KEY })
        assertTrue(cloud.isReady { true })
        assertTrue(!cloud.copy(appId = "").isReady { true })
    }

    /** dpi that makes a 3840×2160 panel report the given diagonal inches. */
    private fun dpiForDiagonal(inches: Float): Float =
        hypot(3840.0, 2160.0).toFloat() / inches

    @Test
    fun tablet101UsesAboutEightyPercentWidth() {
        // 1920×1200 @ 240 dpi ≈ 10.1" class; widthDp = 1280 → 80% = 1024.
        val s = PanelLayout.resolveOverlay(1920, 1200, 1.5f, 240f, 240f)
        assertEquals(DisplayClass.TABLET, s.displayClass)
        assertEquals(1024f, s.panelWidthDp, 0.5f)
        assertEquals(0.80f, s.panelWidthDp / s.widthDp, 0.01f)
        assertTrue(s.orbSizePx / 1.5f in PanelLayout.ORB_TRUE_DP_MIN..PanelLayout.ORB_TRUE_DP_MAX)
        // Chrome density is an extra 0.8× on top of panel scale so overall chrome is not oversized.
        assertEquals(s.scale * PanelLayout.BOSS_CHROME_DENSITY_FACTOR, s.overlayDensity / 1.5f, 0.001f)
    }

    @Test
    fun tabletLike1920x1080At160dpiIsEightyPercent() {
        val s = PanelLayout.resolveOverlay(1920, 1080, 1f, 160f, 160f)
        assertEquals(DisplayClass.TABLET, s.displayClass)
        // 80% of 1920 = 1536.
        assertEquals(1536f, s.panelWidthDp, 0.5f)
        assertEquals(0.80f, s.panelWidthDp / 1920f, 0.005f)
    }

    @Test
    fun fourKDoubleDensityAlsoEightyPercentOf1920Dp() {
        // Emulator-style xdpi=densityDpi yields ~13.8" for 4K@2× — treated as absurd; fall back to large class.
        val raw = PanelLayout.diagonalInches(3840, 2160, 320f, 320f)
        assertTrue(raw != null && raw < 55f)
        val s = PanelLayout.resolveOverlay(3840, 2160, 2f, 320f, 320f)
        assertNull(s.diagonalInches)
        assertEquals(DisplayClass.LARGE_SCREEN, s.displayClass)
        // Same 1920 dp width → same 80% = 1536 (no diagonal shrink).
        assertEquals(1536f, s.panelWidthDp, 0.5f)
        assertEquals(0.80f, s.panelWidthDp / 1920f, 0.005f)
    }

    @Test
    fun g1ClassPanelsShareTheSameEightyPercentWidth() {
        val d65 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(65f), dpiForDiagonal(65f))
        val d75 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(75f), dpiForDiagonal(75f))
        val d86 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(86f), dpiForDiagonal(86f))
        val d98 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(98f), dpiForDiagonal(98f))

        assertEquals(DisplayClass.LARGE_SCREEN, d65.displayClass)
        assertEquals(65f, d65.diagonalInches!!, 0.2f)
        assertEquals(98f, d98.diagonalInches!!, 0.2f)

        // Width is a screen fraction, identical on 65–98 (no 65/diagonal shrink).
        for (s in listOf(d65, d75, d86, d98)) {
            assertEquals(1536f, s.panelWidthDp, 0.5f)
            assertEquals(0.80f, s.panelWidthDp / 1920f, 0.005f)
        }
        assertEquals(d65.panelWidthDp, d98.panelWidthDp, 0.01f)
    }

    @Test
    fun orbAndRadialStayNoLargerThanPreviousAdaptivePack() {
        val s = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(65f), dpiForDiagonal(65f))
        assertEquals(1536f, s.panelWidthDp, 0.5f)
        assertEquals(s.panelWidthDp / PanelLayout.PRE08_PANEL_WIDTH_DP, s.scale, 0.001f)
        // Previous adaptive panel on this display was 36%×1920 = 691.2 → control scale capped there.
        val legacy = PanelLayout.legacyAdaptivePanelWidthDp(DisplayClass.LARGE_SCREEN, 1920f, 65f)
        assertEquals(691.2f, legacy, 1f)
        assertEquals(legacy / PanelLayout.PRE08_PANEL_WIDTH_DP, s.controlScale, 0.001f)
        assertTrue(s.controlScale < s.scale)
        val orbTrue = s.orbSizePx / 2f
        val expectedOrb = (PanelLayout.PRE08_ORB_WINDOW_DP * s.controlScale).coerceIn(80f, 120f)
        assertEquals(expectedOrb, orbTrue, 0.6f)
        // Hits the 80 dp floor — same as the previous adaptive pack, not enlarged toward 120–160.
        assertEquals(80f, orbTrue, 0.6f)
    }

    @Test
    fun tabletOrbAlsoCappedToLegacyAdaptiveSize() {
        val s = PanelLayout.resolveOverlay(1920, 1200, 1.5f, 240f, 240f)
        assertEquals(1024f, s.panelWidthDp, 0.5f)
        val legacy = PanelLayout.legacyAdaptivePanelWidthDp(DisplayClass.TABLET, 1280f, null)
        assertEquals(640f, legacy, 0.5f)
        assertEquals(legacy / PanelLayout.PRE08_PANEL_WIDTH_DP, s.controlScale, 0.001f)
        assertEquals(80f, s.orbSizePx / 1.5f, 0.6f)
    }
}
