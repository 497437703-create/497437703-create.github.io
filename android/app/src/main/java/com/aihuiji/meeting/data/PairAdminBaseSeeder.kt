package com.aihuiji.meeting.data

import com.aihuiji.meeting.BuildConfig

/**
 * Seeds [AppSettings.adminBaseUrl] from [BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL] when empty
 * so end users never type 管理端地址 on the show-QR page. IT may override in Advanced.
 * The value is a public HTTPS origin (pairing endpoint), not a cloud secret.
 */
object PairAdminBaseSeeder {
    fun apply(settings: SettingsStore) {
        if (settings.value.adminBaseUrl.isNotBlank()) return
        val raw = BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL.trim()
        if (raw.isEmpty()) return
        val normalized = DeviceRedeemClient.normalizeBase(raw) ?: raw.trimEnd('/')
        if (normalized.isBlank()) return
        settings.update { it.copy(adminBaseUrl = normalized) }
    }

    /** Effective admin base: prefs → BuildConfig default. */
    fun resolve(settings: SettingsStore): String {
        val fromPrefs = settings.value.adminBaseUrl.trim()
        if (fromPrefs.isNotEmpty()) {
            return DeviceRedeemClient.normalizeBase(fromPrefs) ?: fromPrefs.trimEnd('/')
        }
        val raw = BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL.trim()
        return DeviceRedeemClient.normalizeBase(raw) ?: raw.trimEnd('/')
    }
}
