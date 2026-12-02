package com.aihuiji.meeting.data

import android.content.Context
import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.security.MessageDigest

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val value: AppSettings get() = _settings.value

    private fun load(): AppSettings {
        val raw = prefs.getString(KEY, null)?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() }
            ?: return AppSettings()
        val migrated = migrateProfiles(raw)
        if (migrated != raw) {
            prefs.edit().putString(KEY, json.encodeToString(AppSettings.serializer(), migrated)).apply()
        }
        return migrated
    }

    @Synchronized
    fun update(block: (AppSettings) -> AppSettings) {
        val next = migrateProfiles(block(_settings.value))
        if (next == _settings.value) return
        _settings.value = next
        prefs.edit().putString(KEY, json.encodeToString(AppSettings.serializer(), next)).apply()
    }

    fun setAdminPin(pin: String) = update { it.copy(adminPinHash = hashPin(pin)) }

    fun checkAdminPin(pin: String): Boolean = value.adminPinHash == hashPin(pin)

    companion object {
        private const val KEY = "app_settings"

        fun isValidPin(pin: String) = pin.length in 4..6 && pin.all(Char::isDigit)

        fun hashPin(pin: String): String =
            MessageDigest.getInstance("SHA-256").digest("aihuiji:$pin".toByteArray()).joinToString("") { "%02x".format(it) }

        /** Fill displayName / provider after kind enum migration; keep profile ids so TokenVault keys stay valid. */
        fun migrateProfiles(settings: AppSettings): AppSettings {
            val profiles = settings.profiles.map { p ->
                val provider = p.provider ?: when (p.kind) {
                    ProfileKind.PRIVATE_CLOUD -> ModelProvider.SCH900S1
                    ProfileKind.PUBLIC_CLOUD -> ModelProvider.TENCENT
                }
                val name = p.displayName.ifBlank {
                    when (p.kind) {
                        ProfileKind.PRIVATE_CLOUD -> "私有云"
                        ProfileKind.PUBLIC_CLOUD -> "公有云"
                    }
                }
                if (provider == p.provider && name == p.displayName) p
                else p.copy(provider = provider, displayName = name)
            }
            val defaultId = profiles.firstOrNull { it.isDefault }?.id
                ?: profiles.firstOrNull { it.kind == ProfileKind.PRIVATE_CLOUD }?.id
                ?: profiles.firstOrNull()?.id
            val withDefault = if (defaultId == null) {
                profiles
            } else {
                profiles.map { it.copy(isDefault = it.id == defaultId) }
            }
            val active = settings.activeProfileId.takeIf { id -> withDefault.any { it.id == id } }
                ?: defaultId
                ?: settings.activeProfileId
            return if (withDefault == settings.profiles && active == settings.activeProfileId) settings
            else settings.copy(profiles = withDefault, activeProfileId = active)
        }
    }
}
