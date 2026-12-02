package com.aihuiji.meeting.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateManifestTest {
    @Test
    fun parsesKnownFieldsAndIgnoresUnknown() {
        val raw = """
            {
              "versionName": "v20261202.001",
              "versionCode": 61202001,
              "apkUrl": "https://example.com/app.apk",
              "sha256": "abc",
              "notes": "修复字幕",
              "minSdk": 28,
              "channel": "debug",
              "futureField": 1
            }
        """.trimIndent()
        val m = UpdateManifest.parse(raw)
        assertEquals("v20261202.001", m.versionName)
        assertEquals(61_202_001, m.versionCode)
        assertEquals("https://example.com/app.apk", m.apkUrl)
        assertEquals("abc", m.sha256)
        assertEquals("修复字幕", m.notes)
        assertEquals(28, m.minSdk)
        assertEquals(AppVersion.parse("v20261202.001"), m.parsedVersion())
        assertTrue(AppVersion.isNewer(m.versionName, "v20261201.001"))
    }
}
