package com.aihuiji.meeting.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/** Fetches the latest update manifest. Swap URL / impl for a future admin platform. */
fun interface UpdateSource {
    suspend fun fetchLatest(): UpdateManifest
}

class HttpJsonUpdateSource(
    private val url: String,
    http: OkHttpClient? = null,
) : UpdateSource {
    private val http = http ?: OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun fetchLatest(): UpdateManifest = withContext(Dispatchers.IO) {
        require(url.isNotBlank()) { "UPDATE_MANIFEST_URL is empty" }
        val req = Request.Builder().url(url).get().header("Accept", "application/json").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("manifest HTTP ${resp.code}")
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) error("empty manifest")
            UpdateManifest.parse(body)
        }
    }
}
