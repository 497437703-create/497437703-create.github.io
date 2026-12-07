package com.aihuiji.meeting.core.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

/**
 * Top-level deployment kind shown in UI as 公有云 / 私有云.
 * Old saves used ENTERPRISE / HUNYUAN_CLOUD (and LENOVO_CLOUD) — migrated via [JsonNames].
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
enum class ProfileKind {
    /** On-prem private cloud (SCH-900S1 / SCH-900S2). */
    @JsonNames("ENTERPRISE")
    PRIVATE_CLOUD,

    /** Hosted public cloud (xCloud / Tencent / Alibaba / …). */
    @JsonNames("HUNYUAN_CLOUD", "LENOVO_CLOUD")
    PUBLIC_CLOUD,
}

/**
 * Optional vendor / appliance detail (not the daily UI primary label).
 * Public: xcloud / tencent / alibaba; private: sch900s1 / sch900s2.
 */
@Serializable
enum class ModelProvider {
    XCLOUD,
    TENCENT,
    ALIBABA,
    SCH900S1,
    SCH900S2,
    ;

    val isPublic: Boolean get() = this == XCLOUD || this == TENCENT || this == ALIBABA
    val isPrivate: Boolean get() = this == SCH900S1 || this == SCH900S2
}

/** Credentials kept in [com.aihuiji.meeting.data.TokenVault] (Android Keystore), never in settings JSON. */
enum class SecretSlot(val suffix: String) {
    /** Private-cloud gateway / model server bearer token (also used as generic public-cloud token stub). */
    TOKEN(""),
    /** Public-cloud OpenAI-compatible API key (translation + minutes). */
    API_KEY(".apiKey"),
    /** Tencent Cloud SecretId / SecretKey that sign real-time ASR requests. */
    SECRET_ID(".secretId"),
    SECRET_KEY(".secretKey"),
    /** Device refresh token from admin redeem (not sent to model providers). */
    REFRESH(".refresh"),
    ;

    fun key(profileId: String) = profileId + suffix
}

/**
 * 服务端档案: which model service to talk to.
 * Blank optional fields fall back to [HunyuanDefaults] for the profile's kind/provider;
 * secrets live in the Keystore-backed vault under [SecretSlot.key].
 */
@Serializable
data class ServerProfile(
    val id: String,
    val kind: ProfileKind,
    /** User-facing name; prefer 「公有云」/「私有云」 or a site name — not SCH / vendor as the only label. */
    val displayName: String = "",
    /** Optional vendor / appliance detail. */
    val provider: ModelProvider? = null,
    /** On-prem: SCH gateway base URL. Public: optional share-link / entry override. */
    val baseUrl: String = "",
    /**
     * Offline [com.aihuiji.meeting.core.provider.demo.DemoBackend] + scripted captions.
     * Default **false** (Owner 2026-12-05): live mic → real ASR/翻译/纪要.
     * Set true only for CI / explicit offline demos.
     */
    val demoBackend: Boolean = false,
    /** On-prem: streaming ASR WebSocket path on [baseUrl]. */
    val asrPath: String = "",
    /** On-prem: ASR model id sent on the stream (optional query `model=`). */
    val asrModel: String = "",
    /** OpenAI-compatible chat endpoint for translation / minutes models. */
    val llmBaseUrl: String = "",
    /** Public (Tencent): Cloud AppId for real-time ASR (not a secret). */
    val appId: String = "",
    /** Public (Tencent): real-time ASR engine (engine_model_type). */
    val asrEngine: String = "",
    val translationModel: String = "",
    val summaryModel: String = "",
    /** Connect / per-request timeout; minutes generation gets [HunyuanDefaults.SUMMARY_TIMEOUT_FACTOR] times this. */
    val timeoutSec: Int = HunyuanDefaults.TIMEOUT_SEC,
    /** Marked as the default profile in settings. */
    val isDefault: Boolean = false,
) {
    val isPublicCloud: Boolean get() = kind == ProfileKind.PUBLIC_CLOUD
    val isPrivateCloud: Boolean get() = kind == ProfileKind.PRIVATE_CLOUD

    /** @deprecated Prefer [isPublicCloud]; kept for call-site migration. */
    val isCloud: Boolean get() = isPublicCloud

    fun resolvedProvider(): ModelProvider = provider ?: when (kind) {
        ProfileKind.PRIVATE_CLOUD -> ModelProvider.SCH900S1
        ProfileKind.PUBLIC_CLOUD -> ModelProvider.TENCENT
    }

    fun resolvedDisplayName(): String = displayName.ifBlank {
        when (kind) {
            ProfileKind.PRIVATE_CLOUD -> "私有云"
            ProfileKind.PUBLIC_CLOUD -> "公有云"
        }
    }

    /** Whether a meeting could start on this profile without further setup (no network check). */
    fun isReady(hasSecret: (SecretSlot) -> Boolean): Boolean = when {
        demoBackend -> true
        isPublicCloud -> when (resolvedProvider()) {
            ModelProvider.TENCENT ->
                appId.isNotBlank() &&
                    hasSecret(SecretSlot.SECRET_ID) &&
                    hasSecret(SecretSlot.SECRET_KEY) &&
                    hasSecret(SecretSlot.API_KEY)
            ModelProvider.XCLOUD, ModelProvider.ALIBABA ->
                // Protocol stubs: accept API key or bearer token until real wire adapters land.
                hasSecret(SecretSlot.API_KEY) || hasSecret(SecretSlot.TOKEN)
            else -> false
        }
        else -> baseUrl.isNotBlank() && hasSecret(SecretSlot.TOKEN)
    }

    val effectiveAsrPath: String get() = asrPath.ifBlank { HunyuanDefaults.ONPREM_ASR_PATH }
    val effectiveAsrModel: String
        get() = asrModel.ifBlank {
            if (isPublicCloud) "" else HunyuanDefaults.ONPREM_ASR_MODEL
        }
    val effectiveLlmBaseUrl: String
        get() = llmBaseUrl.trim().trimEnd('/').ifBlank {
            if (isPublicCloud) HunyuanDefaults.CLOUD_LLM_BASE
            else baseUrl.trim().trimEnd('/').takeIf { it.isNotEmpty() }?.let { "$it/v1" }.orEmpty()
        }
    val effectiveAsrEngine: String get() = asrEngine.ifBlank { HunyuanDefaults.CLOUD_ASR_ENGINE_ZH }
    val effectiveTranslationModel: String
        get() = translationModel.ifBlank {
            if (isPublicCloud) HunyuanDefaults.CLOUD_TRANSLATION_MODEL else HunyuanDefaults.ONPREM_TRANSLATION_MODEL
        }
    val effectiveSummaryModel: String
        get() = summaryModel.ifBlank {
            if (isPublicCloud) HunyuanDefaults.CLOUD_SUMMARY_MODEL else HunyuanDefaults.ONPREM_SUMMARY_MODEL
        }
}

object HunyuanDefaults {
    const val TIMEOUT_SEC = 20
    const val SUMMARY_TIMEOUT_FACTOR = 6

    /**
     * TokenHub OpenAI-compatible base (Owner 2026-12-05: 公有云测试 = 腾讯最新 HY).
     * Legacy `api.hunyuan.cloud.tencent.com` models (turbos-latest / hunyuan-translation) are retired.
     */
    const val CLOUD_LLM_BASE = "https://tokenhub.tencentmaas.com/v1"
    const val CLOUD_ASR_HOST = "asr.cloud.tencent.com"
    /** Realtime ASR engine_model_type — 混元 ASR 大模型 2.0 (ZH/EN + dialects). */
    const val CLOUD_ASR_ENGINE_ZH = "Hy-ASR-3.0-preview"
    const val CLOUD_TRANSLATION_MODEL = "hy-mt3-pro"
    const val CLOUD_SUMMARY_MODEL = "hy3-preview"

    const val ONPREM_ASR_PATH = "/v1/asr/stream"
    /** Default private-cloud ASR model id (editable in Settings). */
    const val ONPREM_ASR_MODEL = "Hunyuan-ASR"
    const val ONPREM_TRANSLATION_MODEL = "Hunyuan-MT-7B"
    const val ONPREM_SUMMARY_MODEL = "Hunyuan-A13B-Instruct"
}

/**
 * Built-in templates shipped with a fresh install (ids stable for TokenVault).
 * Test defaults (Owner 2026-12-05): 公有云 → 腾讯最新 HY（ASR/翻译/纪要）；
 * 私有云 → 公司实验室（无 SKU 入 UI）。xCloud selectable, not default until Ready.
 */
object ProfileTemplates {
    val PRIVATE = ServerProfile(
        id = "enterprise",
        kind = ProfileKind.PRIVATE_CLOUD,
        displayName = "私有云",
        provider = ModelProvider.SCH900S1,
        // Lab host unknown until Owner pastes — leave blank; Settings hint explains.
        baseUrl = "",
        // No DemoScript fallback — empty lab URL stays "not ready" until configured.
        demoBackend = false,
        isDefault = false,
    )
    val PUBLIC = ServerProfile(
        id = "hunyuan-cloud",
        kind = ProfileKind.PUBLIC_CLOUD,
        displayName = "公有云",
        provider = ModelProvider.TENCENT,
        llmBaseUrl = HunyuanDefaults.CLOUD_LLM_BASE,
        asrEngine = HunyuanDefaults.CLOUD_ASR_ENGINE_ZH,
        translationModel = HunyuanDefaults.CLOUD_TRANSLATION_MODEL,
        summaryModel = HunyuanDefaults.CLOUD_SUMMARY_MODEL,
        // Real TokenHub / ASR path (not offline demo). Credentials via TokenVault / local seed.
        demoBackend = false,
        isDefault = true,
    )
    val defaults: List<ServerProfile> get() = listOf(PRIVATE, PUBLIC)
}

@Serializable
enum class ScreenSizeClass(val inches: Int, val inRoomCaptionSp: Int, val panelCaptionSp: Int) {
    AUTO(0, 48, 30),
    IN65(65, 52, 34),
    IN75(75, 48, 32),
    IN86(86, 46, 30),
    IN98(98, 44, 30),
}

/** Window rectangle in physical pixels; [w] == 0 means "not placed yet, use the default". */
@Serializable
data class BarBounds(val x: Int = 0, val y: Int = 0, val w: Int = 0, val h: Int = 0) {
    val isSet: Boolean get() = w > 0 && h > 0
}

/** Top-left of the minimised floating icon in physical pixels; negative means "not placed yet". */
@Serializable
data class IconPos(val x: Int = -1, val y: Int = -1) {
    val isSet: Boolean get() = x >= 0 && y >= 0
}

@Serializable
data class AppSettings(
    val onboardingDone: Boolean = false,
    val profiles: List<ServerProfile> = ProfileTemplates.defaults,
    val activeProfileId: String = ProfileTemplates.PUBLIC.id,
    /**
     * Admin origin for pair session / poll. Seeded from BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL when empty;
     * IT may override in Advanced. Not a secret. Pair: `POST {adminBaseUrl}/v1/device/pair/session` + poll.
     */
    val adminBaseUrl: String = "",
    /** True after a successful phone-pair / QR / Key (or IT mark); empty vault + false → show 手机扫码接入. */
    val provisioned: Boolean = false,
    /** Audit: `phone_pair` | `qr` | `access_key` | `manual_override` | `zhiqing_managed`. */
    val provisionSource: String = "",
    val profileEtag: String = "",
    /**
     * Allow falling back from unreachable 私有云 to a configured 公有云 profile.
     * Off by default — data leaving the enterprise network needs admin consent.
     */
    val allowCloudFallback: Boolean = false,
    val primaryLang: Lang = Lang.ZH,
    val autoDetect: Boolean = false,
    /** On by default so the caption bar shows source on top and translation below (老板反馈). */
    val translationEnabled: Boolean = true,
    val targetLangs: List<Lang> = listOf(Lang.EN),
    val translationDisplay: TranslationDisplay = TranslationDisplay.INTERLEAVED,
    val captionSize: CaptionSize = CaptionSize.M,
    /** Discrete caption height: 2 / 4 / 6 / 8 text lines (default 2). */
    val captionRows: CaptionRows = CaptionRows.TWO,
    val screenSize: ScreenSizeClass = ScreenSizeClass.AUTO,
    val templateId: String = Templates.GENERAL.id,
    val showAvatars: Boolean = true,
    val showTimestamps: Boolean = true,
    val captionBackdrop: Float = 0f,
    val reduceMotion: Boolean = false,
    val retentionDays: Int = 180,
    val localCacheLimit: Int = 20,
    val adminPinHash: String? = null,
    val vcAppPackage: String = "com.tencent.wemeet.app",
    /** Last choice of 视频会议 (capture the far end through playback capture) in the start sheet. */
    val remoteAudio: Boolean = false,
    val captionBar: BarBounds = BarBounds(),
    val captionIcon: IconPos = IconPos(),
    /**
     * The start window is separate from the caption window and remembers its own place and size.
     * Named "dock" so places saved by the earlier mid-screen version (`startBar`) are not restored.
     */
    val startDock: BarBounds = BarBounds(),
    val startDockIcon: IconPos = IconPos(),
    /** 转写中 v3: the opaque caption bar and the control panel remember their own places. [captionBar] is the pre-v3 window and is no longer used. */
    val captionDock: BarBounds = BarBounds(),
    val controlDock: BarBounds = BarBounds(),
    val controlDockIcon: IconPos = IconPos(),
) {
    val activeProfile: ServerProfile get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()
    fun profile(kind: ProfileKind): ServerProfile? = profiles.firstOrNull { it.kind == kind }
}

/** Per-meeting options chosen in the pre-meeting sheet (S03). */
@Serializable
data class MeetingConfig(
    val mode: MeetingMode,
    val primaryLang: Lang,
    val autoDetect: Boolean,
    val translationEnabled: Boolean,
    val targetLangs: List<Lang>,
    val templateId: String,
    val profileId: String,
    val recordOnly: Boolean = false,
)
