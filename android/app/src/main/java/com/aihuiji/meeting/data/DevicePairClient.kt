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
import java.util.concurrent.TimeUnit

/**
 * Device-out QR pairing: create session → show pairUrl → poll until admin phone confirms.
 * See docs/phone-scan-pairing.md. Admin base comes from settings / IT Advanced — never hardcoded.
 */
class DevicePairClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun createSession(
        adminBaseUrl: String,
        deviceId: String,
        appVersion: String = BuildConfig.VERSION_NAME,
    ): PairSessionResult = withContext(Dispatchers.IO) {
        val base = DeviceRedeemClient.normalizeBase(adminBaseUrl)
            ?: return@withContext PairSessionResult.Failed("invalid_base", "管理端地址无效")
        val body = json.encodeToString(
            PairSessionRequest.serializer(),
            PairSessionRequest(deviceId = deviceId, appVersion = appVersion),
        )
        val request = Request.Builder()
            .url("$base/v1/device/pair/session")
            .post(body.toRequestBody(JSON))
            .header("Accept", "application/json")
            .build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { json.decodeFromString(RedeemError.serializer(), raw) }.getOrNull()
                    return@withContext PairSessionResult.Failed(
                        code = err?.code ?: "http_${resp.code}",
                        message = err?.error ?: "创建配对失败（${resp.code}）",
                    )
                }
                val payload = json.decodeFromString(PairSessionResponse.serializer(), raw)
                val sessionId = payload.sessionId?.trim().orEmpty()
                if (sessionId.isEmpty()) {
                    return@withContext PairSessionResult.Failed("bad_response", "配对会话无效")
                }
                val pairUrl = payload.pairUrl?.takeIf { it.isNotBlank() }
                    ?: "$base/pair?s=${java.net.URLEncoder.encode(sessionId, Charsets.UTF_8.name())}"
                PairSessionResult.Ok(
                    adminBaseUrl = base,
                    sessionId = sessionId,
                    pairUrl = pairUrl,
                    expiresAt = payload.expiresAt,
                    pollIntervalMs = (payload.pollIntervalMs ?: 2_000L).coerceIn(1_000L, 10_000L),
                )
            }
        }.getOrElse { e ->
            PairSessionResult.Failed("network", e.message?.take(120) ?: "网络错误")
        }
    }

    suspend fun poll(
        adminBaseUrl: String,
        sessionId: String,
        deviceId: String,
    ): PairPollResult = withContext(Dispatchers.IO) {
        val base = DeviceRedeemClient.normalizeBase(adminBaseUrl)
            ?: return@withContext PairPollResult.Failed("invalid_base", "管理端地址无效")
        val url = "$base/v1/device/pair/poll".toHttpUrlOrNull()
            ?.newBuilder()
            ?.addQueryParameter("s", sessionId)
            ?.addQueryParameter("deviceId", deviceId)
            ?.build()
            ?: return@withContext PairPollResult.Failed("invalid_base", "管理端地址无效")
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/json")
            .build()
        runCatching {
            http.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val err = runCatching { json.decodeFromString(RedeemError.serializer(), raw) }.getOrNull()
                    return@withContext PairPollResult.Failed(
                        code = err?.code ?: "http_${resp.code}",
                        message = err?.error ?: "轮询失败（${resp.code}）",
                    )
                }
                val payload = json.decodeFromString(PairPollResponse.serializer(), raw)
                when (payload.status?.lowercase()) {
                    "ready" -> PairPollResult.Ready(
                        RedeemResponse(
                            profile = payload.profile,
                            vaultMaterials = payload.vaultMaterials,
                            refreshToken = payload.refreshToken,
                            etag = payload.etag,
                            expiresAt = payload.expiresAt,
                            note = payload.note,
                        ),
                        adminBaseUrl = base,
                    )
                    "pending", "awaiting_confirm", "claimed" ->
                        PairPollResult.Waiting(payload.status ?: "pending")
                    "expired" -> PairPollResult.Failed("expired", "配对已过期，请刷新二维码")
                    "revoked", "cancelled", "canceled" ->
                        PairPollResult.Failed("revoked", "配对已取消")
                    else -> PairPollResult.Waiting(payload.status ?: "pending")
                }
            }
        }.getOrElse { e ->
            PairPollResult.Failed("network", e.message?.take(120) ?: "网络错误")
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

@Serializable
data class PairSessionRequest(
    val deviceId: String,
    val appVersion: String,
)

@Serializable
data class PairSessionResponse(
    val sessionId: String? = null,
    val pairUrl: String? = null,
    val expiresAt: String? = null,
    val pollIntervalMs: Long? = null,
)

@Serializable
data class PairPollResponse(
    val status: String? = null,
    val profile: RedeemProfileDto? = null,
    val vaultMaterials: List<VaultMaterialDto> = emptyList(),
    val refreshToken: String? = null,
    val etag: String? = null,
    val expiresAt: String? = null,
    val note: String? = null,
)

sealed interface PairSessionResult {
    data class Ok(
        val adminBaseUrl: String,
        val sessionId: String,
        val pairUrl: String,
        val expiresAt: String?,
        val pollIntervalMs: Long,
    ) : PairSessionResult

    data class Failed(val code: String, val message: String) : PairSessionResult
}

sealed interface PairPollResult {
    data class Waiting(val status: String) : PairPollResult
    data class Ready(val response: RedeemResponse, val adminBaseUrl: String) : PairPollResult
    data class Failed(val code: String, val message: String) : PairPollResult
}
