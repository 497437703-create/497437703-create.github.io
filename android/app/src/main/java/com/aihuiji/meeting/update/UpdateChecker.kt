package com.aihuiji.meeting.update

import android.content.Context
import com.aihuiji.meeting.BuildConfig

sealed class UpdateCheckResult {
    data object UpToDate : UpdateCheckResult()
    data object Skipped : UpdateCheckResult()
    data class Available(val manifest: UpdateManifest) : UpdateCheckResult()
    data class Failed(val message: String) : UpdateCheckResult()
}

/**
 * Compares remote manifest to [BuildConfig.VERSION_NAME].
 * Auto-check may honour a user "稍后" skip; manual check always surfaces newer versions.
 */
class UpdateChecker(
    context: Context,
    private val source: UpdateSource,
    private val localVersionName: String = BuildConfig.VERSION_NAME,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    suspend fun check(respectSkip: Boolean = true): UpdateCheckResult {
        val manifest = try {
            source.fetchLatest()
        } catch (t: Throwable) {
            return UpdateCheckResult.Failed(t.message ?: t.javaClass.simpleName)
        }
        if (!AppVersion.isNewer(manifest.versionName, localVersionName)) {
            return UpdateCheckResult.UpToDate
        }
        if (respectSkip && prefs.getString(KEY_SKIPPED, null) == manifest.versionName) {
            return UpdateCheckResult.Skipped
        }
        return UpdateCheckResult.Available(manifest)
    }

    fun skip(versionName: String) {
        prefs.edit().putString(KEY_SKIPPED, versionName).apply()
    }

    fun clearSkip() {
        prefs.edit().remove(KEY_SKIPPED).apply()
    }

    companion object {
        private const val PREFS = "ota_update"
        private const val KEY_SKIPPED = "skipped_version"
    }
}
