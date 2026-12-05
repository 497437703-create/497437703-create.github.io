package com.aihuiji.meeting.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {
    @Test
    fun parsesCanonicalName() {
        val v = AppVersion.parse("v20261202.001")!!
        assertEquals(2026, v.year)
        assertEquals(12, v.month)
        assertEquals(2, v.day)
        assertEquals(1, v.serial)
        assertEquals("v20261202.001", v.versionName)
        assertEquals(61_202_001, v.versionCode)
        val v2 = AppVersion.parse("v20261202.002")!!
        assertEquals(2, v2.serial)
        assertEquals(61_202_002, v2.versionCode)
    }

    @Test
    fun rejectsMalformed() {
        assertNull(AppVersion.parse("0.1.0-m1"))
        assertNull(AppVersion.parse("v20261202"))
        assertNull(AppVersion.parse("v20261302.001"))
        assertNull(AppVersion.parse("20261202.001"))
        assertNull(AppVersion.parse(""))
    }

    @Test
    fun comparesByDateThenSerial() {
        val a = AppVersion.parse("v20261202.001")!!
        val b = AppVersion.parse("v20261202.002")!!
        val c = AppVersion.parse("v20261203.001")!!
        assertTrue(b > a)
        assertTrue(c > b)
        assertTrue(AppVersion.isNewer("v20261202.002", "v20261202.001"))
        assertFalse(AppVersion.isNewer("v20261202.001", "v20261202.001"))
        assertFalse(AppVersion.isNewer("v20261201.999", "v20261202.001"))
    }

    @Test
    fun newerWhenLocalUnparseable() {
        assertTrue(AppVersion.isNewer("v20261202.001", "0.1.0-m1"))
    }

    @Test
    fun versionCodeFormula() {
        assertEquals(61_202_001, AppVersion(2026, 12, 2, 1).versionCode)
        assertEquals(61_202_999, AppVersion(2026, 12, 2, 999).versionCode)
        assertEquals(50_101_001, AppVersion(2025, 1, 1, 1).versionCode)
    }
}
