package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.BarBounds
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.core.model.ServerProfile
import com.aihuiji.meeting.service.PanelKind
import com.aihuiji.meeting.service.PanelLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun captionBarIsTheMockupSizeAndSitsAboveTheNavigationBar() {
        val nav = 120
        val bar = PanelLayout.initialRect(PanelLayout.CAPTION, BarBounds(), w, h, d, bottomInsetPx = nav)
        assertEquals(1610 * 2, bar.width)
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

    @Test
    fun overlayScalesContinuouslyFromTabletToWallPanel() {
        // ~10" tablet 1920×1200 @ 240 dpi: shortest 800 dp; width soft-cap wins → ~0.54.
        assertEquals(0.54f, PanelLayout.overlayScale(1.5f, 1920, 1200), 0.02f)
        // Design reference 3840×2160 @ 320 dpi: shortest 1080 dp → 0.62.
        assertEquals(0.62f, PanelLayout.overlayScale(2f, 3840, 2160), 0.001f)
        assertEquals(1.24f, PanelLayout.overlayDensity(2f, 3840, 2160), 0.002f)
        // Large 4K wall @ 160 dpi: shortest 2160 dp → floor 0.45.
        assertEquals(0.45f, PanelLayout.overlayScale(1f, 3840, 2160), 0.001f)
        // Mid conference panel ~75" 4K @ ~213 dpi (density ≈ 1.33): shortest ≈ 1624 dp → ~0.48.
        assertEquals(0.483f, PanelLayout.overlayScale(1.33f, 3840, 2160), 0.02f)
        // Never above SCALE_MAX or below SCALE_MIN.
        assertTrue(PanelLayout.overlayScale(3f, 9000, 5000) <= PanelLayout.SCALE_MAX + 0.001f)
        assertTrue(PanelLayout.overlayScale(1f, 3840, 2160) >= PanelLayout.SCALE_MIN - 0.001f)
    }

    @Test
    fun shortestSideBucketsAreMonotoneAndLerp() {
        assertEquals(0.88f, PanelLayout.scaleForShortestDp(720f), 0.001f)
        assertEquals(0.72f, PanelLayout.scaleForShortestDp(900f), 0.001f)
        assertEquals(0.62f, PanelLayout.scaleForShortestDp(1080f), 0.001f)
        assertEquals(0.52f, PanelLayout.scaleForShortestDp(1350f), 0.001f)
        assertEquals(0.46f, PanelLayout.scaleForShortestDp(1800f), 0.001f)
        assertEquals(0.45f, PanelLayout.scaleForShortestDp(2160f), 0.001f)
        // Midpoint between 900 and 1080.
        assertEquals(0.67f, PanelLayout.scaleForShortestDp(990f), 0.001f)
        // Outside the anchors clamps to the end buckets.
        assertEquals(0.88f, PanelLayout.scaleForShortestDp(500f), 0.001f)
        assertEquals(0.45f, PanelLayout.scaleForShortestDp(4000f), 0.001f)
        // Larger shortest side → smaller or equal scale.
        assertTrue(PanelLayout.scaleForShortestDp(800f) > PanelLayout.scaleForShortestDp(1600f))
    }

    @Test
    fun defaultStartWindowStaysInsideTheWidthBand() {
        fun fraction(density: Float, w: Int, h: Int): Float {
            val s = PanelLayout.overlayScale(density, w, h)
            val widthDp = w / density
            return PanelLayout.START.defaultWDp * s / widthDp
        }
        // Tablet and design reference stay inside the soft band (or just under the max after the width cap).
        assertTrue(fraction(1.5f, 1920, 1200) in 0.50f..0.72f)
        assertTrue(fraction(2f, 3840, 2160) in 0.50f..0.72f)
        // Wall panel: physically smaller chrome, so the width fraction may drop below the soft min — that is intended.
        assertTrue(fraction(1f, 3840, 2160) < PanelLayout.START_WIDTH_FRAC_MIN)
    }
}
