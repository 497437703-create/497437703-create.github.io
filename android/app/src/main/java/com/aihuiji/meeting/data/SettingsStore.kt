package com.aihuiji.meeting.data

import android.content.Context
import com.aihuiji.meeting.core.model.AppSettings
import com.aihuiji.meeting.core.model.HunyuanDefaults
import com.aihuiji.meeting.core.model.ModelProvider
import com.aihuiji.meeting.core.model.ProfileKind
import com.aihuiji.meeting.core.model.ServerProfile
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

        /** Retired public-cloud model ids → TokenHub latest HY (blank fields already use HunyuanDefaults). */
        private val RETIRED_SUMMARY = setOf("hunyuan-turbos-latest", "hunyuan-turbo-latest", "hunyuan-turbo")
        private val RETIRED_TRANSLATION = setOf("hunyuan-translation", "hunyuan-translation-lite", "hunyuan-translation-preview")
        private val RETIRED_ASR_ENGINE = setOf("16k_zh_large")
        private val RETIRED_LLM_BASE = setOf(
            "https://api.hunyuan.cloud.tencent.com/v1",
            "https://api.hunyuan.cloud.tencent.com/v1/",
        )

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
                var next = if (provider == p.provider && name == p.displayName) p
                else p.copy(provider = provider, displayName = name)
                if (next.kind == ProfileKind.PUBLIC_CLOUD && next.resolvedProvider() == ModelProvider.TENCENT) {
                    next = migratePublicHyModels(next)
                }
                // Owner 2026-12-05: kill DemoProviders / DemoScript as the default meeting path.
                // Existing installs may still have demoBackend=true (esp. 私有云 template).
                if (next.demoBackend) {
                    next = next.copy(demoBackend = false)
                }
                next
            }
            val defaultId = profiles.firstOrNull { it.isDefault }?.id
                ?: profiles.firstOrNull { it.kind == ProfileKind.PUBLIC_CLOUD }?.id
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

        private fun migratePublicHyModels(p: ServerProfile): ServerProfile {
            var next = p
            if (next.summaryModel in RETIRED_SUMMARY || next.summaryModel.isBlank()) {
                next = next.copy(summaryModel = HunyuanDefaults.CLOUD_SUMMARY_MODEL)
            }
            if (next.translationModel in RETIRED_TRANSLATION || next.translationModel.isBlank()) {
                next = next.copy(translationModel = HunyuanDefaults.CLOUD_TRANSLATION_MODEL)
            }
            if (next.asrEngine in RETIRED_ASR_ENGINE || next.asrEngine.isBlank()) {
                next = next.copy(asrEngine = HunyuanDefaults.CLOUD_ASR_ENGINE_ZH)
            }
            val llm = next.llmBaseUrl.trim().trimEnd('/')
            if (llm.isEmpty() || RETIRED_LLM_BASE.any { it.trimEnd('/') == llm }) {
                next = next.copy(llmBaseUrl = HunyuanDefaults.CLOUD_LLM_BASE)
            }
            return next
        }
    }
}
