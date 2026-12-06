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

    @Test
    fun defaultPairAdminBase_isNonEmptyHttpsOrigin() {
        // BuildConfig embeds M1 default so show-QR never asks end users to type 管理端地址.
        val raw = BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL
        assertTrue(raw.isNotBlank())
        val base = DeviceRedeemClient.normalizeBase(raw)
        assertTrue(base != null && base!!.startsWith("https://"))
    }
}
