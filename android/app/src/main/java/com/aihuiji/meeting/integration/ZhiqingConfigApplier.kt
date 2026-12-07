package com.aihuiji.meeting.integration

import android.util.Log
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.ProfileTemplates
import com.aihuiji.meeting.core.model.SecretSlot
import com.aihuiji.meeting.data.SettingsStore
import com.aihuiji.meeting.data.TokenVault
import kotlinx.serialization.json.Json

/**
 * Whole-request validate → atomic managed snapshot commit → project into Settings/TokenVault.
 * Does **not** use [com.aihuiji.meeting.data.ProfileImporter.apply] for success ack.
 * Serialise all calls on one lock (Binder worker thread).
 */
class ZhiqingConfigApplier(
    private val managed: ZhiqingManagedStateStore,
    private val settings: SettingsStore? = null,
    private val tokens: TokenVault? = null,
    /** Optional projection hooks for unit tests without Android Context/Keystore. */
    private val project: ((ZhiqingManagedRecord, ZhiqingManagedRecord?) -> Unit)? = null,
    private val unproject: ((ZhiqingManagedRecord) -> Unit)? = null,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = true }
    private val lock = Any()

    fun statusJson(): String = synchronized(lock) {
        val state = managed.read()
        val active = state.active
        val response = if (active == null) {
            ZhiqingStatusResponse(
                supportedProtocolVersions = listOf(ZhiqingProtocol.VERSION),
                state = ZhiqingProtocol.State.UNMANAGED,
                appliedScope = null,
                appliedVersion = null,
            )
        } else {
            ZhiqingStatusResponse(
                supportedProtocolVersions = listOf(ZhiqingProtocol.VERSION),
                state = ZhiqingProtocol.State.MANAGED,
                appliedScope = active.scope,
                appliedVersion = active.version,
            )
        }
        json.encodeToString(ZhiqingStatusResponse.serializer(), response)
    }

    fun applyJson(requestJson: String?): String = synchronized(lock) {
        val raw = requestJson.orEmpty()
        if (raw.toByteArray(Charsets.UTF_8).size > ZhiqingProtocol.MAX_REQUEST_BYTES) {
            return respond(ZhiqingProtocol.Code.INVALID_CONFIG)
        }
        val req = runCatching { json.decodeFromString(ZhiqingApplyRequest.serializer(), raw) }
            .getOrNull()
            ?: return respond(ZhiqingProtocol.Code.INVALID_CONFIG)

        if (req.protocolVersion != ZhiqingProtocol.VERSION) {
            return respond(ZhiqingProtocol.Code.UNSUPPORTED_PROTOCOL)
        }
        val op = req.operation.trim().lowercase()
        if (op != ZhiqingProtocol.Op.SET && op != ZhiqingProtocol.Op.CLEAR) {
            return respond(ZhiqingProtocol.Code.INVALID_CONFIG)
        }
        if (req.scope.isBlank() || req.version <= 0) {
            return respond(ZhiqingProtocol.Code.INVALID_CONFIG)
        }

        return when (op) {
            ZhiqingProtocol.Op.CLEAR -> applyClear(req.scope.trim(), req.version)
            else -> applySet(req)
        }
    }

    private fun applyClear(scope: String, version: Int): String {
        val state = managed.read()
        val active = state.active
        val revokedAt = state.revoked[scope]

        // Already unmanaged and this scope was cleared at >= version → idempotent.
        if (active == null) {
            if (revokedAt != null && revokedAt >= version) {
                return respond(ZhiqingProtocol.Code.ALREADY_APPLIED, null, null)
            }
            // Persist revoke watermark even when unmanaged so late sets cannot revive.
            val next = state.copy(revoked = state.revoked + (scope to maxOf(revokedAt ?: 0, version)))
            if (!managed.commit(next)) return respond(ZhiqingProtocol.Code.STORAGE_ERROR)
            Log.i(TAG, "clear watermark scopeVersion=$version code=applied")
            return respond(ZhiqingProtocol.Code.APPLIED, null, null)
        }

        if (active.scope != scope) {
            // Clear of a non-active scope must not touch current managed config.
            if (revokedAt != null && revokedAt >= version) {
                return respond(ZhiqingProtocol.Code.ALREADY_APPLIED, active.scope, active.version)
            }
            if (version < (revokedAt ?: 0)) {
                return respond(ZhiqingProtocol.Code.STALE, active.scope, active.version)
            }
            val next = state.copy(revoked = state.revoked + (scope to version))
            if (!managed.commit(next)) {
                return respond(ZhiqingProtocol.Code.STORAGE_ERROR, active.scope, active.version)
            }
            Log.i(TAG, "clear non-active scope watermarked code=applied")
            return respond(ZhiqingProtocol.Code.APPLIED, active.scope, active.version)
        }

        // Clearing the active scope.
        if (version < active.version) {
            return respond(ZhiqingProtocol.Code.STALE, active.scope, active.version)
        }
        val next = ZhiqingManagedState(
            active = null,
            revoked = state.revoked + (scope to version),
        )
        if (!managed.commit(next)) {
            return respond(ZhiqingProtocol.Code.STORAGE_ERROR, active.scope, active.version)
        }
        runCatching { (unproject ?: ::unprojectManaged)(active) }
            .onFailure { Log.w(TAG, "clear projection cleanup failed") }
        Log.i(TAG, "clear active scopeVersion=$version code=applied")
        return respond(ZhiqingProtocol.Code.APPLIED, null, null)
    }

    private fun applySet(req: ZhiqingApplyRequest): String {
        val validated = ZhiqingValidation.validateSet(req)
            ?: return respond(ZhiqingProtocol.Code.INVALID_CONFIG)

        val state = managed.read()
        val active = state.active
        val revokedAt = state.revoked[validated.scope]

        // Revoked scope: version <= watermark cannot restore; higher version may re-bind.
        if (revokedAt != null && validated.version <= revokedAt && (active == null || active.scope != validated.scope)) {
            return respond(
                ZhiqingProtocol.Code.STALE,
                active?.scope,
                active?.version,
            )
        }

        if (active != null && active.scope != validated.scope) {
            return respond(ZhiqingProtocol.Code.SCOPE_MISMATCH, active.scope, active.version)
        }

        if (active != null && active.scope == validated.scope) {
            when {
                validated.version < active.version ->
                    return respond(ZhiqingProtocol.Code.STALE, active.scope, active.version)
                validated.version == active.version -> {
                    return if (validated.contentHash == active.contentHash) {
                        respond(ZhiqingProtocol.Code.ALREADY_APPLIED, active.scope, active.version)
                    } else {
                        respond(ZhiqingProtocol.Code.INVALID_CONFIG, active.scope, active.version)
                    }
                }
            }
        }

        val record = ZhiqingManagedRecord(
            scope = validated.scope,
            version = validated.version,
            contentHash = validated.contentHash,
            profile = validated.profile,
            credentials = validated.credentials.mapKeys { it.key.name },
        )
        // Drop revoke watermark for this scope once a higher version re-binds.
        val nextRevoked = state.revoked.toMutableMap().apply { remove(validated.scope) }
        val next = ZhiqingManagedState(active = record, revoked = nextRevoked)
        if (!managed.commit(next)) {
            return respond(ZhiqingProtocol.Code.STORAGE_ERROR, active?.scope, active?.version)
        }
        val projected = runCatching {
            (project ?: ::projectManaged)(record, active)
        }.isSuccess
        if (!projected) {
            // Roll back managed state to previous so status stays consistent.
            managed.commit(state)
            return respond(ZhiqingProtocol.Code.STORAGE_ERROR, active?.scope, active?.version)
        }
        Log.i(TAG, "set applied scopeVersion=${validated.version}")
        return respond(ZhiqingProtocol.Code.APPLIED, validated.scope, validated.version)
    }

    /** Write profile + vault slots from the committed snapshot; rotate credentials as a whole. */
    private fun projectManaged(record: ZhiqingManagedRecord, previous: ZhiqingManagedRecord?) {
        val settings = checkNotNull(settings) { "settings required for projection" }
        val tokens = checkNotNull(tokens) { "tokens required for projection" }
        val profile = record.profile.copy(demoBackend = false, isDefault = true)
        // Clear previous managed vault keys if profile id changed.
        if (previous != null && previous.profile.id != profile.id) {
            tokens.clearProfile(previous.profile.id)
        }
        // Whole-credential replace for this profile id.
        tokens.clearProfile(profile.id)
        for ((name, value) in record.credentials) {
            val slot = runCatching { SecretSlot.valueOf(name) }.getOrNull() ?: continue
            if (value.isNotBlank()) tokens.put(slot.key(profile.id), value)
        }
        settings.update { cur ->
            val kind = profile.kind
            val other = cur.profiles.firstOrNull { it.kind != kind }?.copy(isDefault = false)
                ?: when (kind) {
                    ProfileKind.PUBLIC_CLOUD -> ProfileTemplates.PRIVATE.copy(isDefault = false)
                    ProfileKind.PRIVATE_CLOUD -> ProfileTemplates.PUBLIC.copy(isDefault = false)
                }
            val profiles = when (kind) {
                ProfileKind.PUBLIC_CLOUD -> listOf(other, profile)
                ProfileKind.PRIVATE_CLOUD -> listOf(profile, other)
            }.distinctBy { it.id }
            cur.copy(
                profiles = profiles.map { it.copy(isDefault = it.id == profile.id) },
                activeProfileId = profile.id,
                provisioned = true,
                provisionSource = ZhiqingProtocol.PROVISION_SOURCE,
                profileEtag = "zhiqing:${record.scope}:${record.version}",
                allowCloudFallback = false,
            )
        }
    }

    private fun unprojectManaged(previous: ZhiqingManagedRecord) {
        val settings = checkNotNull(settings) { "settings required for unproject" }
        val tokens = checkNotNull(tokens) { "tokens required for unproject" }
        tokens.clearProfile(previous.profile.id)
        settings.update { cur ->
            // Only reset AI service projection; keep PIN / display / retention / history prefs.
            cur.copy(
                profiles = ProfileTemplates.defaults,
                activeProfileId = ProfileTemplates.PUBLIC.id,
                provisioned = false,
                provisionSource = "",
                profileEtag = "",
                allowCloudFallback = false,
            )
        }
    }

    private fun respond(code: String, scope: String? = null, version: Int? = null): String {
        val body = ZhiqingApplyResponse(code = code, appliedScope = scope, appliedVersion = version)
        return json.encodeToString(ZhiqingApplyResponse.serializer(), body)
    }

    private companion object {
        const val TAG = "ZhiqingConfig"
    }
}
