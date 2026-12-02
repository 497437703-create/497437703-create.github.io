package com.aihuiji.meeting.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Source-agnostic OTA manifest. Unknown JSON fields are ignored. */
@Serializable
data class UpdateManifest(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val sha256: String = "",
    val notes: String = "",
    val minSdk: Int = 28,
) {
    fun parsedVersion(): AppVersion? = AppVersion.parse(versionName)

    companion object {
        val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parse(raw: String): UpdateManifest = json.decodeFromString(serializer(), raw)
    }
}
