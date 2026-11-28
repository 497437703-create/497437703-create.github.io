package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.BarBounds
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
    fun startWindowFloatsMidScreenAndCaptionsDockToBottom() {
        val start = PanelLayout.initialRect(PanelLayout.START, BarBounds(), w, h, d)
        val captions = PanelLayout.initialRect(PanelLayout.CAPTION, BarBounds(), w, h, d)
        assertEquals((h - start.height) / 2, start.top)
        assertEquals(h, captions.bottom)
        assertNotEquals(start, captions)
        assertTrue(start.width < captions.width)
        assertEquals((w - start.width) / 2, start.left)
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
        val s = AppSettings(startBar = BarBounds(100, 200, 2400, 700), captionBar = BarBounds(0, 1400, 3200, 700))
        val start = PanelLayout.initialRect(PanelLayout.START, s.startBar, w, h, d)
        val captions = PanelLayout.initialRect(PanelLayout.CAPTION, s.captionBar, w, h, d)
        assertEquals(100, start.left)
        assertEquals(200, start.top)
        assertEquals(1400, captions.top)
        val moved = s.copy(startBar = BarBounds(900, 900, 2400, 700))
        assertEquals(s.captionBar, moved.captionBar)
    }
}
