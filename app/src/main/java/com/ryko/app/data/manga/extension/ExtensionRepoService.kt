package com.ryko.app.data.manga.extension

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class ExtensionRepoService(
    private val client: OkHttpClient = defaultClient
) {
    suspend fun fetchIndex(indexUrl: String): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(indexUrl)
            .header("Accept", "application/octet-stream, application/x-protobuf, */*")
            .header("User-Agent", "Ryko-Android/1.0 (extension repository index)")
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Repository index request failed (HTTP ${response.code}).")
            }
            val bytes = response.body?.bytes()
                ?: throw IOException("Repository returned an empty index.")
            if (bytes.isEmpty() || bytes.size > MAX_INDEX_BYTES) {
                throw IOException("Repository index is empty or larger than the allowed limit.")
            }
            bytes
        }
    }

    suspend fun fetchMetadata(inputUrl: String): ExtensionRepoMetadata = withContext(Dispatchers.IO) {
        val baseUrl = ExtensionRepoUrl.normalize(inputUrl)
        val request = Request.Builder()
            .url(ExtensionRepoUrl.metadataUrl(baseUrl))
            .header("Accept", "application/json")
            .header("User-Agent", "Ryko-Android/1.0 (extension repository metadata)")
            .get()
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Repository metadata request failed (HTTP ${response.code}).")
            }
            val body = response.body?.string()
                ?: throw IOException("Repository returned an empty metadata response.")
            if (body.length > MAX_METADATA_CHARS) {
                throw IOException("Repository metadata is larger than the allowed limit.")
            }
            ExtensionRepoMetadataParser.parse(body, baseUrl)
        }
    }

    companion object {
        private const val MAX_METADATA_CHARS = 256 * 1024
        private const val MAX_INDEX_BYTES = 24 * 1024 * 1024
        private val defaultClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .build()
    }
}
