package com.aihuiji.meeting.data

import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.ProfileTemplates
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.core.model.ServerProfile

/**
 * Applies a redeem response: merges Server Profile into [SettingsStore] and writes vault slots.
 * Never logs secret values. Marks source as QR or manual for audit.
 */
class ProfileImporter(
    private val settings: SettingsStore,
    private val tokens: TokenVault,
) {
    data class ImportOutcome(
        val profileId: String,
        val kind: ProfileKind,
        val slotsWritten: Int,
        val ready: Boolean,
    )

    fun apply(
        response: RedeemResponse,
        adminBaseUrl: String,
        source: ProvisionSource = ProvisionSource.QR,
    ): ImportOutcome {
        val kind = parseKind(response.profile?.kind)
            ?: response.vaultMaterials.firstOrNull()?.kind?.let { parseKind(it) }
            ?: ProfileKind.PUBLIC_CLOUD
        val template = when (kind) {
            ProfileKind.PUBLIC_CLOUD -> ProfileTemplates.PUBLIC
            ProfileKind.PRIVATE_CLOUD -> ProfileTemplates.PRIVATE
        }
        val dto = response.profile
        val profileId = dto?.id?.takeIf { it.isNotBlank() } ?: template.id

        val materials = response.vaultMaterials
        val slotValues = linkedMapOf<String, String>()
        for (mat in materials) {
            for (slot in mat.slots) {
                val v = slot.value?.trim().orEmpty()
                if (v.isNotEmpty()) slotValues[slot.id] = v
            }
        }

        // Map documented slot ids → TokenVault / profile fields.
        var appId = dto?.appId.orEmpty()
        slotValues.remove("tencent.app_id")?.let { appId = it }
        var baseUrl = dto?.baseUrl.orEmpty()
        slotValues.remove("private.base_url")?.let { baseUrl = it }

        fun putVault(slot: SecretSlot, value: String?) {
            if (!value.isNullOrBlank()) tokens.put(slot.key(profileId), value)
        }
        putVault(SecretSlot.SECRET_ID, slotValues.remove("tencent.secret_id"))
        putVault(SecretSlot.SECRET_KEY, slotValues.remove("tencent.secret_key"))
        putVault(SecretSlot.API_KEY, slotValues.remove("tokenhub.api_key") ?: slotValues.remove("tencent.api_key"))
        putVault(SecretSlot.TOKEN, slotValues.remove("private.access_token") ?: slotValues.remove("tencent.session_token"))
        // Ignore optional tls_pin for M1 (no pin store yet).
        slotValues.remove("private.tls_pin")

        // Any remaining unknown slots: store under profileId.slotId for forward compat (not read by gateway yet).
        for ((id, value) in slotValues) {
            tokens.put("$profileId.$id", value)
        }

        response.refreshToken?.trim()?.takeIf { it.isNotEmpty() }?.let {
            tokens.put(SecretSlot.REFRESH.key(profileId), it)
        }

        val provider = parseProvider(dto?.provider, kind)
        val merged = template.copy(
            id = profileId,
            kind = kind,
            displayName = dto?.displayName?.takeIf { it.isNotBlank() } ?: template.displayName,
            provider = provider,
            baseUrl = baseUrl.ifBlank { template.baseUrl },
            llmBaseUrl = dto?.llmBaseUrl?.takeIf { it.isNotBlank() } ?: template.llmBaseUrl,
            appId = appId.ifBlank { template.appId },
            asrPath = dto?.asrPath?.takeIf { it.isNotBlank() } ?: template.asrPath,
            asrModel = dto?.asrModel?.takeIf { it.isNotBlank() } ?: template.asrModel,
            asrEngine = dto?.asrEngine?.takeIf { it.isNotBlank() } ?: template.asrEngine,
            translationModel = dto?.translationModel?.takeIf { it.isNotBlank() } ?: template.translationModel,
            summaryModel = dto?.summaryModel?.takeIf { it.isNotBlank() } ?: template.summaryModel,
            timeoutSec = dto?.timeoutSec ?: template.timeoutSec,
            demoBackend = false,
            isDefault = true,
        )

        settings.update { cur ->
            val others = cur.profiles.filterNot { it.id == profileId || it.kind == kind }
            // Keep the other kind's template if present; replace same-kind profile.
            val keptOther = cur.profiles.firstOrNull { it.kind != kind }?.let { listOf(it.copy(isDefault = false)) }
                ?: others.filter { it.kind != kind }
            val profiles = when (kind) {
                ProfileKind.PUBLIC_CLOUD -> listOf(
                    keptOther.firstOrNull { it.kind == ProfileKind.PRIVATE_CLOUD } ?: ProfileTemplates.PRIVATE.copy(isDefault = false),
                    merged,
                )
                ProfileKind.PRIVATE_CLOUD -> listOf(
                    merged,
                    keptOther.firstOrNull { it.kind == ProfileKind.PUBLIC_CLOUD } ?: ProfileTemplates.PUBLIC.copy(isDefault = false),
                )
            }.distinctBy { it.id }
            cur.copy(
                profiles = profiles.map { it.copy(isDefault = it.id == profileId) },
                activeProfileId = profileId,
                adminBaseUrl = adminBaseUrl.ifBlank { cur.adminBaseUrl },
                provisionSource = source.name.lowercase(),
                profileEtag = response.etag.orEmpty(),
                provisioned = true,
            )
        }

        val ready = merged.isReady { slot -> tokens.has(slot.key(profileId)) }
        val written = SecretSlot.entries.count { tokens.has(it.key(profileId)) }
        return ImportOutcome(profileId = profileId, kind = kind, slotsWritten = written, ready = ready)
    }

    /** IT Advanced: write manual overrides into the same vault slots with audit source. */
    fun applyManualOverride(
        profileId: String,
        edits: ManualVaultEdit,
    ) {
        edits.appId?.let { appId ->
            settings.update { cur ->
                cur.copy(
                    profiles = cur.profiles.map {
                        if (it.id == profileId) it.copy(appId = appId.trim(), demoBackend = false) else it
                    },
                    provisionSource = ProvisionSource.MANUAL_OVERRIDE.name.lowercase(),
                )
            }
        }
        edits.baseUrl?.let { url ->
            settings.update { cur ->
                cur.copy(
                    profiles = cur.profiles.map {
                        if (it.id == profileId) it.copy(baseUrl = url.trim(), demoBackend = false) else it
                    },
                    provisionSource = ProvisionSource.MANUAL_OVERRIDE.name.lowercase(),
                )
            }
        }
        edits.secretId?.let { tokens.put(SecretSlot.SECRET_ID.key(profileId), it) }
        edits.secretKey?.let { tokens.put(SecretSlot.SECRET_KEY.key(profileId), it) }
        edits.apiKey?.let { tokens.put(SecretSlot.API_KEY.key(profileId), it) }
        edits.token?.let { tokens.put(SecretSlot.TOKEN.key(profileId), it) }
        settings.update { it.copy(provisionSource = ProvisionSource.MANUAL_OVERRIDE.name.lowercase()) }
    }

    fun disconnect(profileId: String? = null) {
        val ids = profileId?.let { listOf(it) } ?: settings.value.profiles.map { it.id }
        for (id in ids) tokens.clearProfile(id)
        settings.update { cur ->
            cur.copy(
                provisioned = false,
                provisionSource = "",
                profileEtag = "",
                profiles = ProfileTemplates.defaults,
                activeProfileId = ProfileTemplates.PUBLIC.id,
            )
        }
    }

    companion object {
        fun parseKind(raw: String?): ProfileKind? = when (raw?.trim()?.lowercase()) {
            "public_cloud", "public", "公有云" -> ProfileKind.PUBLIC_CLOUD
            "private_cloud", "private", "私有云", "enterprise" -> ProfileKind.PRIVATE_CLOUD
            else -> null
        }

        fun parseProvider(raw: String?, kind: ProfileKind): ModelProvider = when (raw?.trim()?.lowercase()) {
            "tencent" -> ModelProvider.TENCENT
            "xcloud" -> ModelProvider.XCLOUD
            "alibaba" -> ModelProvider.ALIBABA
            "sch900s1" -> ModelProvider.SCH900S1
            "sch900s2" -> ModelProvider.SCH900S2
            else -> when (kind) {
                ProfileKind.PUBLIC_CLOUD -> ModelProvider.TENCENT
                ProfileKind.PRIVATE_CLOUD -> ModelProvider.SCH900S1
            }
        }
    }
}

enum class ProvisionSource {
    /** Phone scanned device QR; admin confirmed; device polled. */
    PHONE_PAIR,
    /** IT camera scanned admin redeem QR (demoted). */
    QR,
    ACCESS_KEY,
    MANUAL_OVERRIDE,
    /** 联想智擎 managed IPC (`zhiqing_managed`). */
    ZHIQING_MANAGED,
}

data class ManualVaultEdit(
    val appId: String? = null,
    val baseUrl: String? = null,
    val secretId: String? = null,
    val secretKey: String? = null,
    val apiKey: String? = null,
    val token: String? = null,
)
