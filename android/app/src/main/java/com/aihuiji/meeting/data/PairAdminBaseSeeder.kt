package com.aihuiji.meeting.data

import com.aihuiji.meeting.BuildConfig

/**
 * Seeds [AppSettings.adminBaseUrl] from [BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL] when empty
 * so end users never type 管理端地址 on the show-QR page. IT may override in Advanced.
 * The value is a public HTTPS origin (pairing endpoint), not a cloud secret.
 *
 * Also replaces known **stale M1 tunnel defaults** (Cloudflare quick tunnel rotates) so upgrades
 * pick up the newly baked URL without requiring Advanced edits. Custom IT overrides are kept.
 */
object PairAdminBaseSeeder {
    /** Previous baked DEFAULT_PAIR_ADMIN_BASE_URL values (no trailing slash). */
    private val STALE_M1_DEFAULTS = setOf(
        "https://ent-acceptable-tee-notifications.trycloudflare.com",
    )

    fun apply(settings: SettingsStore) {
        val rawDefault = BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL.trim()
        if (rawDefault.isEmpty()) return
        val normalizedDefault = DeviceRedeemClient.normalizeBase(rawDefault) ?: rawDefault.trimEnd('/')
        if (normalizedDefault.isBlank()) return

        val current = settings.value.adminBaseUrl.trim().trimEnd('/')
        val currentNorm = DeviceRedeemClient.normalizeBase(current) ?: current
        val shouldSeed = currentNorm.isBlank() ||
            currentNorm in STALE_M1_DEFAULTS ||
            // Same host family but not current bake: only replace exact prior defaults above.
            false
        if (!shouldSeed) return
        if (currentNorm == normalizedDefault) return
        settings.update { it.copy(adminBaseUrl = normalizedDefault) }
    }

    /** Effective admin base: prefs → BuildConfig default. */
    fun resolve(settings: SettingsStore): String {
        apply(settings)
        val fromPrefs = settings.value.adminBaseUrl.trim()
        if (fromPrefs.isNotEmpty()) {
            return DeviceRedeemClient.normalizeBase(fromPrefs) ?: fromPrefs.trimEnd('/')
        }
        val raw = BuildConfig.DEFAULT_PAIR_ADMIN_BASE_URL.trim()
        return DeviceRedeemClient.normalizeBase(raw) ?: raw.trimEnd('/')
    }
}
