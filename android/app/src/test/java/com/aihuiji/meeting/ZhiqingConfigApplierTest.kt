package com.aihuiji.meeting

import com.aihuiji.meeting.integration.InMemoryZhiqingManagedStore
import com.aihuiji.meeting.integration.ZhiqingApplyResponse
import com.aihuiji.meeting.integration.ZhiqingConfigApplier
import com.aihuiji.meeting.integration.ZhiqingProtocol
import com.aihuiji.meeting.integration.ZhiqingStatusResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Pure unit tests for 智擎 apply/clear/idempotency/stale/scope — no secrets logged, no Keystore.
 */
class ZhiqingConfigApplierTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }
    private lateinit var store: InMemoryZhiqingManagedStore
    private lateinit var applier: ZhiqingConfigApplier
    private var projected = 0
    private var unprojected = 0

    @Before
    fun setUp() {
        store = InMemoryZhiqingManagedStore()
        projected = 0
        unprojected = 0
        applier = ZhiqingConfigApplier(
            managed = store,
            project = { _, _ -> projected++ },
            unproject = { unprojected++ },
        )
    }

    @Test
    fun status_unmanagedByDefault() {
        val status = json.decodeFromString(ZhiqingStatusResponse.serializer(), applier.statusJson())
        assertEquals(listOf(1), status.supportedProtocolVersions)
        assertEquals(ZhiqingProtocol.State.UNMANAGED, status.state)
        assertNull(status.appliedScope)
        assertNull(status.appliedVersion)
    }

    @Test
    fun apply_publicCloud_set_then_idempotent() {
        val body = publicSet(scope = "binding-a", version = 12)
        val first = decode(applier.applyJson(body))
        assertEquals(ZhiqingProtocol.Code.APPLIED, first.code)
        assertEquals("binding-a", first.appliedScope)
        assertEquals(12, first.appliedVersion)
        assertEquals(1, projected)

        val second = decode(applier.applyJson(body))
        assertEquals(ZhiqingProtocol.Code.ALREADY_APPLIED, second.code)
        assertEquals(1, projected)

        val status = json.decodeFromString(ZhiqingStatusResponse.serializer(), applier.statusJson())
        assertEquals(ZhiqingProtocol.State.MANAGED, status.state)
        assertEquals(12, status.appliedVersion)
    }

    @Test
    fun apply_sameVersion_contentChange_invalidConfig() {
        applier.applyJson(publicSet("binding-a", 12))
        val changed = publicSet("binding-a", 12, appId = "1111111111")
        val res = decode(applier.applyJson(changed))
        assertEquals(ZhiqingProtocol.Code.INVALID_CONFIG, res.code)
        assertEquals(12, store.read().active?.version)
    }

    @Test
    fun apply_stale_lowerVersion() {
        applier.applyJson(publicSet("binding-a", 12))
        val res = decode(applier.applyJson(publicSet("binding-a", 11)))
        assertEquals(ZhiqingProtocol.Code.STALE, res.code)
        assertEquals(12, res.appliedVersion)
    }

    @Test
    fun apply_scopeMismatch_withoutClear() {
        applier.applyJson(publicSet("binding-a", 12))
        val res = decode(applier.applyJson(publicSet("binding-b", 1)))
        assertEquals(ZhiqingProtocol.Code.SCOPE_MISMATCH, res.code)
        assertEquals("binding-a", res.appliedScope)
    }

    @Test
    fun clear_then_lateSet_isStale_and_idempotentClear() {
        applier.applyJson(publicSet("binding-a", 12))
        val cleared = decode(applier.applyJson(clear("binding-a", 14)))
        assertEquals(ZhiqingProtocol.Code.APPLIED, cleared.code)
        assertNull(cleared.appliedScope)
        assertNull(cleared.appliedVersion)
        assertEquals(1, unprojected)

        val late = decode(applier.applyJson(publicSet("binding-a", 12)))
        assertEquals(ZhiqingProtocol.Code.STALE, late.code)

        val again = decode(applier.applyJson(clear("binding-a", 14)))
        assertEquals(ZhiqingProtocol.Code.ALREADY_APPLIED, again.code)

        val status = json.decodeFromString(ZhiqingStatusResponse.serializer(), applier.statusJson())
        assertEquals(ZhiqingProtocol.State.UNMANAGED, status.state)
    }

    @Test
    fun clear_oldScope_whileNewActive_doesNotTouchCurrent() {
        applier.applyJson(publicSet("binding-a", 12))
        applier.applyJson(clear("binding-a", 13))
        applier.applyJson(publicSet("binding-b", 1))
        val res = decode(applier.applyJson(clear("binding-a", 14)))
        assertEquals(ZhiqingProtocol.Code.APPLIED, res.code)
        assertEquals("binding-b", res.appliedScope)
        assertEquals(1, res.appliedVersion)
        assertEquals(ZhiqingProtocol.State.MANAGED,
            json.decodeFromString(ZhiqingStatusResponse.serializer(), applier.statusJson()).state)
    }

    @Test
    fun unsupported_protocol() {
        val res = decode(
            applier.applyJson(
                """{"protocolVersion":99,"operation":"clear","scope":"x","version":1}""",
            ),
        )
        assertEquals(ZhiqingProtocol.Code.UNSUPPORTED_PROTOCOL, res.code)
    }

    @Test
    fun invalid_missingCredentials() {
        val res = decode(
            applier.applyJson(
                """
                {
                  "protocolVersion":1,
                  "operation":"set",
                  "scope":"binding-a",
                  "version":1,
                  "profile":{"id":"p","kind":"public_cloud","provider":"tencent","appId":"1"},
                  "credentials":{}
                }
                """.trimIndent(),
            ),
        )
        assertEquals(ZhiqingProtocol.Code.INVALID_CONFIG, res.code)
    }

    @Test
    fun privateCloud_sch900s1_accepted() {
        val body = privateSet("binding-p", 3)
        val res = decode(applier.applyJson(body))
        assertEquals(ZhiqingProtocol.Code.APPLIED, res.code)
        val active = store.read().active!!
        assertEquals(com.aihuiji.meeting.core.model.ProfileKind.PRIVATE_CLOUD, active.profile.kind)
        assertEquals(com.aihuiji.meeting.core.model.ModelProvider.SCH900S1, active.profile.provider)
        assertEquals("私有云", active.profile.displayName)
    }

    @Test
    fun storage_error_preservesPrevious() {
        applier.applyJson(publicSet("binding-a", 12))
        store.failNextCommit = true
        val res = decode(applier.applyJson(publicSet("binding-a", 13)))
        assertEquals(ZhiqingProtocol.Code.STORAGE_ERROR, res.code)
        assertEquals(12, store.read().active?.version)
    }

    @Test
    fun provisionSource_auditName() {
        assertEquals("zhiqing_managed", ZhiqingProtocol.PROVISION_SOURCE)
    }

    private fun decode(raw: String) = json.decodeFromString(ZhiqingApplyResponse.serializer(), raw)

    private fun publicSet(scope: String, version: Int, appId: String = "0000000000"): String = """
        {
          "protocolVersion": 1,
          "operation": "set",
          "scope": "$scope",
          "version": $version,
          "profile": {
            "id": "example-managed-profile",
            "kind": "public_cloud",
            "provider": "tencent",
            "displayName": "公有云",
            "appId": "$appId",
            "llmBaseUrl": "https://tokenhub.tencentmaas.com/v1",
            "timeoutSec": 20
          },
          "credentials": {
            "secretId": "test-secret-id",
            "secretKey": "test-secret-key",
            "apiKey": "test-api-key"
          }
        }
    """.trimIndent()

    private fun privateSet(scope: String, version: Int): String = """
        {
          "protocolVersion": 1,
          "operation": "set",
          "scope": "$scope",
          "version": $version,
          "profile": {
            "id": "example-managed-profile",
            "kind": "private_cloud",
            "provider": "sch900s1",
            "displayName": "私有云",
            "baseUrl": "https://sch.example.invalid",
            "timeoutSec": 20
          },
          "credentials": { "accessToken": "test-access-token" }
        }
    """.trimIndent()

    private fun clear(scope: String, version: Int): String = """
        {"protocolVersion":1,"operation":"clear","scope":"$scope","version":$version}
    """.trimIndent()
}
