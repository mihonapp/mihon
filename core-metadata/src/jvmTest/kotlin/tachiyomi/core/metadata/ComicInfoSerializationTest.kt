package tachiyomi.core.metadata

import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import nl.adaptivity.xmlutil.XmlDeclMode
import nl.adaptivity.xmlutil.core.XmlVersion
import nl.adaptivity.xmlutil.serialization.XML
import org.junit.jupiter.api.Test
import tachiyomi.core.metadata.comicinfo.ComicInfo
import tachiyomi.core.metadata.comicinfo.ComicInfoPublishingStatus
import tachiyomi.core.metadata.comicinfo.copyFromComicInfo
import tachiyomi.core.metadata.comicinfo.getComicInfo
import tachiyomi.core.metadata.tachiyomi.MangaDetails

class ComicInfoSerializationTest {

    private val xml = XML.v1 {
        policy {
            ignoreUnknownChildren()
            autoPolymorphic = true
        }
        xmlDeclMode = XmlDeclMode.Charset
        xmlVersion = XmlVersion.XML10
        setIndent(2)
    }

    @Test
    fun `deserializes real ComicInfo xml and copies metadata to SManga`() {
        val sampleXml = """
            <?xml version='1.0' encoding='utf-8'?>
            <ComicInfo xmlns:xsd="http://www.w3.org/2001/XMLSchema" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <Title>Chapter 1</Title>
              <Series>Fullmetal Alchemist</Series>
              <Number>1</Number>
              <Summary>Two brothers search for the Philosopher's Stone.</Summary>
              <Writer>Hiromu Arakawa</Writer>
              <Penciller>Hiromu Arakawa, Assistant A</Penciller>
              <Inker>Assistant A, Assistant B</Inker>
              <Genre>Action, Adventure</Genre>
              <Tags>Alchemy</Tags>
              <Year>2001</Year>
              <Month>7</Month>
              <Day>12</Day>
              <ty:PublishingStatusTachiyomi xmlns:ty="http://www.w3.org/2001/XMLSchema">Completed</ty:PublishingStatusTachiyomi>
              <ty:Categories xmlns:ty="http://www.w3.org/2001/XMLSchema">Favorites</ty:Categories>
              <mh:SourceMihon xmlns:mh="http://www.w3.org/2001/XMLSchema">Local</mh:SourceMihon>
              <UnknownField>ignored</UnknownField>
            </ComicInfo>
        """.trimIndent()

        val comicInfo = xml.decodeFromString<ComicInfo>(sampleXml)

        comicInfo.title?.value shouldBe "Chapter 1"
        comicInfo.series?.value shouldBe "Fullmetal Alchemist"
        comicInfo.number?.value shouldBe "1"
        comicInfo.year?.value shouldBe 2001
        comicInfo.month?.value shouldBe 7
        comicInfo.day?.value shouldBe 12
        comicInfo.publishingStatus?.value shouldBe "Completed"
        comicInfo.source?.value shouldBe "Local"

        val manga = SManga.create()
        manga.copyFromComicInfo(comicInfo)

        manga.title shouldBe "Fullmetal Alchemist"
        manga.author shouldBe "Hiromu Arakawa"
        manga.artist shouldBe "Hiromu Arakawa, Assistant A, Assistant B"
        manga.description shouldBe "Two brothers search for the Philosopher's Stone."
        manga.genre shouldBe "Action, Adventure, Alchemy, Favorites"
        manga.status shouldBe SManga.COMPLETED
    }

    @Test
    fun `round-trips SManga through ComicInfo xml`() {
        val manga = SManga.create().apply {
            title = "Dungeon Meshi"
            author = "Ryoko Kui"
            artist = "Ryoko Kui"
            description = "Cooking in a dungeon."
            genre = "Fantasy, Comedy"
            status = SManga.PUBLISHING_FINISHED
        }

        val encoded = xml.encodeToString(manga.getComicInfo())
        val decoded = xml.decodeFromString<ComicInfo>(encoded)

        decoded.series?.value shouldBe "Dungeon Meshi"
        decoded.writer?.value shouldBe "Ryoko Kui"
        decoded.penciller?.value shouldBe "Ryoko Kui"
        decoded.summary?.value shouldBe "Cooking in a dungeon."
        decoded.genre?.value shouldBe "Fantasy, Comedy"
        decoded.publishingStatus?.value shouldBe ComicInfoPublishingStatus.PUBLISHING_FINISHED.comicInfoValue
    }

    @Test
    fun `deserializes MangaDetails json`() {
        val json = Json { ignoreUnknownKeys = true }
        val details = json.decodeFromString<MangaDetails>(
            """
            {
              "title": "Witch Hat Atelier",
              "author": "Kamome Shirahama",
              "artist": "Kamome Shirahama",
              "description": "A young girl discovers the secret of magic.",
              "genre": ["Fantasy", "Seinen"],
              "status": 1
            }
            """.trimIndent(),
        )

        details.title shouldBe "Witch Hat Atelier"
        details.author shouldBe "Kamome Shirahama"
        details.artist shouldBe "Kamome Shirahama"
        details.description shouldBe "A young girl discovers the secret of magic."
        details.genre shouldBe listOf("Fantasy", "Seinen")
        details.status shouldBe SManga.ONGOING
    }
}
