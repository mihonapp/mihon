package mihon.extension.compat.jvm

import android.app.ShimApplication
import eu.kanade.tachiyomi.data.backup.JvmSourcePreferenceStore
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.NetworkPreferences
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import eu.kanade.tachiyomi.source.online.HttpSource
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.core.common.preference.JvmPreferenceStore
import tachiyomi.domain.source.model.StubSource
import tachiyomi.domain.source.repository.StubSourceRepository
import tachiyomi.source.local.LocalSource
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream

class SampleDesktopHttpSource : HttpSource() {
    override val name: String = "Sample Desktop Source"
    override val baseUrl: String = "https://sample.example.com"
    override val lang: String = "en"
    override val supportsLatest: Boolean = true
}

class SampleDesktopSourceFactory : SourceFactory {
    override fun createSources(): List<Source> = listOf(SampleDesktopHttpSource())
}

class JvmExtensionManagerTest {

    @Test
    fun `installs JAR extension, exposes sources via JvmSourceManager, and uninstalls cleanly`(
        @TempDir tempDir: File,
    ) = runTest {
        val cacheDir = File(tempDir, "cache").apply { mkdirs() }
        val prefsDir = File(tempDir, "source-prefs").toOkioPath()
        val extensionsDir = File(tempDir, "extensions").apply { mkdirs() }

        val networkPrefs = NetworkPreferences(
            preferenceStore = JvmPreferenceStore(File(tempDir, "network-prefs.json").toOkioPath()),
            isDebugBuild = false,
        )
        val networkHelper = NetworkHelper(cacheDir = cacheDir, preferences = networkPrefs)
        val application = ShimApplication(JvmSourcePreferenceStore(prefsDir), cacheDir)
        JvmInjektBootstrap.initialize(networkHelper = networkHelper, application = application)

        val jarFile = createExtensionJar(
            targetFile = File(tempDir, "sample-ext.jar"),
            pkgName = "eu.kanade.tachiyomi.extension.en.sampledesktop",
            name = "Sample Desktop Extension",
            versionName = "1.4.1",
            sourceClass = SampleDesktopSourceFactory::class.java.name,
            classesToInclude = listOf(
                SampleDesktopHttpSource::class.java,
                SampleDesktopSourceFactory::class.java,
            ),
        )

        val localSource = mockk<LocalSource>(relaxed = true) {
            every { id } returns LocalSource.ID
            every { name } returns "Local source"
            every { lang } returns "other"
        }
        val stubRepo = InMemoryStubSourceRepository()
        val loader = JvmExtensionLoader(DexToJarConverter(cacheDir))
        val extensionManager = JvmExtensionManager(extensionsDir, loader)
        val bgScope = TestScope(UnconfinedTestDispatcher(testScheduler))
        val sourceManager = JvmSourceManager(
            scope = bgScope,
            extensionManager = extensionManager,
            stubSourceRepository = stubRepo,
            localSource = localSource,
        )

        try {
            // LocalSource is available before any extension is installed
            sourceManager.get(LocalSource.ID) shouldBe localSource

            // Install JAR extension
            val installed = extensionManager.installExtension(jarFile)
            installed.loadError.shouldBeNull()
            installed.pkgName shouldBe "eu.kanade.tachiyomi.extension.en.sampledesktop"
            installed.sources.size shouldBe 1

            val dynamicSource = installed.sources.first()
            dynamicSource.shouldBeInstanceOf<HttpSource>()
            dynamicSource.name shouldBe "Sample Desktop Source"

            // JvmSourceManager exposes LocalSource + dynamically loaded HttpSource + StubSource fallback
            sourceManager.get(dynamicSource.id).shouldNotBeNull().name shouldBe "Sample Desktop Source"
            sourceManager.getOnlineSources().map { it.id } shouldContain dynamicSource.id
            sourceManager.getAll().map { it.id } shouldContain LocalSource.ID
            sourceManager.getAll().map { it.id } shouldContain dynamicSource.id

            val unknownId = 987_654_321L
            val stub = sourceManager.getOrStub(unknownId)
            stub.shouldBeInstanceOf<StubSource>()
            stub.id shouldBe unknownId

            // Uninstall removes extension and source cleanly
            extensionManager.uninstallExtension(installed.pkgName) shouldBe true
            extensionManager.installedExtensions.value.isEmpty() shouldBe true
            sourceManager.get(dynamicSource.id).shouldBeNull()
            sourceManager.getOnlineSources().map { it.id } shouldNotContain dynamicSource.id
        } finally {
            extensionManager.close()
        }
    }

    @Test
    fun `broken extension is isolated and does not crash manager`(@TempDir tempDir: File) {
        val cacheDir = File(tempDir, "cache").apply { mkdirs() }
        val extensionsDir = File(tempDir, "extensions").apply { mkdirs() }
        val brokenJar = File(extensionsDir, "broken.jar")
        brokenJar.writeText("not a valid zip file")

        val loader = JvmExtensionLoader(DexToJarConverter(cacheDir))
        val extensionManager = JvmExtensionManager(extensionsDir, loader)
        try {
            extensionManager.installedExtensions.value.size shouldBe 1
            val broken = extensionManager.installedExtensions.value.first()
            broken.sources shouldBe emptyList()
            broken.loadError.shouldNotBeNull()
        } finally {
            extensionManager.close()
        }
    }

    private fun createExtensionJar(
        targetFile: File,
        pkgName: String,
        name: String,
        versionName: String,
        sourceClass: String,
        classesToInclude: List<Class<*>>,
    ): File {
        JarOutputStream(targetFile.outputStream()).use { jos ->
            jos.putNextEntry(JarEntry(JvmExtensionLoader.JAR_PROPERTIES_PATH))
            val props = """
                pkgName=$pkgName
                name=$name
                versionName=$versionName
                sourceClass=$sourceClass
            """.trimIndent()
            jos.write(props.toByteArray(StandardCharsets.UTF_8))
            jos.closeEntry()

            for (clazz in classesToInclude) {
                val resourcePath = clazz.name.replace('.', '/') + ".class"
                val classBytes = clazz.classLoader.getResourceAsStream(resourcePath)!!.use { it.readBytes() }
                jos.putNextEntry(JarEntry(resourcePath))
                jos.write(classBytes)
                jos.closeEntry()
            }
        }
        return targetFile
    }

    private class InMemoryStubSourceRepository : StubSourceRepository {
        private val stubs = MutableStateFlow<Map<Long, StubSource>>(emptyMap())

        override fun subscribeAll(): Flow<List<StubSource>> =
            MutableStateFlow(stubs.value.values.toList())

        override suspend fun getStubSource(id: Long): StubSource? = stubs.value[id]

        override suspend fun upsertStubSource(id: Long, lang: String, name: String) {
            stubs.value = stubs.value + (id to StubSource(id = id, lang = lang, name = name))
        }
    }
}
