package com.aihuiji.meeting

import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.integration.ZhiqingApplyRequest
import com.aihuiji.meeting.integration.ZhiqingCredentialsDto
import com.aihuiji.meeting.integration.ZhiqingProfileDto
import com.aihuiji.meeting.integration.ZhiqingValidation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZhiqingValidationTest {
    @Test
    fun accepts_public_cloud_tencent() {
        val v = ZhiqingValidation.validateSet(
            ZhiqingApplyRequest(
                protocolVersion = 1,
                operation = "set",
                scope = "s",
                version = 1,
                profile = ZhiqingProfileDto(
                    id = "p1",
                    kind = "public_cloud",
                    provider = "tencent",
                    displayName = "公有云",
                    appId = "123",
                ),
                credentials = ZhiqingCredentialsDto(
                    secretId = "sid",
                    secretKey = "skey",
                    apiKey = "akey",
                ),
            ),
        )
        assertNotNull(v)
        assertEquals(ProfileKind.PUBLIC_CLOUD, v!!.profile.kind)
        assertEquals(ModelProvider.TENCENT, v.profile.provider)
        assertEquals("公有云", v.profile.displayName)
        assertTrue(v.contentHash.isNotEmpty())
    }

    @Test
    fun accepts_private_cloud_sch900s1_only() {
        val ok = ZhiqingValidation.validateSet(
            ZhiqingApplyRequest(
                protocolVersion = 1,
                operation = "set",
                scope = "s",
                version = 1,
                profile = ZhiqingProfileDto(
                    id = "p1",
                    kind = "private_cloud",
                    provider = "sch900s1",
                    displayName = "私有云",
                    baseUrl = "https://sch.example.invalid",
                ),
                credentials = ZhiqingCredentialsDto(accessToken = "tok"),
            ),
        )
        assertNotNull(ok)
        assertEquals(ModelProvider.SCH900S1, ok!!.profile.provider)

        val bad = ZhiqingValidation.validateSet(
            ZhiqingApplyRequest(
                protocolVersion = 1,
                operation = "set",
                scope = "s",
                version = 1,
                profile = ZhiqingProfileDto(
                    id = "p1",
                    kind = "private_cloud",
                    provider = "sch900s2",
                    baseUrl = "https://sch.example.invalid",
                ),
                credentials = ZhiqingCredentialsDto(accessToken = "tok"),
            ),
        )
        assertNull(bad)
    }

    @Test
    fun rejects_http_and_cross_host_llm() {
        assertNull(
            ZhiqingValidation.validateSet(
                ZhiqingApplyRequest(
                    protocolVersion = 1,
                    operation = "set",
                    scope = "s",
                    version = 1,
                    profile = ZhiqingProfileDto(
                        id = "p1",
                        kind = "private_cloud",
                        provider = "sch900s1",
                        baseUrl = "http://sch.example.invalid",
                    ),
                    credentials = ZhiqingCredentialsDto(accessToken = "tok"),
                ),
            ),
        )
        assertNull(
            ZhiqingValidation.validateSet(
                ZhiqingApplyRequest(
                    protocolVersion = 1,
                    operation = "set",
                    scope = "s",
                    version = 1,
                    profile = ZhiqingProfileDto(
                        id = "p1",
                        kind = "private_cloud",
                        provider = "sch900s1",
                        baseUrl = "https://sch.example.invalid",
                        llmBaseUrl = "https://other.example.invalid/v1",
                    ),
                    credentials = ZhiqingCredentialsDto(accessToken = "tok"),
                ),
            ),
        )
    }

    @Test
    fun sanitizes_sch_display_name_to_private_cloud_label() {
        val v = ZhiqingValidation.validateSet(
            ZhiqingApplyRequest(
                protocolVersion = 1,
                operation = "set",
                scope = "s",
                version = 1,
                profile = ZhiqingProfileDto(
                    id = "p1",
                    kind = "private_cloud",
                    provider = "sch900s1",
                    displayName = "SCH-900S1",
                    baseUrl = "https://sch.example.invalid",
                ),
                credentials = ZhiqingCredentialsDto(accessToken = "tok"),
            ),
        )
        assertEquals("私有云", v!!.profile.displayName)
    }
}
