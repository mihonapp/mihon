package eu.kanade.tachiyomi.data.track.extension

import android.content.Context
import eu.kanade.domain.track.model.toDbTrack
import eu.kanade.domain.track.model.toDomainTrack
import eu.kanade.domain.track.service.TrackPreferences
import eu.kanade.tachiyomi.data.track.TrackerDependencies
import eu.kanade.tachiyomi.data.track.TrackerManager
import eu.kanade.tachiyomi.data.track.extension.ExtensionTracker.Companion.COMPLETED
import eu.kanade.tachiyomi.data.track.extension.ExtensionTracker.Companion.READING
import eu.kanade.tachiyomi.data.track.extension.ExtensionTracker.Companion.UNREAD
import eu.kanade.tachiyomi.data.track.komga.Komga
import eu.kanade.tachiyomi.data.track.trackedEntry
import eu.kanade.tachiyomi.extension.model.Extension
import eu.kanade.tachiyomi.source.ProgressSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.ReadingProgress
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.track.model.Track

class ExtensionTrackerTest {

    private val firstServer = progressSource(1)
    private val secondServer = progressSource(2)
    private val otherExtensionSource = progressSource(3)
    private val plainSource = mockk<Source> { every { id } returns 4 }

    private val extensions = listOf(
        extension("servers", firstServer, secondServer),
        extension("other", otherExtensionSource),
        extension("plain", plainSource),
    )
    private val installedSources = extensions.flatMap { it.sources }

    private var syncedPackages = setOf("servers", "plain")

    private val tracker = ExtensionTracker(
        dependencies = TrackerDependencies(
            context = mockk<Context>(relaxed = true),
            trackPreferences = mockk<TrackPreferences> {
                every { syncedExtensions } returns mockk<Preference<Set<String>>>(relaxed = true) {
                    every { get() } answers { syncedPackages }
                }
            },
            networkHelper = lazyOf(mockk()),
            addTracks = lazyOf(mockk()),
            upsertTrack = lazyOf(mockk()),
        ),
        extensionManager = lazyOf(
            mockk {
                coEvery { getExtensionPackage(any()) } answers {
                    extensions.find { extension -> extension.sources.any { it.id == firstArg<Long>() } }?.pkgName
                }
            },
        ),
        sourceManager = lazyOf(
            mockk { coEvery { getOrStub(any()) } answers { installedSources.first { it.id == firstArg<Long>() } } },
        ),
        // Each entry has the id of its source
        getManga = lazyOf(mockk { coEvery { await(any<Long>()) } answers { entryOf(firstArg()) } }),
    )

    private val komga = mockk<Komga> {
        every { id } returns 6
        every { isLoggedIn } returns true
        coEvery { accept(any()) } answers { firstArg<Source>() == firstServer }
    }

    private val trackerManager = TrackerManager(
        myAnimeList = mockk { every { isLoggedIn } returns false },
        aniList = mockk { every { isLoggedIn } returns false },
        kitsu = mockk { every { isLoggedIn } returns false },
        shikimori = mockk { every { isLoggedIn } returns false },
        bangumi = mockk { every { isLoggedIn } returns false },
        komga = komga,
        mangaUpdates = mockk { every { isLoggedIn } returns false },
        kavita = mockk { every { isLoggedIn } returns false },
        suwayomi = mockk { every { isLoggedIn } returns false },
        hikka = mockk { every { isLoggedIn } returns false },
        mangaBaka = mockk { every { isLoggedIn } returns false },
        comick = mockk { every { isLoggedIn } returns false },
        extensionTracker = tracker,
    )

    @Test
    fun `only sources that keep progress in extensions turned on are accepted`() = runTest {
        installedSources.filter { tracker.accept(it) } shouldContainExactly listOf(firstServer, secondServer)
    }

    @ParameterizedTest
    @CsvSource("0.0, 9, $UNREAD", "3.5, 9, $READING", "9.0, 9, $COMPLETED", "9.0, 0, $READING")
    fun `the status follows the progress of the source`(read: Double, total: Long, status: Long) = runTest {
        coEvery { firstServer.getReadingProgress(any()) } returns ReadingProgress(read, total)

        val track = tracker.match(entryOf(1))

        track.last_chapter_read shouldBe read
        track.total_chapters shouldBe total
        track.status shouldBe status
    }

    @Test
    fun `progress is only sent to the source of the entry`() = runTest {
        val track = trackOf(sourceId = 2).toDbTrack().apply { last_chapter_read = 4.0 }

        val _ = tracker.update(track, didReadChapter = true)

        coVerify(exactly = 1) { secondServer.setReadingProgress(any(), 4.0) }
        coVerify(exactly = 0) { firstServer.setReadingProgress(any(), any()) }
    }

    @Test
    fun `an entry without progress sends nothing`() = runTest {
        val track = trackOf(sourceId = 2).toDbTrack().apply { last_chapter_read = 0.0 }

        tracker.update(track, didReadChapter = false).status shouldBe UNREAD

        coVerify(exactly = 0) { secondServer.setReadingProgress(any(), any()) }
    }

    @Test
    fun `an entry stops syncing when its extension is turned off`() = runTest {
        val tracks = listOf(trackOf(sourceId = 2))
        trackerManager.loggedInTrackers(secondServer, tracks) shouldContainExactly listOf(tracker)

        syncedPackages = setOf("other")

        tracker.isLoggedIn shouldBe true
        trackerManager.loggedInTrackers(secondServer, tracks).shouldBeEmpty()
    }

    @Test
    fun `migrating keeps the track only within the extension`() = runTest {
        syncedPackages = setOf("servers", "other")
        val track = trackOf(sourceId = 1)

        tracker.migrateTrack(track, entryOf(2), firstServer, secondServer)?.trackerId shouldBe tracker.id
        tracker.migrateTrack(track, entryOf(3), firstServer, otherExtensionSource) shouldBe null
        tracker.migrateTrack(track, entryOf(2), null, secondServer) shouldBe null
    }

    @Test
    fun `the extension replaces the built-in tracker for new entries`() = runTest {
        trackerManager.loggedInTrackers(firstServer, emptyList()) shouldContainExactly listOf(tracker)
    }

    @Test
    fun `an entry keeps the built-in tracker it is tracked by`() = runTest {
        val komgaTrack = trackOf(sourceId = 1).copy(trackerId = 6)

        trackerManager.loggedInTrackers(firstServer, listOf(komgaTrack)) shouldContainExactly listOf(komga)
    }

    @Test
    fun `the built-in tracker is used while the extension is turned off`() = runTest {
        syncedPackages = emptySet()

        trackerManager.loggedInTrackers(firstServer, emptyList()) shouldContainExactly listOf(komga)
        trackerManager.loggedInTrackers(plainSource, emptyList()).shouldBeEmpty()
    }

    private fun progressSource(sourceId: Long) = mockk<ProgressSource>(relaxed = true) {
        every { id } returns sourceId
    }

    private fun extension(packageName: String, vararg extensionSources: Source) = mockk<Extension.Loaded> {
        every { pkgName } returns packageName
        every { sources } returns extensionSources.toList()
    }

    private fun entryOf(sourceId: Long) = Manga.create().copy(id = sourceId, source = sourceId, title = "Title")

    private fun trackOf(sourceId: Long): Track {
        return trackedEntry(READING)
            .apply {
                id = 1
                manga_id = sourceId
                tracker_id = tracker.id
            }
            .toDomainTrack()!!
    }
}
