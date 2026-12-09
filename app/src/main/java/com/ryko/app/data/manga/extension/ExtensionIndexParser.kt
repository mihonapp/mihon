package com.ryko.app.data.manga.extension

import com.ryko.app.data.manga.MangaSourceEntity
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream

data class AvailableMangaExtension(
    val name: String,
    val packageName: String,
    val extensionLib: String,
    val versionName: String,
    val versionCode: Long,
    val apkUrl: String,
    val sources: List<MangaSourceEntity>,
    val explicitlySafe: Boolean = false
)

data class ParsedExtensionCatalog(
    val repositoryName: String,
    val extensions: List<AvailableMangaExtension>
) {
    val sources: List<MangaSourceEntity> get() = extensions.flatMap { it.sources }
}

/**
 * Parser for the current Mihon/Yōkai index.pb schema.
 * Only explicitly SAFE content-warning entries are exposed in this teen-safe build.
 */
@OptIn(ExperimentalSerializationApi::class)
object ExtensionIndexParser {
    private const val MAX_INDEX_BYTES = 24 * 1024 * 1024

    fun parse(payload: ByteArray, repositoryId: String): ParsedExtensionCatalog {
        require(payload.isNotEmpty() && payload.size <= MAX_INDEX_BYTES) {
            "Repository index is empty or exceeds the size limit."
        }
        val bytes = if (payload.size >= 2 &&
            payload[0] == 0x1f.toByte() && payload[1] == 0x8b.toByte()
        ) {
            GZIPInputStream(ByteArrayInputStream(payload)).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_INDEX_BYTES) { "Decompressed repository index is too large." }
                    output.write(buffer, 0, count)
                }
                output.toByteArray()
            }
        } else payload

        val index = try {
            ProtoBuf.decodeFromByteArray(ExtensionIndexDto.serializer(), bytes)
        } catch (_: Exception) {
            throw IllegalArgumentException("Repository index is not a supported protobuf index.")
        }

        val listedExtensions = index.extensionList?.extensions
            ?: throw IllegalArgumentException(
                if (index.extensionListUrl != null) {
                    "This repository uses a remote extension-list format that is not supported yet."
                } else {
                    "Repository index does not contain an embedded extension list."
                }
            )

        val compatible = listedExtensions.filter { extension ->
            extension.contentWarning == ExtensionIndexDto.ContentWarning.SAFE &&
                extension.packageName.isNotBlank() &&
                extension.extensionLib.isCompatibleExtensionLib() &&
                extension.resources?.apkUrl?.startsWith("https://", ignoreCase = true) == true
        }.map { extension ->
            val sources = extension.sources
                .filter { it.id > 0L && it.name.isNotBlank() && it.language.isNotBlank() }
                .map { source ->
                    MangaSourceEntity(
                        id = "${extension.packageName}:${source.id}",
                        packageName = extension.packageName,
                        repositoryId = repositoryId,
                        sourceKey = source.id.toString(),
                        name = source.name,
                        language = source.language,
                        versionName = extension.versionName,
                        isInstalled = false,
                        isEnabled = true,
                        isNsfw = false,
                        updatedAt = System.currentTimeMillis()
                    )
                }
            AvailableMangaExtension(
                name = extension.name,
                packageName = extension.packageName,
                extensionLib = extension.extensionLib,
                versionName = extension.versionName,
                versionCode = extension.versionCode,
                apkUrl = extension.resources!!.apkUrl,
                sources = sources,
                explicitlySafe = true
            )
        }
        return ParsedExtensionCatalog(index.name, compatible)
    }

    private fun String.isCompatibleExtensionLib(): Boolean {
        val match = Regex("""^(\d+)\.(\d+)(?:\.\d+)?$""").matchEntire(trim()) ?: return false
        val major = match.groupValues[1].toIntOrNull() ?: return false
        val minor = match.groupValues[2].toIntOrNull() ?: return false
        return major == 1 && minor in 3..6
    }

    @Serializable
    private data class ExtensionIndexDto(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(2) val badgeLabel: String = "",
        @ProtoNumber(3) val signingKey: String = "",
        @ProtoNumber(4) val contact: Contact? = null,
        @ProtoNumber(101) val extensionList: ExtensionList? = null,
        @ProtoNumber(102) val extensionListUrl: String? = null
    ) {
        @Serializable
        data class Contact(
            @ProtoNumber(1) val website: String = "",
            @ProtoNumber(2) val discord: String? = null
        )

        @Serializable
        data class ExtensionList(
            @ProtoNumber(1) val extensions: List<Extension> = emptyList()
        )

        @Serializable
        data class Extension(
            @ProtoNumber(1) val name: String = "",
            @ProtoNumber(2) val packageName: String = "",
            @ProtoNumber(3) val resources: Resources? = null,
            @ProtoNumber(4) val extensionLib: String = "",
            @ProtoNumber(5) val versionCode: Long = 0,
            @ProtoNumber(6) val versionName: String = "",
            @ProtoNumber(7) val contentWarning: ContentWarning = ContentWarning.UNSPECIFIED,
            @ProtoNumber(8) val sources: List<Source> = emptyList()
        )

        @Serializable
        data class Resources(
            @ProtoNumber(1) val apkUrl: String = "",
            @ProtoNumber(2) val iconUrl: String = ""
        )

        @Serializable
        data class Source(
            @ProtoNumber(1) val id: Long = 0,
            @ProtoNumber(2) val name: String = "",
            @ProtoNumber(3) val language: String = "",
            @ProtoNumber(4) val homeUrl: String = ""
        )

        @Serializable
        enum class ContentWarning {
            @ProtoNumber(0) UNSPECIFIED,
            @ProtoNumber(1) SAFE,
            @ProtoNumber(2) MIXED,
            @ProtoNumber(3) NSFW
        }
    }
}
