package mihon.feature.sharelink

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * A `mihon://manga` link that opens a series from [sourceId] on another device. [sourceName] is there to tell the
 * person what to install when they don't have the source.
 */
data class MangaShareLink(
    val sourceId: Long,
    val url: String,
    val title: String,
    val sourceName: String,
) {

    override fun toString(): String {
        val query = listOf(
            PARAM_SOURCE to sourceId.toString(),
            PARAM_URL to url,
            PARAM_TITLE to title,
            PARAM_SOURCE_NAME to sourceName,
        )
            .joinToString("&") { (name, value) -> "$name=${encode(value)}" }
        return "$SCHEME://$HOST?$query"
    }

    companion object {
        const val SCHEME = "mihon"
        const val HOST = "manga"

        private const val PARAM_SOURCE = "source"
        private const val PARAM_URL = "url"
        private const val PARAM_TITLE = "title"
        private const val PARAM_SOURCE_NAME = "sourceName"

        /** Returns null for anything that isn't a complete share link. */
        fun parse(link: String): MangaShareLink? {
            val uri = runCatching { URI(link) }.getOrNull() ?: return null
            if (uri.scheme != SCHEME || uri.host != HOST) return null

            val params = runCatching {
                uri.rawQuery.orEmpty()
                    .split("&")
                    .filter { it.contains("=") }
                    .associate { param -> param.substringBefore("=") to decode(param.substringAfter("=")) }
            }
                .getOrNull() ?: return null

            val sourceId = params[PARAM_SOURCE]?.toLongOrNull() ?: return null
            val url = params[PARAM_URL]?.ifEmpty { null } ?: return null
            val title = params[PARAM_TITLE]?.ifEmpty { null } ?: return null
            val sourceName = params[PARAM_SOURCE_NAME]?.ifEmpty { null } ?: return null
            return MangaShareLink(sourceId = sourceId, url = url, title = title, sourceName = sourceName)
        }

        // URLEncoder writes form encoding, where a space is "+", but in a URI a space is "%20". The Charset overloads
        // need API 33.
        private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        private fun decode(value: String): String = URLDecoder.decode(value, "UTF-8")
    }
}
