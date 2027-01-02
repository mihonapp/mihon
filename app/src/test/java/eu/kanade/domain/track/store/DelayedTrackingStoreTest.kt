package eu.kanade.domain.track.store

import androidx.core.content.edit
import eu.kanade.domain.track.store.DelayedTrackingStore.DelayedTrackingItem
import eu.kanade.tachiyomi.InMemorySharedPreferences
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import kotlinx.datetime.LocalDate
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.domain.track.model.TrackDate

class DelayedTrackingStoreTest {

    private val preferences = InMemorySharedPreferences()
    private val store = DelayedTrackingStore(
        mockk { every { getSharedPreferences(any(), any()) } returns preferences },
    )

    @Test
    fun `reads items from older versions, which have no volume and days`() {
        preferences.edit { putFloat("5", 3f) }

        store.getItems() shouldContainExactly listOf(DelayedTrackingItem(5, 0.0, 3.0, null, null))
    }

    @ParameterizedTest
    @CsvSource(
        "4.0, 9.0, 4.0, 10.0",
        "2.0, 11.5, 3.0, 11.5",
        "2.0, 9.0, 3.0, 10.0",
    )
    fun `neither the volume nor the chapter goes back`(
        volume: Double,
        chapter: Double,
        expectedVolume: Double,
        expectedChapter: Double,
    ) {
        val day = TrackDate.Day(LocalDate(2026, 12, 20))
        store.add(5, 3.0, 10.0, day)

        store.add(5, volume, chapter, day)

        store.getItems() shouldContainExactly
            listOf(DelayedTrackingItem(5, expectedVolume, expectedChapter, day, day))
    }

    @Test
    fun `retrying the same fractional chapter keeps its read date`() {
        val firstDay = TrackDate.Day(LocalDate(2026, 12, 20))
        val laterDay = TrackDate.Day(LocalDate(2026, 12, 22))
        store.add(5, 0.0, 1.3, firstDay)

        store.add(5, 0.0, 1.3, laterDay)

        store.getItems() shouldContainExactly
            listOf(DelayedTrackingItem(5, 0.0, 1.3, firstDay, firstDay))
    }
}
