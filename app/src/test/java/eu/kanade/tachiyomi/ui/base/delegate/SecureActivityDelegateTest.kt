package eu.kanade.tachiyomi.ui.base.delegate

import android.content.Context
import android.os.SystemClock
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import mihon.app.di.AppGraph
import mihon.core.metro.GraphProvider
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

class SecureActivityDelegateTest {

    private val preferences = SecurityPreferences(InMemoryPreferenceStore())
    private val context = mockk<Context> {
        val application = mockk<Context>(moreInterfaces = arrayOf(GraphProvider::class))
        every { applicationContext } returns application
        every { (application as GraphProvider<*>).graph } returns mockk<AppGraph> {
            every { securityPreferences } returns preferences
        }
    }

    @BeforeEach
    fun setUp() {
        mockkStatic(SystemClock::class)
        preferences.useAuthenticator.set(true)
        SecureActivityDelegate.unlock()
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(SystemClock::class)
        SecureActivityDelegate.requireUnlock = true
    }

    @ParameterizedTest(name = "delay of {0} minutes, away for {1}")
    @CsvSource(
        "5, 4m 59s, false",
        "5, 5m, true",
        "0, 0s, true",
        "-1, 10d, false",
    )
    fun `locks after the delay`(delay: Int, away: String, isLocked: Boolean) {
        preferences.lockAppAfter.set(delay)

        setTimeSinceBoot(1.days)
        SecureActivityDelegate.onApplicationStopped(context)
        setTimeSinceBoot(1.days + Duration.parse(away))
        SecureActivityDelegate.onApplicationStart(context)

        SecureActivityDelegate.requireUnlock shouldBe isLocked
    }

    private fun setTimeSinceBoot(time: Duration) {
        every { SystemClock.elapsedRealtime() } returns time.inWholeMilliseconds
    }
}
