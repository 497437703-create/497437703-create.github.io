package com.aihuiji.meeting.integration

import com.aihuiji.meeting.core.model.HunyuanDefaults
import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.core.model.ServerProfile
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.MessageDigest

@Serializable
data class ZhiqingApplyRequest(
    val protocolVersion: Int = 0,
    val operation: String = "",
    val scope: String = "",
    val version: Int = 0,
    val profile: ZhiqingProfileDto? = null,
    val credentials: ZhiqingCredentialsDto? = null,
)

@Serializable
data class ZhiqingProfileDto(
    val id: String = "",
    val kind: String = "",
    val provider: String = "",
    val displayName: String = "",
    val appId: String = "",
    val baseUrl: String = "",
    val llmBaseUrl: String = "",
    val asrPath: String = "",
    val asrModel: String = "",
    val asrEngine: String = "",
    val translationModel: String = "",
    val summaryModel: String = "",
    val timeoutSec: Int = HunyuanDefaults.TIMEOUT_SEC,
)

@Serializable
data class ZhiqingCredentialsDto(
    val secretId: String = "",
    val secretKey: String = "",
    val apiKey: String = "",
    val accessToken: String = "",
)

@Serializable
data class ZhiqingStatusResponse(
    val supportedProtocolVersions: List<Int> = listOf(ZhiqingProtocol.VERSION),
    val state: String = ZhiqingProtocol.State.UNMANAGED,
    val appliedScope: String? = null,
    val appliedVersion: Int? = null,
)

@Serializable
data class ZhiqingApplyResponse(
    val code: String,
    val appliedScope: String? = null,
    val appliedVersion: Int? = null,
)

/** Persisted Keystore-encrypted managed snapshot (secrets included; never logged). */
@Serializable
data class ZhiqingManagedRecord(
    val scope: String,
    val version: Int,
    val contentHash: String,
    val profile: ServerProfile,
    /** SecretSlot.name → value */
    val credentials: Map<String, String>,
)

@Serializable
data class ZhiqingManagedState(
    /** Active managed config; null when unmanaged. */
    val active: ZhiqingManagedRecord? = null,
    /** scope → highest cleared version (blocks stale restore). */
    val revoked: Map<String, Int> = emptyMap(),
)

data class ValidatedSet(
    val scope: String,
    val version: Int,
    val contentHash: String,
    val profile: ServerProfile,
    val credentials: Map<SecretSlot, String>,
)

object ZhiqingValidation {
    fun contentHash(profile: ServerProfile, credentials: Map<SecretSlot, String>): String {
        val credJson = buildJsonObject {
            credentials.keys.sortedBy { it.name }.forEach { slot ->
                put(slot.name, credentials[slot].orEmpty())
            }
        }
        val profileJson = buildJsonObject {
            put("id", profile.id)
            put("kind", profile.kind.name)
            put("provider", profile.provider?.name.orEmpty())
            put("displayName", profile.displayName)
            put("appId", profile.appId)
            put("baseUrl", profile.baseUrl)
            put("llmBaseUrl", profile.llmBaseUrl)
            put("asrPath", profile.asrPath)
            put("asrModel", profile.asrModel)
            put("asrEngine", profile.asrEngine)
            put("translationModel", profile.translationModel)
            put("summaryModel", profile.summaryModel)
            put("timeoutSec", profile.timeoutSec)
            put("demoBackend", profile.demoBackend)
        }
        val blob = "$profileJson|$credJson"
        return MessageDigest.getInstance("SHA-256").digest(blob.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun validateSet(req: ZhiqingApplyRequest): ValidatedSet? {
        if (req.scope.isBlank() || req.version <= 0) return null
        val dto = req.profile ?: return null
        val creds = req.credentials ?: return null
        if (dto.id.isBlank()) return null
        val kind = when (dto.kind.trim().lowercase()) {
            ZhiqingProtocol.Kind.PUBLIC_CLOUD -> ProfileKind.PUBLIC_CLOUD
            ZhiqingProtocol.Kind.PRIVATE_CLOUD -> ProfileKind.PRIVATE_CLOUD
            else -> return null
        }
        val providerWire = dto.provider.trim().lowercase()
        val provider = when {
            kind == ProfileKind.PUBLIC_CLOUD && providerWire == ZhiqingProtocol.Provider.TENCENT ->
                ModelProvider.TENCENT
            kind == ProfileKind.PRIVATE_CLOUD && providerWire == ZhiqingProtocol.Provider.SCH900S1 ->
                ModelProvider.SCH900S1
            else -> return null
        }
        val timeout = if (dto.timeoutSec > 0) dto.timeoutSec else HunyuanDefaults.TIMEOUT_SEC
        val displayName = dto.displayName.trim().ifBlank {
            when (kind) {
                ProfileKind.PUBLIC_CLOUD -> "公有云"
                ProfileKind.PRIVATE_CLOUD -> "私有云"
            }
        }
        // UI labels stay 公有云 / 私有云 only — never surface SCH-900S1 in displayName from wire.
        val safeDisplay = when {
            displayName.contains("SCH", ignoreCase = true) ->
                if (kind == ProfileKind.PRIVATE_CLOUD) "私有云" else "公有云"
            displayName.contains("S1", ignoreCase = true) && kind == ProfileKind.PRIVATE_CLOUD -> "私有云"
            else -> displayName
        }

        val secretMap = linkedMapOf<SecretSlot, String>()
        val profile = when (kind) {
            ProfileKind.PUBLIC_CLOUD -> {
                val appId = dto.appId.trim()
                val secretId = creds.secretId.trim()
                val secretKey = creds.secretKey.trim()
                val apiKey = creds.apiKey.trim()
                if (appId.isEmpty() || secretId.isEmpty() || secretKey.isEmpty() || apiKey.isEmpty()) return null
                val llm = dto.llmBaseUrl.trim().ifBlank { HunyuanDefaults.CLOUD_LLM_BASE }
                if (!isHttps(llm)) return null
                val share = dto.baseUrl.trim()
                if (share.isNotEmpty() && !isHttps(share)) return null
                secretMap[SecretSlot.SECRET_ID] = secretId
                secretMap[SecretSlot.SECRET_KEY] = secretKey
                secretMap[SecretSlot.API_KEY] = apiKey
                ServerProfile(
                    id = dto.id.trim(),
                    kind = ProfileKind.PUBLIC_CLOUD,
                    displayName = safeDisplay,
                    provider = ModelProvider.TENCENT,
                    baseUrl = share,
                    demoBackend = false,
                    llmBaseUrl = llm,
                    appId = appId,
                    asrEngine = dto.asrEngine.trim().ifBlank { HunyuanDefaults.CLOUD_ASR_ENGINE_ZH },
                    translationModel = dto.translationModel.trim().ifBlank { HunyuanDefaults.CLOUD_TRANSLATION_MODEL },
                    summaryModel = dto.summaryModel.trim().ifBlank { HunyuanDefaults.CLOUD_SUMMARY_MODEL },
                    timeoutSec = timeout,
                    isDefault = true,
                )
            }
            ProfileKind.PRIVATE_CLOUD -> {
                val baseUrl = dto.baseUrl.trim().trimEnd('/')
                val token = creds.accessToken.trim()
                if (baseUrl.isEmpty() || token.isEmpty()) return null
                if (!isHttps(baseUrl)) return null
                val llm = dto.llmBaseUrl.trim().ifBlank { "$baseUrl/v1" }.trimEnd('/')
                if (!isHttps(llm) || !sameOrigin(baseUrl, llm)) return null
                val asrPath = dto.asrPath.trim().ifBlank { HunyuanDefaults.ONPREM_ASR_PATH }
                if (!asrPath.startsWith("/")) return null
                secretMap[SecretSlot.TOKEN] = token
                ServerProfile(
                    id = dto.id.trim(),
                    kind = ProfileKind.PRIVATE_CLOUD,
                    displayName = safeDisplay,
                    provider = ModelProvider.SCH900S1,
                    baseUrl = baseUrl,
                    demoBackend = false,
                    asrPath = asrPath,
                    asrModel = dto.asrModel.trim().ifBlank { HunyuanDefaults.ONPREM_ASR_MODEL },
                    llmBaseUrl = llm,
                    translationModel = dto.translationModel.trim().ifBlank { HunyuanDefaults.ONPREM_TRANSLATION_MODEL },
                    summaryModel = dto.summaryModel.trim().ifBlank { HunyuanDefaults.ONPREM_SUMMARY_MODEL },
                    timeoutSec = timeout,
                    isDefault = true,
                )
            }
        }
        if (!profile.isReady { slot -> secretMap[slot]?.isNotBlank() == true }) return null
        return ValidatedSet(
            scope = req.scope.trim(),
            version = req.version,
            contentHash = contentHash(profile, secretMap),
            profile = profile,
            credentials = secretMap,
        )
    }

    private fun isHttps(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true)

    /** ASR/LLM paths must stay on the same gateway host. */
    private fun sameOrigin(gateway: String, other: String): Boolean {
        fun host(u: String): String {
            val noScheme = u.removePrefix("https://").removePrefix("http://")
            return noScheme.substringBefore('/').substringBefore('?').lowercase()
        }
        return host(gateway) == host(other)
    }

    fun jsonNullOrString(value: String?): JsonElement =
        if (value == null) JsonNull else JsonPrimitive(value)

    fun jsonNullOrInt(value: Int?): JsonElement =
        if (value == null) JsonNull else JsonPrimitive(value)
}
