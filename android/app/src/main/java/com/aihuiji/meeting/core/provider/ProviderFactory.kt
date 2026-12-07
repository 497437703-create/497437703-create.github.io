package com.aihuiji.meeting.core.provider

import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.core.model.ServerProfile
import com.aihuiji.meeting.core.provider.demo.DemoBackend
import com.aihuiji.meeting.core.provider.hunyuan.HunyuanBackend
import com.aihuiji.meeting.core.provider.hunyuan.TencentAsrCredentials
import java.io.File

/**
 * Turns the active [ServerProfile] into a [ModelGateway] (and the underlying [ProviderBundle]).
 * UI / meeting code should open a gateway via [open] rather than assembling URLs.
 *
 * DemoProviders / DemoScript only when [ServerProfile.demoBackend] is explicitly true
 * (CI / offline). Defaults and settings migration keep that flag false so live meetings
 * use mic → Tencent HY ASR + TokenHub translation/minutes.
 */
class ProviderFactory(
    private val spoolDir: File,
    private val secret: (profileId: String, slot: SecretSlot) -> String?,
) {
    /** Preferred entry: profile → [ModelGateway]. */
    fun open(profile: ServerProfile): ModelGateway = HttpModelGateway(profile, create(profile))

    fun create(profile: ServerProfile): ProviderBundle = create(profile, secret)

    /**
     * Build providers using a fixed secret resolver (meeting-scoped immutable snapshot).
     * Live ASR / translation / first-round minutes should share one freeze for the meeting.
     */
    fun create(
        profile: ServerProfile,
        secrets: (profileId: String, slot: SecretSlot) -> String?,
    ): ProviderBundle {
        // Explicit offline demo only — never the default production path.
        if (profile.demoBackend) return DemoBackend.bundle(shareHost = demoShareHost(profile))
        val get = { slot: SecretSlot -> { secrets(profile.id, slot) } }
        return when (profile.kind) {
            ProfileKind.PRIVATE_CLOUD -> HunyuanBackend.onPrem(profile, get(SecretSlot.TOKEN), spoolDir)
            ProfileKind.PUBLIC_CLOUD -> when (profile.resolvedProvider()) {
                ModelProvider.TENCENT -> HunyuanBackend.cloud(
                    profile = profile,
                    apiKey = get(SecretSlot.API_KEY),
                    asrCreds = TencentAsrCredentials(profile.appId.trim(), get(SecretSlot.SECRET_ID), get(SecretSlot.SECRET_KEY)),
                    shareToken = get(SecretSlot.TOKEN),
                    spoolDir = spoolDir,
                )
                // xCloud / Alibaba wire protocols are stubbed: reuse cloud chat path when keys exist;
                // otherwise fall through to demo-style share host until real adapters land.
                ModelProvider.XCLOUD, ModelProvider.ALIBABA -> HunyuanBackend.cloud(
                    profile = profile,
                    apiKey = {
                        secrets(profile.id, SecretSlot.API_KEY)?.takeIf { it.isNotBlank() }
                            ?: secrets(profile.id, SecretSlot.TOKEN)
                    },
                    asrCreds = TencentAsrCredentials(
                        profile.appId.trim().ifBlank { "0" },
                        get(SecretSlot.SECRET_ID),
                        get(SecretSlot.SECRET_KEY),
                    ),
                    shareToken = get(SecretSlot.TOKEN),
                    spoolDir = spoolDir,
                )
                else -> HunyuanBackend.onPrem(profile, get(SecretSlot.TOKEN), spoolDir)
            }
        }
    }

    /** Capture vault secrets once so mid-meeting managed updates do not affect this meeting. */
    fun createFrozen(profile: ServerProfile): ProviderBundle {
        val snap = SecretSlot.entries.associateWith { slot -> secret(profile.id, slot) }
        return create(profile) { _, slot -> snap[slot] }
    }

    private fun demoShareHost(profile: ServerProfile) = when (profile.kind) {
        ProfileKind.PRIVATE_CLOUD -> "aihuiji.corp.local"
        ProfileKind.PUBLIC_CLOUD -> "aihuiji-cloud.local"
    }
}
