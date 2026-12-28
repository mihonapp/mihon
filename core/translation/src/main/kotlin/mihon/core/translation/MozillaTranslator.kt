package mihon.core.translation

import android.content.Context
import android.os.Build
import io.github.yinvoker.foxlet.ExternalModel
import io.github.yinvoker.foxlet.Foxlet
import io.github.yinvoker.foxlet.LanguagePair
import io.github.yinvoker.foxlet.ModelFiles
import io.github.yinvoker.foxlet.Threading
import java.io.File

/**
 * Translates with the small models Firefox uses, which take each text on its own.
 */
internal class MozillaTranslator private constructor(
    private val engine: Foxlet,
    private val directory: File,
) : TextTranslator {

    override suspend fun translate(
        texts: List<String>,
        language: Language,
        indices: Collection<Int>,
        onTranslated: suspend (index: Int, translation: String) -> Unit,
    ) {
        val model = ExternalModel(
            LanguagePair(language.code, "en"),
            ModelFiles.fromDirectory(File(directory, language.code)),
        )
        val translations = engine.translator.translate(indices.map { texts[it] }, model)
        indices.zip(translations).forEach { (index, translation) -> onTranslated(index, translation) }
    }

    override suspend fun close() = engine.shutdown()

    companion object {
        /** Whether the engine is built for this device. */
        val isSupported: Boolean by lazy {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                try {
                    System.loadLibrary("foxlet")
                    true
                } catch (_: UnsatisfiedLinkError) {
                    false
                }
        }

        suspend fun load(context: Context, directory: File): MozillaTranslator {
            val engine = Foxlet.create(context) {
                translation { threading = Threading.Fixed(fastCoreCount) }
            }
            return MozillaTranslator(engine, directory)
        }
    }
}
