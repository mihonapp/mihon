package com.ryko.app.data.carousel

import com.ryko.app.data.anilist.AniListClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class CarouselMedia(
    val id: Int,
    val title: String,
    val bannerUrl: String,
    val fallbackBannerUrl: String = "",
    val custom: Boolean
)

private data class SheetRow(val title: String, val bannerUrl: String, val id: Int)

object GoogleSheetCarouselRepository {
    private const val SPREADSHEET_ID = "1oRz3Sjx9vlJ0QX8lJkP48RhRa6uUAtzGPeu9347o5fw"
    private const val CACHE_TTL_MS = 15 * 60 * 1000L
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var animeCache: Pair<Long, List<CarouselMedia>>? = null
    @Volatile private var mangaCache: Pair<Long, List<CarouselMedia>>? = null

    suspend fun load(type: String, forceRefresh: Boolean = false): List<CarouselMedia> =
        withContext(Dispatchers.IO) {
            val normalizedType = if (type.equals("MANGA", true)) "MANGA" else "ANIME"
            val cached = if (normalizedType == "ANIME") animeCache else mangaCache
            val now = System.currentTimeMillis()
            if (!forceRefresh && cached != null && now - cached.first < CACHE_TTL_MS) return@withContext cached.second

            val trending = AniListClient.discover(normalizedType, "TRENDING_DESC", forceRefresh = forceRefresh)
            val sheetRows = try {
                fetchSheetRows(if (normalizedType == "ANIME") "Anime" else "Manga")
            } catch (_: Exception) {
                emptyList()
            }

            val customBanners = if (sheetRows.isEmpty()) emptyMap() else {
                try {
                    AniListClient.mediaBanners(normalizedType, sheetRows.map { it.id })
                } catch (_: Exception) {
                    emptyMap()
                }
            }
            val customItems = sheetRows.map { row ->
                CarouselMedia(
                    id = row.id,
                    title = row.title,
                    bannerUrl = row.bannerUrl,
                    fallbackBannerUrl = customBanners[row.id].orEmpty(),
                    custom = true
                )
            }

            val result = if (customItems.size >= 5) {
                customItems
            } else {
                val seen = customItems.mapTo(mutableSetOf()) { it.id }
                customItems + trending.asSequence()
                    .filter { it.id !in seen }
                    .map { media ->
                        CarouselMedia(
                            id = media.id,
                            title = media.title.ifBlank { "AniList #${media.id}" },
                            bannerUrl = media.banner.ifBlank { media.cover },
                            fallbackBannerUrl = media.cover,
                            custom = false
                        )
                    }
                    .filter { it.bannerUrl.isNotBlank() }
                    .take((5 - customItems.size).coerceAtLeast(0))
                    .toList()
            }.distinctBy { it.id }

            if (normalizedType == "ANIME") animeCache = now to result else mangaCache = now to result
            result
        }

    private fun fetchSheetRows(sheetName: String): List<SheetRow> {
        val urls = listOf(
            "https://docs.google.com/spreadsheets/d/$SPREADSHEET_ID/export?format=csv&sheet=$sheetName",
            "https://docs.google.com/spreadsheets/d/$SPREADSHEET_ID/gviz/tq?tqx=out:csv&sheet=$sheetName"
        )
        var csv = ""
        var lastError: Exception? = null
        for (url in urls) {
            try {
                val request = Request.Builder().url(url)
                    .header("User-Agent", "Mozilla/5.0 (compatible; Ryko-Android/1.0)")
                    .header("Accept", "text/csv,text/plain,*/*")
                    .get().build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IllegalStateException("Google Sheet unavailable (${response.code}).")
                    val body = response.body?.string().orEmpty()
                    if (body.isNotBlank() && !body.trimStart().startsWith("<")) {
                        csv = body
                        break
                    }
                }
            } catch (error: Exception) {
                lastError = error
            }
        }
        if (csv.isBlank()) throw lastError ?: IllegalStateException("Google Sheet returned no CSV data.")
        val rows = parseCsv(csv)
            if (rows.isEmpty()) return emptyList()
            val headers = rows.first().map { it.trim().removePrefix("\uFEFF").lowercase() }
            val titleIndex = headers.indexOf("title")
            val bannerIndex = headers.indexOf("banner url")
            val idIndex = headers.indexOf("anilist id")
            if (bannerIndex < 0 || idIndex < 0) throw IllegalStateException("Expected Title, Banner URL, AniList ID columns.")
            return rows.drop(1).mapNotNull { cells ->
                val id = cells.getOrNull(idIndex)?.trim()?.toIntOrNull() ?: return@mapNotNull null
                val banner = cells.getOrNull(bannerIndex)?.trim()?.trim('"')?.removePrefix("=IMAGE(")?.trimEnd(')')?.trim('"').orEmpty()
                if (id <= 0 || !(banner.startsWith("https://") || banner.startsWith("http://"))) return@mapNotNull null
                val title = if (titleIndex >= 0) cells.getOrNull(titleIndex)?.trim().orEmpty() else ""
                SheetRow(title, banner, id)
            }.distinctBy { it.id }
        }
    }

    private fun parseCsv(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < input.length) {
            val char = input[index]
            when {
                char == '"' && quoted && index + 1 < input.length && input[index + 1] == '"' -> {
                    cell.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == ',' && !quoted -> {
                    row += cell.toString()
                    cell.clear()
                }
                (char == '\n' || char == '\r') && !quoted -> {
                    row += cell.toString()
                    cell.clear()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = mutableListOf()
                    if (char == '\r' && index + 1 < input.length && input[index + 1] == '\n') index++
                }
                else -> cell.append(char)
            }
            index++
        }
        row += cell.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }
}
