package tachiyomi.core.common.preference

import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class JvmPreferenceStoreTest {

    private enum class SampleEnum {
        ALPHA,
        BETA,
        GAMMA,
    }

    @Test
    fun `persists and reloads all preference types`(@TempDir tempDir: File) {
        val file = File(tempDir, "prefs.json").toOkioPath()
        val store = JvmPreferenceStore(file)

        store.getString("str", "default").set("hello")
        store.getLong("lng", 0L).set(9_876_543_210L)
        store.getInt("int", 0).set(42)
        store.getFloat("flt", 0f).set(3.5f)
        store.getBoolean("bool", false).set(true)
        store.getStringSet("set", emptySet()).set(setOf("a", "b"))
        store.getEnum("enum", SampleEnum.ALPHA).set(SampleEnum.GAMMA)
        store.getObjectFromInt(
            key = "obj_int",
            defaultValue = "zero",
            serializer = { it.length },
            deserializer = { "len:$it" },
        ).set("hello")
        store.getEnumSet<SampleEnum>("enum_set", emptySet()).set(setOf(SampleEnum.ALPHA, SampleEnum.BETA))

        val reloaded = JvmPreferenceStore(file)
        reloaded.getString("str", "default").get() shouldBe "hello"
        reloaded.getLong("lng", 0L).get() shouldBe 9_876_543_210L
        reloaded.getInt("int", 0).get() shouldBe 42
        reloaded.getFloat("flt", 0f).get() shouldBe 3.5f
        reloaded.getBoolean("bool", false).get() shouldBe true
        reloaded.getStringSet("set", emptySet()).get() shouldBe setOf("a", "b")
        reloaded.getEnum("enum", SampleEnum.ALPHA).get() shouldBe SampleEnum.GAMMA
        reloaded.getObjectFromInt(
            key = "obj_int",
            defaultValue = "zero",
            serializer = { it.length },
            deserializer = { "len:$it" },
        ).get() shouldBe "len:5"
        reloaded.getEnumSet<SampleEnum>("enum_set", emptySet()).get() shouldBe setOf(SampleEnum.ALPHA, SampleEnum.BETA)
    }

    @Test
    fun `supports getAll, isSet, and delete`(@TempDir tempDir: File) {
        val file = File(tempDir, "prefs.json").toOkioPath()
        val store = JvmPreferenceStore(file)

        val pref = store.getString("key1", "def")
        pref.isSet() shouldBe false
        pref.get() shouldBe "def"

        pref.set("val1")
        store.getInt("key2", 0).set(7)

        pref.isSet() shouldBe true
        store.getAll() shouldContainExactly mapOf(
            "key1" to "val1",
            "key2" to 7,
        )

        pref.delete()
        pref.isSet() shouldBe false
        pref.get() shouldBe "def"
        store.getAll() shouldContainExactly mapOf("key2" to 7)

        val reloaded = JvmPreferenceStore(file)
        reloaded.getString("key1", "def").isSet() shouldBe false
        reloaded.getInt("key2", 0).get() shouldBe 7
    }

    @Test
    fun `emits updates on changes flow`(@TempDir tempDir: File) = runTest {
        val file = File(tempDir, "prefs.json").toOkioPath()
        val store = JvmPreferenceStore(file)
        val pref = store.getString("observed", "init")

        val emissions = mutableListOf<String>()
        val job = launch(Dispatchers.Unconfined) {
            pref.changes().take(3).toList(emissions)
        }

        pref.set("first")
        pref.delete()
        job.join()

        emissions shouldContainExactly listOf("init", "first", "init")
    }

    @Test
    fun `handles 20 concurrent coroutine writes without file corruption`(@TempDir tempDir: File) = runTest {
        val file = File(tempDir, "concurrent_prefs.json").toOkioPath()
        val store = JvmPreferenceStore(file)

        (1..20).map { index ->
            async(Dispatchers.IO) {
                store.getString("key_$index", "").set("value_$index")
            }
        }.awaitAll()

        val reloaded = JvmPreferenceStore(file)
        for (index in 1..20) {
            reloaded.getString("key_$index", "").get() shouldBe "value_$index"
        }
        reloaded.getAll().size shouldBe 20
    }
}
