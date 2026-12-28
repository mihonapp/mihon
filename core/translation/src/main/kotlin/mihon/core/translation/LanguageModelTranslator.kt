package mihon.core.translation

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.Buffer
import java.io.File

/**
 * Translates with a language model that knows the rest of the page, as who or what a line is about often only shows in
 * the ones around it.
 */
internal class LanguageModelTranslator(directory: File) : TextTranslator {

    private val model = LanguageModel(File(directory, LANGUAGE_MODEL), CONTEXT_SIZE, fastCoreCount, WRITER_COUNT)

    override suspend fun translate(
        texts: List<String>,
        language: Language,
        indices: Collection<Int>,
        onTranslated: suspend (index: Int, translation: String) -> Unit,
    ) {
        inEvenGroups(texts.indices.toList(), MAX_GROUP_SIZE).forEach { group ->
            val waiting = ArrayDeque(group.filter { it in indices })
            if (waiting.isEmpty()) return@forEach
            model.readOpening(openingFor(group.map { texts[it] }))
            translateGroup(texts, waiting, onTranslated)
        }
    }

    private suspend fun translateGroup(
        texts: List<String>,
        waiting: ArrayDeque<Int>,
        onTranslated: suspend (index: Int, translation: String) -> Unit,
    ) {
        val inProgress = arrayOfNulls<TextInProgress>(WRITER_COUNT)
        while (true) {
            for (writer in inProgress.indices) {
                if (inProgress[writer] != null || waiting.isEmpty()) continue
                val index = waiting.removeFirst()
                inProgress[writer] = TextInProgress(index, texts[index])
                model.start(writer, requestFor(texts[index]))
            }
            if (inProgress.all { it == null }) return

            currentCoroutineContext().ensureActive()
            model.write()
            inProgress.forEachIndexed { writer, text ->
                if (text == null) return@forEachIndexed
                text.translation.write(model.lastWritten(writer))
                if (model.isWriting(writer) && !text.isTooLong) return@forEachIndexed

                model.stop(writer)
                inProgress[writer] = null
                onTranslated(text.index, text.translation.readUtf8().trim())
            }
        }
    }

    override suspend fun close() = model.close()

    private class TextInProgress(val index: Int, private val text: String) {
        val translation = Buffer()

        /** The model can repeat itself without end. */
        val isTooLong get() = translation.size >= 30 + text.length * 6
    }

    private companion object {
        const val CONTEXT_SIZE = 4096
        const val WRITER_COUNT = 8

        /** Reading more lines takes longer than knowing them helps. */
        const val MAX_GROUP_SIZE = 10
    }
}

/** Splits [items] into as few groups as possible. They're even, as the largest one takes the longest. */
internal fun <T> inEvenGroups(items: List<T>, maxSize: Int): List<List<T>> {
    val groupCount = (items.size + maxSize - 1) / maxSize
    return List(groupCount) { group ->
        items.subList(items.size * group / groupCount, items.size * (group + 1) / groupCount)
    }
}

/** What's the same for the requests for each of [texts], which come one after the other on the page. */
internal fun openingFor(texts: List<String>): String {
    return "<|plamo:bos|><|plamo:tag|>dataset<|plamo:msg|>translation" +
        "<|plamo:tag|>context<|plamo:msg|>" + texts.joinToString("\n") +
        "<|plamo:tag|>input<|plamo:msg|>"
}

/** Has the model translate [text]. It tells by itself which language it's in. */
internal fun requestFor(text: String): String {
    return "$text<|plamo:tag|>output<|plamo:key|>lang<|plamo:val|>en<|plamo:msg|>"
}
