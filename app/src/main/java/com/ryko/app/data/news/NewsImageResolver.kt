package com.ryko.app.data.news

import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.net.URI
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Resolves publisher images from feed metadata first and article HTML as a fallback.
 * A failed image URL can be excluded so the next publisher candidate is tried.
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

    fun resolve(
        articleUrl: String,
        feedImageUrl: String?,
        rejectedImageUrl: String? = null
    ): String? {
        if (rejectedImageUrl.isNullOrBlank()) {
            resolved[articleUrl]?.let { return it }
            if (!attempted.add(articleUrl)) {
                return feedImageUrl?.let { normalize(it, articleUrl) }
            }
        }

        val pageImages = runCatching {
            val request = Request.Builder()
                .url(articleUrl)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body ?: return@use emptyList()
                if (body.contentLength() > MAX_HTML_BYTES) return@use emptyList()
                val bytes = body.byteStream().readNBytes(MAX_HTML_BYTES + 1)
                if (bytes.size > MAX_HTML_BYTES) return@use emptyList()
                extractImages(bytes.toString(Charsets.UTF_8), response.request.url.toString())
            }
        }.getOrDefault(emptyList())

        val rejected = rejectedImageUrl?.let { normalize(it, articleUrl) }
        val feedImage = feedImageUrl?.let { normalize(it, articleUrl) }
        val result = (pageImages + listOfNotNull(feedImage))
            .distinct()
            .firstOrNull { it != rejected }

        if (!result.isNullOrBlank() && rejectedImageUrl.isNullOrBlank()) {
            resolved[articleUrl] = result
        }
        return result
    }

    private fun extractImages(html: String, baseUrl: String): List<String> {
        val document = Jsoup.parse(html, baseUrl)
        val candidates = mutableListOf<String>()

        document.select(
            "meta[property=og:image], meta[property=og:image:secure_url], " +
                "meta[name=twitter:image], meta[name=twitter:image:src], " +
                "meta[itemprop=image], link[rel=image_src]"
        ).forEach { element ->
            candidates += element.attr("content").ifBlank { element.attr("href") }
        }

        document.select("article img, main img, figure img, img")
            .take(40)
            .forEach { image ->
                candidates += image.attr("data-src")
                candidates += image.attr("data-lazy-src")
                candidates += image.attr("data-original")
                candidates += image.attr("data-original-src")
                candidates += image.attr("data-orig-file")
                candidates += image.attr("data-medium-file")
                candidates += image.attr("data-large-file")
                candidates += image.attr("data-srcset")
                candidates += image.attr("srcset")
                candidates += image.attr("src")
            }

        return candidates.asSequence()
            .mapNotNull { normalize(it, baseUrl) }
            .distinct()
            .take(MAX_CANDIDATES)
            .toList()
    }

    private fun normalize(value: String, baseUrl: String): String? {
        val raw = firstSrcsetUrl(value)
            .trim()
            .replace("&amp;", "&")
            .replace("&#38;", "&")
            .trim('"', 0x27.toChar(), ' ')
        if (raw.isBlank() || raw.startsWith("data:", true) || raw.startsWith("javascript:", true)) return null

        val absolute = runCatching { URI(baseUrl).resolve(raw).toString() }.getOrNull() ?: return null
        if (!absolute.startsWith("https://", true) || absolute.length > 2048 || absolute.any(Char::isWhitespace)) return null

        val lower = absolute.lowercase(Locale.ROOT)
        if (listOf("logo", "avatar", "sprite", "placeholder", "default-image", "gravatar").any(lower::contains)) return null
        if (lower.substringBefore('?').endsWith(".svg") || lower.substringBefore('?').endsWith(".gif")) return null
        return absolute
    }

    private fun firstSrcsetUrl(value: String): String {
        val raw = value.trim()
        if (raw.isBlank()) return ""
        if (!raw.contains(',') || raw.startsWith("data:", true)) {
            return raw.replace(Regex("""\\s+\\d+(?:\\.\\d+)?[wx]$"""), "").trim()
        }
        return raw.split(',')
            .mapNotNull { candidate ->
                val parts = candidate.trim().split(Regex("""\\s+"""), limit = 2)
                val url = parts.firstOrNull()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                val descriptor = parts.getOrNull(1).orEmpty()
                val width = descriptor.removeSuffix("w").toIntOrNull()
                    ?: descriptor.removeSuffix("x").toDoubleOrNull()?.times(1000)?.toInt()
                    ?: 0
                url to width
            }
            .maxByOrNull { it.second }
            ?.first
            .orEmpty()
    }

    private companion object {
        const val MAX_HTML_BYTES = 2 * 1024 * 1024
        const val MAX_CANDIDATES = 20
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
