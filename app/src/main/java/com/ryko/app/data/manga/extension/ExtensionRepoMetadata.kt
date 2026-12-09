package com.ryko.app.data.manga.extension

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ExtensionRepoMetadata(
    val baseUrl: String,
    val name: String,
    val shortName: String?,
    val website: String,
    val signingKeyFingerprint: String,
    val indexV2: String?
) {
    fun resolvedIndexUrl(): String? = (indexV2 ?: "index.pb").let { value ->
        if (value.startsWith("https://", ignoreCase = true)) {
            val uri = try { java.net.URI(value).normalize() } catch (_: Exception) {
                throw IllegalArgumentException("Repository index URL is invalid.")
            }
            require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
                "Repository index URL must use HTTPS."
            }
            require(uri.rawUserInfo == null && uri.rawFragment == null) {
                "Repository index URL cannot contain credentials or fragments."
            }
            uri.toASCIIString()
        } else {
            val path = value.trimStart('/')
            require(path.isNotBlank() && !path.split('/').contains("..")) {
                "Repository index path is invalid."
            }
            "${baseUrl.trimEnd('/')}/$path"
        }
    }
}

/** Parser for Yōkai/Mihon-compatible repo.json metadata (meta + optional index_v2). */
object ExtensionRepoMetadataParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(payload: String, baseUrl: String): ExtensionRepoMetadata {
        val root = json.parseToJsonElement(payload).jsonObject
        val meta = root["meta"]?.jsonObject
            ?: throw IllegalArgumentException("Repository metadata is missing the meta object.")

        fun required(name: String): String = meta[name]?.jsonPrimitive?.content
            ?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw IllegalArgumentException("Repository metadata is missing $name.")

        val name = required("name")
        val website = required("website")
        val fingerprint = required("signingKeyFingerprint")
        require(fingerprint.length in 32..256) {
            "Repository signing-key fingerprint has an unexpected length."
        }

        val shortName = meta["shortName"]?.jsonPrimitive?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }
        val indexV2 = root["index_v2"]?.jsonPrimitive?.contentOrNull
            ?.trim()?.takeIf { it.isNotEmpty() }

        val canonicalBase = ExtensionRepoUrl.normalize(baseUrl)
        val canonicalWebsite = ExtensionRepoUrl.normalize(website)
        val metadata = ExtensionRepoMetadata(
            baseUrl = canonicalBase,
            name = name,
            shortName = shortName,
            website = canonicalWebsite,
            signingKeyFingerprint = fingerprint,
            indexV2 = indexV2
        )
        metadata.resolvedIndexUrl()
        return metadata
    }
}
