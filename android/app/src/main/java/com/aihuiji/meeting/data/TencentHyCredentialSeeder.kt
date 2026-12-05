package com.aihuiji.meeting.data

import com.aihuiji.meeting.BuildConfig
import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.ProfileTemplates
import com.aihuiji.meeting.core.model.SecretSlot

/**
 * Seeds Keystore [TokenVault] + public-cloud AppId from optional BuildConfig values
 * (filled from gitignored `local.properties` / env at build time). Never logs values.
 *
 * Missing BuildConfig entries are left alone — operator pastes into Settings or fills
 * `tencent.hy.*` in local.properties for the next local build.
 */
object TencentHyCredentialSeeder {
    fun apply(settings: SettingsStore, tokens: TokenVault) {
        val profileId = ProfileTemplates.PUBLIC.id
        val appId = BuildConfig.TENCENT_HY_APP_ID.trim()
        val secretId = BuildConfig.TENCENT_HY_SECRET_ID.trim()
        val secretKey = BuildConfig.TENCENT_HY_SECRET_KEY.trim()
        val apiKey = BuildConfig.TENCENT_HY_API_KEY.trim()

        if (secretId.isNotEmpty() && !tokens.has(SecretSlot.SECRET_ID.key(profileId))) {
            tokens.put(SecretSlot.SECRET_ID.key(profileId), secretId)
        }
        if (secretKey.isNotEmpty() && !tokens.has(SecretSlot.SECRET_KEY.key(profileId))) {
            tokens.put(SecretSlot.SECRET_KEY.key(profileId), secretKey)
        }
        if (apiKey.isNotEmpty() && !tokens.has(SecretSlot.API_KEY.key(profileId))) {
            tokens.put(SecretSlot.API_KEY.key(profileId), apiKey)
        }

        settings.update { cur ->
            val profiles = cur.profiles.map { p ->
                // Always clear demo flags on seed (live HY path).
                if (p.id != profileId) return@map p.copy(demoBackend = false)
                var next = p.copy(demoBackend = false, provider = ModelProvider.TENCENT)
                if (appId.isNotEmpty() && next.appId.isBlank()) next = next.copy(appId = appId)
                next
            }
            val ensured = if (profiles.none { it.id == profileId }) {
                profiles + ProfileTemplates.PUBLIC.copy(appId = appId.ifBlank { ProfileTemplates.PUBLIC.appId })
            } else {
                profiles
            }
            cur.copy(profiles = ensured)
        }
    }
}
