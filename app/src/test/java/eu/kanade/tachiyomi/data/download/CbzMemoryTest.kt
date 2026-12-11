package eu.kanade.tachiyomi.data.download

import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class CbzMemoryTest {

    @Test
    fun `retries alone then restores concurrency`() = runTest {
        val memory = CbzMemory({ 10 }, { "Memory limit" })
        val finishFirst = CompletableDeferred<Unit>()
        val first = launch(start = CoroutineStart.UNDISPATCHED) {
            memory.download { alone ->
                alone shouldBe false
                memory.reserve(6)
                finishFirst.await()
                memory.release(6)
            }
        }
        val attempts = mutableListOf<Boolean>()
        val second = launch(start = CoroutineStart.UNDISPATCHED) {
            memory.download { alone ->
                attempts += alone
                memory.reserve(6)
                memory.release(6)
            }
        }

        attempts shouldBe listOf(false)
        finishFirst.complete(Unit)
        first.join()
        second.join()
        attempts shouldBe listOf(false, true)
        memory.download { alone -> alone shouldBe false }
    }
}
