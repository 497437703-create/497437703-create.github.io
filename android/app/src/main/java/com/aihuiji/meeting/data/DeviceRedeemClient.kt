package com.aihuiji.meeting.data

import com.aihuiji.meeting.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.concurrent.TimeUnit

/**
 * Client for admin `POST /v1/device/redeem` (cloud-credential-provisioning.md §10).
 * Admin base URL comes from the QR payload (or IT Advanced override) — never a hardcoded tunnel host.
 */
class DeviceRedeemClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun redeem(
        adminBaseUrl: String,
        ticket: String,
        deviceId: String,
        appVersion: String = BuildConfig.VERSION_NAME,
    ): RedeemResult = withContext(Dispatchers.IO) {
        val base = normalizeBase(adminBaseUrl)
            ?: return@withContext RedeemResult.Failed("invalid_base", "管理端地址无效")
        val body = json.encodeToString(
            RedeemRequest.serializer(),
            RedeemRequest(ticket = ticket, accessKey = ticket, deviceId = deviceId, appVersion = appVersion),
        )
        val request = Request.Builder()
            .url("$base/v1/device/redeem")
            .post(body.toRequestBody(JSON))
            .header("Accept", "application/json")
            .build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { json.decodeFromString(RedeemError.serializer(), raw) }.getOrNull()
                    return@withContext RedeemResult.Failed(
                        code = err?.code ?: "http_${resp.code}",
                        message = err?.error ?: "兑换失败（${resp.code}）",
                    )
                }
                val payload = json.decodeFromString(RedeemResponse.serializer(), raw)
                RedeemResult.Ok(payload, adminBaseUrl = base)
            }
        }.getOrElse { e ->
            RedeemResult.Failed("network", e.message?.take(120) ?: "网络错误")
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun normalizeBase(raw: String): String? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val withScheme = when {
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
                else -> "https://$trimmed"
            }
            val url = withScheme.toHttpUrlOrNull() ?: return null
            if (url.host.isBlank()) return null
            return url.origin()
        }

        /**
         * Parse QR / pasted content into admin base + ticket.
         * Accepts redeem URL (`…/v1/device/redeem?k=`), `aihuiji://redeem?…`, or plain ticket (IT).
         */
        fun parseQrPayload(raw: String): QrRedeemPayload? {
            val text = raw.trim()
            if (text.isEmpty()) return null
            if (looksLikeHttp(text)) {
                val url = text.toHttpUrlOrNull() ?: return null
                val ticket = url.queryParameter("k")
                    ?: url.queryParameter("ticket")
                    ?: url.queryParameter("accessKey")
                    ?: return null
                val base = normalizeBase(url.origin()) ?: return null
                return QrRedeemPayload(adminBaseUrl = base, ticket = ticket.trim())
            }
            if (text.startsWith("aihuiji://", ignoreCase = true)) {
                val uri = runCatching { URI(text) }.getOrNull() ?: return null
                val q = uri.rawQuery.orEmpty().split('&').mapNotNull {
                    val i = it.indexOf('='); if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
                }.toMap()
                val ticket = q["k"] ?: q["ticket"] ?: q["accessKey"] ?: return null
                val base = q["base"]?.let { normalizeBase(it) } ?: return null
                return QrRedeemPayload(adminBaseUrl = base, ticket = ticket.trim())
            }
            // Plain ticket / short key — caller must supply adminBaseUrl (Advanced).
            if (text.matches(Regex("^[A-Za-z0-9_-]{8,64}$"))) {
                return QrRedeemPayload(adminBaseUrl = "", ticket = text)
            }
            return null
        }

        private fun looksLikeHttp(text: String): Boolean =
            text.startsWith("http://", true) || text.startsWith("https://", true)

        private fun okhttp3.HttpUrl.origin(): String {
            val default = when (scheme) {
                "http" -> 80
                "https" -> 443
                else -> -1
            }
            return buildString {
                append(scheme).append("://").append(host)
                if (port != default) append(':').append(port)
            }
        }
    }
}

data class QrRedeemPayload(
    val adminBaseUrl: String,
    val ticket: String,
)

@Serializable
data class RedeemRequest(
    val ticket: String? = null,
    val accessKey: String? = null,
    val deviceId: String,
    val appVersion: String,
)

@Serializable
data class RedeemResponse(
    val profile: RedeemProfileDto? = null,
    val vaultMaterials: List<VaultMaterialDto> = emptyList(),
    val refreshToken: String? = null,
    val etag: String? = null,
    val expiresAt: String? = null,
    val note: String? = null,
)

@Serializable
data class RedeemProfileDto(
    val id: String? = null,
    val kind: String? = null,
    val displayName: String? = null,
    val provider: String? = null,
    val baseUrl: String? = null,
    val llmBaseUrl: String? = null,
    val appId: String? = null,
    val asrPath: String? = null,
    val asrModel: String? = null,
    val asrEngine: String? = null,
    val translationModel: String? = null,
    val summaryModel: String? = null,
    val timeoutSec: Int? = null,
)

@Serializable
data class VaultMaterialDto(
    val profileId: String? = null,
    val kind: String? = null,
    val slots: List<VaultSlotDto> = emptyList(),
)

@Serializable
data class VaultSlotDto(
    val id: String,
    val value: String? = null,
    val expiresAt: String? = null,
)

@Serializable
data class RedeemError(
    val error: String? = null,
    val code: String? = null,
)

sealed interface RedeemResult {
    data class Ok(val response: RedeemResponse, val adminBaseUrl: String) : RedeemResult
    data class Failed(val code: String, val message: String) : RedeemResult
}
