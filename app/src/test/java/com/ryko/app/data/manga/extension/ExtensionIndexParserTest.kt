package com.ryko.app.data.manga.extension

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.protobuf.ProtoBuf
import kotlinx.serialization.protobuf.ProtoNumber
import kotlinx.serialization.protobuf.encodeToByteArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

@OptIn(ExperimentalSerializationApi::class)
class ExtensionIndexParserTest {
    @Test
    fun exposesOnlyExplicitlySafeCompatibleExtensions() {
        val index = FixtureIndex(
            name = "Sample",
            extensionList = FixtureList(
                listOf(
                    FixtureExtension("Safe", "org.example.safe", "1.6", FixtureWarning.SAFE),
                    FixtureExtension("Mixed", "org.example.mixed", "1.6", FixtureWarning.MIXED),
                    FixtureExtension("Unknown", "org.example.unknown", "1.6", FixtureWarning.UNSPECIFIED),
                    FixtureExtension("Incompatible", "org.example.old", "1.2", FixtureWarning.SAFE)
                )
            )
        )
        val parsed = ExtensionIndexParser.parse(
            ProtoBuf.encodeToByteArray(FixtureIndex.serializer(), index),
            "https://repo.example"
        )
        assertEquals(listOf("org.example.safe"), parsed.extensions.map { it.packageName })
        assertEquals("org.example.safe:42", parsed.sources.single().id)
    }

    @Test
    fun rejectsInvalidProtobuf() {
        assertThrows(IllegalArgumentException::class.java) {
            ExtensionIndexParser.parse(byteArrayOf(0x01, 0x02, 0x03), "https://repo.example")
        }
    }

    @Serializable
    private data class FixtureIndex(
        @ProtoNumber(1) val name: String = "",
        @ProtoNumber(101) val extensionList: FixtureList? = null
    )

    @Serializable
    private data class FixtureList(@ProtoNumber(1) val extensions: List<FixtureExtension> = emptyList())

    @Serializable
    private data class FixtureExtension(
        @ProtoNumber(1) val name: String,
        @ProtoNumber(2) val packageName: String,
        @ProtoNumber(3) val resources: FixtureResources = FixtureResources(),
        @ProtoNumber(4) val extensionLib: String,
        @ProtoNumber(5) val versionCode: Long = 1,
        @ProtoNumber(6) val versionName: String = "1.0",
        @ProtoNumber(7) val contentWarning: FixtureWarning,
        @ProtoNumber(8) val sources: List<FixtureSource> = listOf(FixtureSource())
    )

    @Serializable
    private data class FixtureResources(
        @ProtoNumber(1) val apkUrl: String = "https://example.org/ext.apk"
    )

    @Serializable
    private data class FixtureSource(
        @ProtoNumber(1) val id: Long = 42,
        @ProtoNumber(2) val name: String = "Sample Source",
        @ProtoNumber(3) val language: String = "en"
    )

    @Serializable
    private enum class FixtureWarning {
        @ProtoNumber(0) UNSPECIFIED,
        @ProtoNumber(1) SAFE,
        @ProtoNumber(2) MIXED,
        @ProtoNumber(3) NSFW
    }
}
