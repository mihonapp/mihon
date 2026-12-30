package eu.kanade.domain.track.store

import androidx.core.content.edit
import eu.kanade.domain.track.store.DelayedTrackingStore.DelayedTrackingItem
import eu.kanade.tachiyomi.InMemorySharedPreferences
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

class DelayedTrackingStoreTest {

    private val preferences = InMemorySharedPreferences()
    private val store = DelayedTrackingStore(
        mockk { every { getSharedPreferences(any(), any()) } returns preferences },
    )

    @Test
    fun `reads items from older versions, which have no days`() {
        preferences.edit { putFloat("5", 3f) }

        store.getItems() shouldContainExactly listOf(DelayedTrackingItem(5, 3f, null, null))
    }
}
