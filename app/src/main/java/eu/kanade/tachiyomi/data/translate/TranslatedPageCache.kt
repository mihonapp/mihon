package eu.kanade.tachiyomi.data.translate

import android.content.Context
import android.graphics.Bitmap
import eu.kanade.tachiyomi.ui.reader.model.ReaderPage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * On-disk cache of translated pages, keyed by chapter and page index. The reader
 * viewers substitute these files for the original page image when auto-translate
 * is on, so reading continues in the normal pager/webtoon flow.
 */
object TranslatedPageCache {

    /** Empties the cache if it was filled with other translation [settings]. Returns whether it did. */
    fun dropIfSettingsChanged(context: Context, settings: String): Boolean {
        val root = File(context.cacheDir, "translation")
        val marker = File(root, "settings")
        if (marker.exists() && marker.readText() == settings) return false
        root.deleteRecursively()
        root.mkdirs()
        marker.writeText(settings)
        return true
    }

    fun fileFor(context: Context, page: ReaderPage): File {
        val chapterId = page.chapter.chapter.id
        val index = page.chapter.pages?.indexOf(page)?.takeIf { it >= 0 }
            ?: page.number.toInt()
        val dir = File(File(context.cacheDir, "translation"), chapterId.toString())
        return File(dir, "$index.png")
    }

    fun fileIfExists(context: Context, page: ReaderPage): File? =
        fileFor(context, page).takeIf { it.exists() }

    fun save(context: Context, page: ReaderPage, bitmap: Bitmap) {
        val file = fileFor(context, page)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        tmp.renameTo(file)
    }

    /** Sidecar JSON next to the PNG: bubbles with rect, source and current translation. */
    fun dataFileFor(context: Context, page: ReaderPage): File {
        val png = fileFor(context, page)
        return File(png.parentFile, png.nameWithoutExtension + ".json")
    }

    fun saveData(context: Context, page: ReaderPage, bubbles: List<BubbleData>) {
        val array = JSONArray()
        for (bubble in bubbles) {
            array.put(
                JSONObject()
                    .put("rect", JSONArray(bubble.rect.toList()))
                    .put("source", bubble.source)
                    .put("translation", bubble.translation),
            )
        }
        val file = dataFileFor(context, page)
        file.parentFile?.mkdirs()
        file.writeText(array.toString(), Charsets.UTF_8)
    }

    fun loadData(context: Context, page: ReaderPage): List<BubbleData> {
        val file = dataFileFor(context, page)
        if (!file.exists()) return emptyList()
        return try {
            val array = JSONArray(file.readText(Charsets.UTF_8))
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val rect = item.getJSONArray("rect")
                BubbleData(
                    rect = intArrayOf(rect.getInt(0), rect.getInt(1), rect.getInt(2), rect.getInt(3)),
                    source = item.optString("source"),
                    translation = item.optString("translation"),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
