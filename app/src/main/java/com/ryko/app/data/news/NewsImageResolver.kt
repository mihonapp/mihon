package com.ryko.app.data.news

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Resolves publisher article artwork from the article page itself.
 * RSS media fields are only a fallback because feeds vary widely in their image metadata.
 */
internal class NewsImageResolver {
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val resolved = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val attempted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun resolve(articleUrl: String, feedImageUrl: String?): String? {
        resolved[articleUrl]?.let { return it }
        if (!attempted.add(articleUrl)) return feedImageUrl?.takeIf(String::isNotBlank)

        val pageImage = runCatching {
            val request = Request.Builder()
                .url(articleUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                if (body.contentLength() > MAX_HTML_BYTES) return@use null
                // Bound the read even when the publisher does not send Content-Length.
                val bytes = body.byteStream().readNBytes(MAX_HTML_BYTES + 1)
                if (bytes.size > MAX_HTML_BYTES) return@use null
                val html = bytes.toString(Charsets.UTF_8)
                extractImage(html, response.request.url.toString())
            }
        }.getOrNull()

        val result = pageImage ?: normalize(feedImageUrl.orEmpty(), articleUrl)
        if (!result.isNullOrBlank()) resolved[articleUrl] = result
        return result
    }

    private fun extractImage(html: String, baseUrl: String): String? {
        val document = Jsoup.parse(html, baseUrl)
        val metadata = document.select(
            "meta[property=og:image], meta[property=og:image:secure_url], " +
                "meta[name=twitter:image], meta[name=twitter:image:src], meta[itemprop=image]"
        ).map { it.attr("content") }.toMutableList()

        document.select("link[rel=image_src]").forEach { metadata += it.attr("href") }

        // Metadata is preferred. If absent, inspect actual article images and lazy-load attributes.
        val embedded = document.select("article img, main img, figure img, img")
            .take(30)
            .flatMap { image ->
                listOf(
                    image.attr("data-src"),
                    image.attr("data-lazy-src"),
                    image.attr("data-original"),
                    largestSrcset(image.attr("srcset")),
                    image.attr("src")
                )
            }
        return (metadata + embedded)
            .asSequence()
            .mapNotNull { normalize(it, baseUrl) }
            .firstOrNull()
    }

    private fun largestSrcset(value: String): String {
        if (value.isBlank()) return ""
        return value.split(',')
            .mapNotNull { item ->
                val parts = item.trim().split(Regex("\\s+"), limit = 2)
                val url = parts.firstOrNull().orEmpty()
                val descriptor = parts.getOrNull(1).orEmpty()
                val width = descriptor.removeSuffix("w").toIntOrNull()
                    ?: descriptor.removeSuffix("x").toDoubleOrNull()?.times(1000)?.toInt()
                    ?: 0
                url.takeIf(String::isNotBlank)?.let { it to width }
            }
            .maxByOrNull { it.second }?.first.orEmpty()
    }

    private fun normalize(value: String, baseUrl: String): String? {
        val raw = value.trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .trim('"', 0x27.toChar(), ' ')
        if (raw.isBlank() || raw.startsWith("data:", true) || raw.startsWith("javascript:", true)) return null
        val absolute = runCatching { URI(baseUrl).resolve(raw).toString() }.getOrNull() ?: return null
        if (!absolute.startsWith("https://", true) || absolute.length > 2048 || absolute.any(Char::isWhitespace)) return null
        val lower = absolute.lowercase(Locale.ROOT)
        if (listOf("logo", "avatar", "icon", "sprite", "placeholder", "default-image").any(lower::contains)) return null
        if (listOf(".svg", ".gif").any(lower::contains)) return null
        return absolute
    }

    private companion object {
        const val MAX_HTML_BYTES = 2 * 1024 * 1024
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
