package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.data.DeviceRedeemClient
import com.aihuiji.meeting.data.ProfileImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceRedeemTest {
    @Test
    fun parseQr_extractsBaseAndTicket() {
        val p = DeviceRedeemClient.parseQrPayload(
            "https://admin.example.com/v1/device/redeem?k=abc123ticket",
        )
        assertNotNull(p)
        assertEquals("https://admin.example.com", p!!.adminBaseUrl)
        assertEquals("abc123ticket", p.ticket)
    }

    @Test
    fun parseQr_acceptsEphemeralTunnelHostFromPayload() {
        // APK must take admin base from QR — never hardcode a Cloudflare hostname.
        val p = DeviceRedeemClient.parseQrPayload(
            "https://random-words-1234.trycloudflare.com/v1/device/redeem?k=deadbeefcafebabe",
        )
        assertEquals("https://random-words-1234.trycloudflare.com", p!!.adminBaseUrl)
        assertEquals("deadbeefcafebabe", p.ticket)
    }

    @Test
    fun parseQr_plainTicketNeedsExternalBase() {
        val p = DeviceRedeemClient.parseQrPayload("Ab12Cd34Ef56")
        assertNotNull(p)
        assertEquals("", p!!.adminBaseUrl)
        assertEquals("Ab12Cd34Ef56", p.ticket)
    }

    @Test
    fun parseQr_rejectsGarbage() {
        assertNull(DeviceRedeemClient.parseQrPayload("not a qr"))
        assertNull(DeviceRedeemClient.parseQrPayload(""))
    }

    @Test
    fun normalizeBase_stripsTrailingSlash() {
        assertEquals("https://x.example", DeviceRedeemClient.normalizeBase("https://x.example/"))
        assertEquals("http://127.0.0.1:3847", DeviceRedeemClient.normalizeBase("http://127.0.0.1:3847"))
    }

    @Test
    fun parseKind_mapsPublicPrivateOnly() {
        assertEquals(ProfileKind.PUBLIC_CLOUD, ProfileImporter.parseKind("public_cloud"))
        assertEquals(ProfileKind.PRIVATE_CLOUD, ProfileImporter.parseKind("private_cloud"))
        assertEquals(ProfileKind.PUBLIC_CLOUD, ProfileImporter.parseKind("公有云"))
        assertNull(ProfileImporter.parseKind("sku-s1"))
    }

    @Test
    fun parseProvider_defaultsByKind() {
        assertEquals(ModelProvider.TENCENT, ProfileImporter.parseProvider(null, ProfileKind.PUBLIC_CLOUD))
        assertEquals(ModelProvider.SCH900S1, ProfileImporter.parseProvider(null, ProfileKind.PRIVATE_CLOUD))
        assertEquals(ModelProvider.TENCENT, ProfileImporter.parseProvider("tencent", ProfileKind.PUBLIC_CLOUD))
    }
}
