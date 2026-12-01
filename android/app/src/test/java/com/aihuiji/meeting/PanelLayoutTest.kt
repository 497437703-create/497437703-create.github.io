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
        assertEquals((PanelLayout.START.defaultWDp * d).toInt(), start.width)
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
        assertEquals(187 * 2, bar.height)
        assertEquals((w - bar.width) / 2, bar.left)
        assertEquals(h - nav - PanelLayout.CAPTION_NAV_GAP_DP * 2, bar.bottom)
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
        val demo = ServerProfile(id = "e", kind = ProfileKind.ENTERPRISE, demoBackend = true)
        assertTrue(demo.isReady { false })
        val onPrem = demo.copy(demoBackend = false)
        assertTrue(!onPrem.isReady { true })
        val configured = onPrem.copy(baseUrl = "https://sch900s.corp.local:8443")
        assertTrue(!configured.isReady { false })
        assertTrue(configured.isReady { it == SecretSlot.TOKEN })
        val cloud = ServerProfile(id = "c", kind = ProfileKind.HUNYUAN_CLOUD, demoBackend = false, appId = "1250000000")
        assertTrue(!cloud.isReady { it == SecretSlot.API_KEY })
        assertTrue(cloud.isReady { true })
        assertTrue(!cloud.copy(appId = "").isReady { true })
    }

    /** dpi that makes a 3840×2160 panel report the given diagonal inches. */
    private fun dpiForDiagonal(inches: Float): Float =
        hypot(3840.0, 2160.0).toFloat() / inches

    @Test
    fun tablet101UsesHalfWidthClamped() {
        // 1920×1200 @ 240 dpi ≈ 10.1" class; widthDp = 1280 → 50% = 640 (at the tablet max clamp).
        val s = PanelLayout.resolveOverlay(1920, 1200, 1.5f, 240f, 240f)
        assertEquals(DisplayClass.TABLET, s.displayClass)
        assertEquals(640f, s.panelWidthDp, 0.5f)
        assertTrue(s.panelWidthDp in PanelLayout.TABLET_WIDTH_MIN_DP..PanelLayout.TABLET_WIDTH_MAX_DP)
        assertTrue(s.orbSizePx / 1.5f in PanelLayout.ORB_TRUE_DP_MIN..PanelLayout.ORB_TRUE_DP_MAX)
    }

    @Test
    fun tabletLike1920x1080At160dpi() {
        val s = PanelLayout.resolveOverlay(1920, 1080, 1f, 160f, 160f)
        assertEquals(DisplayClass.TABLET, s.displayClass)
        // 50% of 1920 = 960 → clamp to 640.
        assertEquals(640f, s.panelWidthDp, 0.5f)
        assertTrue(s.panelWidthDp in 360f..640f)
    }

    @Test
    fun fourKDoubleDensityWithoutInchesFallsBackTo65InchClass() {
        // Emulator-style xdpi=densityDpi yields ~13.8" for 4K@2× — treated as absurd; fall back to 65" class.
        val raw = PanelLayout.diagonalInches(3840, 2160, 320f, 320f)
        assertTrue(raw != null && raw < 55f)
        val s = PanelLayout.resolveOverlay(3840, 2160, 2f, 320f, 320f)
        assertNull(s.diagonalInches)
        assertEquals(DisplayClass.LARGE_SCREEN, s.displayClass)
        // 36% of 1920 × (65/65) = 691.2.
        assertEquals(691.2f, s.panelWidthDp, 1f)
        assertTrue(s.panelWidthDp in PanelLayout.LARGE_WIDTH_MIN_DP..PanelLayout.LARGE_WIDTH_MAX_DP)
    }

    @Test
    fun g1ClassPanelsShrinkWithDiagonalAndStayInClamp() {
        val d65 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(65f), dpiForDiagonal(65f))
        val d75 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(75f), dpiForDiagonal(75f))
        val d86 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(86f), dpiForDiagonal(86f))
        val d98 = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(98f), dpiForDiagonal(98f))

        assertEquals(DisplayClass.LARGE_SCREEN, d65.displayClass)
        assertEquals(65f, d65.diagonalInches!!, 0.2f)
        assertEquals(75f, d75.diagonalInches!!, 0.2f)
        assertEquals(86f, d86.diagonalInches!!, 0.2f)
        assertEquals(98f, d98.diagonalInches!!, 0.2f)

        // 65": 36% × 1920 = 691.2; larger diagonals get (65/diag) so width-dp shrinks.
        assertEquals(691.2f, d65.panelWidthDp, 1f)
        assertEquals(691.2f * 65f / 75f, d75.panelWidthDp, 1f)
        assertEquals(691.2f * 65f / 86f, d86.panelWidthDp, 1f)
        // 98": 691.2 × 65/98 ≈ 458 → clamp to 480.
        assertEquals(480f, d98.panelWidthDp, 0.5f)

        assertTrue(d98.panelWidthDp <= d86.panelWidthDp)
        assertTrue(d86.panelWidthDp <= d75.panelWidthDp)
        assertTrue(d75.panelWidthDp <= d65.panelWidthDp)

        for (s in listOf(d65, d75, d86, d98)) {
            assertTrue(s.panelWidthDp in PanelLayout.LARGE_WIDTH_MIN_DP..PanelLayout.LARGE_WIDTH_MAX_DP)
            val orbTrue = s.orbSizePx / 2f
            assertTrue(orbTrue in PanelLayout.ORB_TRUE_DP_MIN..PanelLayout.ORB_TRUE_DP_MAX)
        }
    }

    @Test
    fun panelAndOrbScaleTrackThePre08DesignWidth() {
        val s = PanelLayout.resolveOverlay(3840, 2160, 2f, dpiForDiagonal(65f), dpiForDiagonal(65f))
        assertEquals(s.panelWidthDp / PanelLayout.PRE08_PANEL_WIDTH_DP, s.scale, 0.001f)
        assertEquals(s.panelWidthDp * 2f, s.panelWidthPx.toFloat(), 1f)
        // Orb true-dp is pre-0.8 orb × scale, clamped 80–120.
        val expectedOrb = (PanelLayout.PRE08_ORB_WINDOW_DP * s.scale).coerceIn(80f, 120f)
        assertEquals(expectedOrb, s.orbSizePx / 2f, 0.6f)
    }
}
