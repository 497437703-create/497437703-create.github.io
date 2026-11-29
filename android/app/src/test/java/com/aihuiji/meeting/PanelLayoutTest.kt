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
    fun oneWindowAtATime() {
        assertEquals(PanelKind.START, PanelLayout.visible(meetingActive = false))
        assertEquals(PanelKind.CAPTION, PanelLayout.visible(meetingActive = true))
    }

    @Test
    fun bothWindowsDockToTheBottomAndStartMirrorsCaptionWidth() {
        val start = PanelLayout.initialRect(PanelLayout.START, BarBounds(), w, h, d)
        val captions = PanelLayout.initialRect(PanelLayout.CAPTION, BarBounds(), w, h, d)
        assertEquals(h, start.bottom)
        assertEquals(h, captions.bottom)
        assertEquals(captions.width, start.width)
        assertEquals((w - start.width) / 2, start.left)
        assertTrue(start.height <= captions.height)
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
        val s = AppSettings(startDock = BarBounds(100, 200, 2400, 700), captionBar = BarBounds(0, 1400, 3200, 700))
        val start = PanelLayout.initialRect(PanelLayout.START, s.startDock, w, h, d)
        val captions = PanelLayout.initialRect(PanelLayout.CAPTION, s.captionBar, w, h, d)
        assertEquals(100, start.left)
        assertEquals(200, start.top)
        assertEquals(1400, captions.top)
        val moved = s.copy(startDock = BarBounds(900, 900, 2400, 700))
        assertEquals(s.captionBar, moved.captionBar)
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
}
