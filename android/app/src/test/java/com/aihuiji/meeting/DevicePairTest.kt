package com.aihuiji.meeting

import com.aihuiji.meeting.data.DeviceRedeemClient
import com.aihuiji.meeting.data.ProvisionSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePairTest {
    @Test
    fun normalizeBase_usedForPairSession() {
        assertEquals("https://admin.example.com", DeviceRedeemClient.normalizeBase("https://admin.example.com/"))
    }

    @Test
    fun provisionSource_phonePairAuditName() {
        assertEquals("phone_pair", ProvisionSource.PHONE_PAIR.name.lowercase())
        assertTrue(ProvisionSource.QR.name.lowercase() == "qr")
    }
}
