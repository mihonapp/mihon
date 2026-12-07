package com.ryko.app.data.anilist

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.util.concurrent.TimeUnit

/** Stores the user's AniList bearer token encrypted with an Android Keystore AES-GCM key. */
object AniListTokenStore {
    private const val PREFS = "ryko_anilist_auth"
    private const val TOKEN = "encrypted_token"
    private const val IV = "token_iv"
    private const val KEY_ALIAS = "ryko_anilist_token_key"
    val connected = MutableStateFlow(false)

    @Synchronized
    fun save(context: Context, token: String) {
        require(token.isNotBlank()) { "AniList token is empty." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString(IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
        connected.value = true
    }

    @Synchronized
    fun read(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val encrypted = prefs.getString(TOKEN, null) ?: return null
        val iv = prefs.getString(IV, null) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), Charsets.UTF_8).also { connected.value = true }
        } catch (_: Exception) {
            clear(context)
            null
        }
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        connected.value = false
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build())
        return generator.generateKey()
    }
}

data class AniListViewer(
    val id: Int,
    val name: String,
    val avatar: String,
    val banner: String,
    val siteUrl: String
)

data class AniListRemoteEntry(
    val entryId: Int,
    val mediaId: Int,
    val mediaType: String,
    val title: String,
    val cover: String,
    val status: String,
    val score: Double,
    val progress: Int,
    val progressVolumes: Int,
    val repeat: Int,
    val priority: Int,
    val notes: String,
    val isPrivate: Boolean,
    val hiddenFromStatusLists: Boolean,
    val customLists: List<String>,
    val episodes: Int = 0,
    val chapters: Int = 0,
    val volumes: Int = 0,
    val updatedAt: Long = 0L
)

object AniListAccountApi {
    const val CLIENT_ID = "59267"
    const val REDIRECT_URI = "com.ryko.app://auth"
    const val LOGIN_URL = "https://anilist.co/api/v2/oauth/authorize?client_id=$CLIENT_ID&response_type=token"
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val GQL_DOLLAR = 36.toChar().toString()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun viewer(token: String): AniListViewer = graph(token, """
        query {
          Viewer {
            id
            name
            avatar { large }
            bannerImage
            siteUrl
          }
        }
    """.trimIndent()) { root ->
        val node = root.optJSONObject("data")?.optJSONObject("Viewer")
            ?: throw IllegalStateException("AniList did not return an account. Please sign in again.")
        AniListViewer(
            id = node.optInt("id"),
            name = node.optString("name"),
            avatar = node.optJSONObject("avatar")?.optString("large").orEmpty(),
            banner = node.optString("bannerImage"),
            siteUrl = node.optString("siteUrl")
        )
    }



    /** Loads core profile data first; optional sections fail independently. */
    suspend fun profile(token: String): JSONObject {
        val profile = graph(token, """
            query {
              Viewer {
                id name about createdAt avatar { large } bannerImage siteUrl unreadNotificationCount
                statistics {
                  anime {
                    count meanScore standardDeviation minutesWatched episodesWatched
                    statuses(limit: 10) { status count }
                    scores(limit: 20) { score count }
                    genres(limit: 10) { genre count meanScore }
                    tags(limit: 10) { tag { name } count meanScore }
                    lengths(limit: 10) { length count }
                    releaseYears(limit: 10) { releaseYear count }
                    startYears(limit: 10) { startYear count }
                    countries(limit: 10) { country count }
                    formats(limit: 10) { format count }
                    studios(limit: 10) { studio { name } count }
                    staff(limit: 10) { staff { name { full } } count }
                    voiceActors(limit: 10) { voiceActor { name { full } } count }
                  }
                  manga {
                    count meanScore standardDeviation chaptersRead volumesRead
                    statuses(limit: 10) { status count }
                    scores(limit: 20) { score count }
                    genres(limit: 10) { genre count meanScore }
                    tags(limit: 10) { tag { name } count meanScore }
                    lengths(limit: 10) { length count }
                    releaseYears(limit: 10) { releaseYear count }
                    startYears(limit: 10) { startYear count }
                    countries(limit: 10) { country count }
                    formats(limit: 10) { format count }
                    staff(limit: 10) { staff { name { full } } count }
                  }
                }
                favourites {
                  anime(page: 1, perPage: 12) { nodes { id title { userPreferred } coverImage { large } } pageInfo { total } }
                  manga(page: 1, perPage: 12) { nodes { id title { userPreferred } coverImage { large } } pageInfo { total } }
                  characters(page: 1, perPage: 12) { nodes { id name { full } image { large } } pageInfo { total } }
                  staff(page: 1, perPage: 12) { nodes { id name { full } image { large } } pageInfo { total } }
                  studios(page: 1, perPage: 12) { nodes { id name } pageInfo { total } }
                }
              }
            }
        """.trimIndent()) { root ->
            root.optJSONObject("data")?.optJSONObject("Viewer")
                ?: throw IllegalStateException("AniList did not return a profile. Please reconnect.")
        }

        val userId = profile.optInt("id")
        val sectionErrors = JSONObject()
        suspend fun <T> optional(key: String, fallback: T, request: suspend () -> T): T =
            try { request() } catch (failure: Exception) {
                sectionErrors.put(key, failure.message ?: "This section could not be loaded.")
                fallback
            }

        val social = optional("social", JSONObject()) { socialData(token, userId) }
        val activities = optional("activities", JSONArray()) {
            graph(token, """
                query (§userId: Int!) {
                  Page(page: 1, perPage: 20) {
                    activities(userId: §userId, sort: ID_DESC) {
                      ... on ListActivity {
                        id status progress createdAt media {
                          id type title { userPreferred } coverImage { large }
                        }
                      }
                    }
                  }
                }
            """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("userId", userId)) { root ->
                root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("activities") ?: JSONArray()
            }
        }
        val reviews = optional("reviews", JSONArray()) {
            graph(token, """
                query (§userId: Int!) {
                  Page(page: 1, perPage: 20) {
                    reviews(userId: §userId, sort: ID_DESC) {
                      id summary body score createdAt media {
                        id type title { userPreferred } coverImage { large }
                      }
                    }
                  }
                }
            """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("userId", userId)) { root ->
                root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("reviews") ?: JSONArray()
            }
        }
        val animeEntries = optional("animeLibrary", JSONArray()) {
            listPage(token, userId, "ANIME", 1).toJsonArray()
        }
        val mangaEntries = optional("mangaLibrary", JSONArray()) {
            listPage(token, userId, "MANGA", 1).toJsonArray()
        }

        profile.put("followers", social.optJSONObject("followers") ?: JSONObject().put("pageInfo", JSONObject().put("total", 0)))
        profile.put("following", social.optJSONObject("following") ?: JSONObject().put("pageInfo", JSONObject().put("total", 0)))
        profile.put("socialUsers", social)
        profile.put("activities", JSONObject().put("nodes", activities))
        profile.put("reviews", JSONObject().put("nodes", reviews))
        profile.put("animeEntries", animeEntries)
        profile.put("mangaEntries", mangaEntries)
        profile.put("sectionErrors", sectionErrors)
        return profile
    }

    private suspend fun socialData(token: String, userId: Int): JSONObject {
        suspend fun connection(field: String): JSONObject =
            graph(token, """
                query (§userId: Int!) {
                  Page(page: 1, perPage: 20) {
                    $field(userId: §userId, sort: ID) { id name avatar { medium } }
                    pageInfo { total }
                  }
                }
            """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("userId", userId)) { root ->
                val page = root.optJSONObject("data")?.optJSONObject("Page") ?: JSONObject()
                JSONObject()
                    .put("pageInfo", page.optJSONObject("pageInfo") ?: JSONObject().put("total", 0))
                    .put("nodes", page.optJSONArray(field) ?: JSONArray())
            }
        return JSONObject()
            .put("followers", connection("followers"))
            .put("following", connection("following"))
    }

    private fun List<AniListRemoteEntry>.toJsonArray(): JSONArray = JSONArray().apply {
        forEach { entry ->
            put(JSONObject()
                .put("id", entry.entryId)
                .put("status", entry.status)
                .put("score", entry.score)
                .put("progress", entry.progress)
                .put("progressVolumes", entry.progressVolumes)
                .put("updatedAt", entry.updatedAt)
                .put("media", JSONObject()
                    .put("id", entry.mediaId)
                    .put("type", entry.mediaType)
                    .put("title", JSONObject().put("userPreferred", entry.title))
                    .put("coverImage", JSONObject().put("large", entry.cover))
                    .put("episodes", entry.episodes)
                    .put("chapters", entry.chapters)
                    .put("volumes", entry.volumes)))
        }
    }

    suspend fun listPage(
        token: String,
        userId: Int,
        type: String,
        page: Int
    ): List<AniListRemoteEntry> = graph(token, """
        query(${'$'}userId: Int!, ${'$'}type: MediaType!, ${'$'}page: Int!) {
          Page(page: ${'$'}page, perPage: 50) {
            mediaList(userId: ${'
              id status score progress progressVolumes repeat priority notes updatedAt
              private hiddenFromStatusLists customLists
              media {
                id type episodes chapters volumes title { romaji english userPreferred }
                coverImage { large }
              }
            }
          }
        }
    """.trimIndent(), JSONObject().put("userId", userId).put("type", type).put("page", page)) { root ->
        val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("mediaList")
            ?: return@graph emptyList()
        (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val media = row.optJSONObject("media") ?: return@mapNotNull null
            val title = media.optJSONObject("title")
            val custom = row.optJSONArray("customLists")
            AniListRemoteEntry(
                entryId = row.optInt("id"),
                mediaId = media.optInt("id"),
                mediaType = media.optString("type"),
                title = title?.optString("english").takeUnless { it.isNullOrBlank() }
                    ?: title?.optString("romaji").orEmpty(),
                cover = media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                status = row.optString("status"),
                score = row.optDouble("score"),
                progress = row.optInt("progress"),
                progressVolumes = row.optInt("progressVolumes"),
                repeat = row.optInt("repeat"),
                priority = row.optInt("priority"),
                notes = row.optString("notes"),
                isPrivate = row.optBoolean("private"),
                hiddenFromStatusLists = row.optBoolean("hiddenFromStatusLists"),
                customLists = if (custom == null) emptyList() else
                    (0 until custom.length()).map { custom.optString(it) },
                episodes = media.optInt("episodes"),
                chapters = media.optInt("chapters"),
                volumes = media.optInt("volumes"),
                updatedAt = row.optLong("updatedAt")
            )
        }
    }



}userId, type: ${'
              id status score progress progressVolumes repeat priority notes
              private hiddenFromStatusLists customLists
              media {
                id type title { romaji english }
                coverImage { large }
              }
            }
          }
        }
    """.trimIndent(), JSONObject().put("userId", userId).put("type", type).put("page", page)) { root ->
        val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("mediaList")
            ?: return@graph emptyList()
        (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val media = row.optJSONObject("media") ?: return@mapNotNull null
            val title = media.optJSONObject("title")
            val custom = row.optJSONArray("customLists")
            AniListRemoteEntry(
                entryId = row.optInt("id"),
                mediaId = media.optInt("id"),
                mediaType = media.optString("type"),
                title = title?.optString("english").takeUnless { it.isNullOrBlank() }
                    ?: title?.optString("romaji").orEmpty(),
                cover = media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                status = row.optString("status"),
                score = row.optDouble("score"),
                progress = row.optInt("progress"),
                progressVolumes = row.optInt("progressVolumes"),
                repeat = row.optInt("repeat"),
                priority = row.optInt("priority"),
                notes = row.optString("notes"),
                isPrivate = row.optBoolean("private"),
                hiddenFromStatusLists = row.optBoolean("hiddenFromStatusLists"),
                customLists = if (custom == null) emptyList() else
                    (0 until custom.length()).map { custom.optString(it) }
            )
        }
    }



}type, sort: UPDATED_TIME_DESC) {
              id status score progress progressVolumes repeat priority notes
              private hiddenFromStatusLists customLists
              media {
                id type title { romaji english }
                coverImage { large }
              }
            }
          }
        }
    """.trimIndent(), JSONObject().put("userId", userId).put("type", type).put("page", page)) { root ->
        val rows = root.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("mediaList")
            ?: return@graph emptyList()
        (0 until rows.length()).mapNotNull { index ->
            val row = rows.optJSONObject(index) ?: return@mapNotNull null
            val media = row.optJSONObject("media") ?: return@mapNotNull null
            val title = media.optJSONObject("title")
            val custom = row.optJSONArray("customLists")
            AniListRemoteEntry(
                entryId = row.optInt("id"),
                mediaId = media.optInt("id"),
                mediaType = media.optString("type"),
                title = title?.optString("english").takeUnless { it.isNullOrBlank() }
                    ?: title?.optString("romaji").orEmpty(),
                cover = media.optJSONObject("coverImage")?.optString("large").orEmpty(),
                status = row.optString("status"),
                score = row.optDouble("score"),
                progress = row.optInt("progress"),
                progressVolumes = row.optInt("progressVolumes"),
                repeat = row.optInt("repeat"),
                priority = row.optInt("priority"),
                notes = row.optString("notes"),
                isPrivate = row.optBoolean("private"),
                hiddenFromStatusLists = row.optBoolean("hiddenFromStatusLists"),
                customLists = if (custom == null) emptyList() else
                    (0 until custom.length()).map { custom.optString(it) }
            )
        }
    }



    suspend fun findListEntryId(token: String, userId: Int, mediaId: Int): Int? =
        graph(token, """
            query (§userId: Int!, §mediaId: Int!) {
              MediaList(userId: §userId, mediaId: §mediaId) { id }
            }
        """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (§mediaId: Int!, §status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: §mediaId, status: §status) { id }
            }
        """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (§id: Int!) { DeleteMediaListEntry(id: §id) { deleted } }
        """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (§id: Int!) { Media(id: §id) { isFavourite } }
        """.trimIndent().replace("§", GQL_DOLLAR), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val query = """
            mutation (§$variable: Int!) {
              ToggleFavourite($variable: §$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent().replace("§", GQL_DOLLAR)
        graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
        }
        return isFavourite(token, mediaId)
    }

    suspend fun saveListEntry(
        token: String,
        entryId: Int?,
        mediaId: Int,
        status: String,
        score: Double,
        progress: Int,
        progressVolumes: Int,
        repeat: Int,
        priority: Int,
        isPrivate: Boolean,
        notes: String,
        hiddenFromStatusLists: Boolean,
        customLists: List<String>
    ): Int = graph(token, """
        mutation(
          ${'$'}id: Int, ${'$'}mediaId: Int, ${'$'}status: MediaListStatus!,
          ${'$'}score: Float, ${'$'}progress: Int, ${'$'}progressVolumes: Int,
          ${'$'}repeat: Int, ${'$'}priority: Int, ${'$'}private: Boolean,
          ${'$'}notes: String, ${'$'}hiddenFromStatusLists: Boolean, ${'$'}customLists: [String]
        ) {
          SaveMediaListEntry(
            id: ${'$'}id, mediaId: ${'$'}mediaId, status: ${'$'}status,
            score: ${'$'}score, progress: ${'$'}progress, progressVolumes: ${'$'}progressVolumes,
            repeat: ${'$'}repeat, priority: ${'$'}priority, private: ${'$'}private,
            notes: ${'$'}notes, hiddenFromStatusLists: ${'$'}hiddenFromStatusLists,
            customLists: ${'$'}customLists
          ) { id }
        }
    """.trimIndent(), JSONObject().apply {
        if (entryId != null && entryId > 0) put("id", entryId)
        put("mediaId", mediaId)
        put("status", status)
        put("score", score)
        put("progress", progress)
        put("progressVolumes", progressVolumes)
        put("repeat", repeat)
        put("priority", priority)
        put("private", isPrivate)
        put("notes", notes)
        put("hiddenFromStatusLists", hiddenFromStatusLists)
        put("customLists", JSONArray(customLists))
    }) { root ->
        root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
            ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the list update.")
    }

    private suspend fun <T> graph(
        token: String,
        query: String,
        variables: JSONObject = JSONObject(),
        parse: (JSONObject) -> T
    ): T = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("query", query).put("variables", variables)
        val request = Request.Builder().url(ENDPOINT)
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            val result = try {
                JSONObject(body)
            } catch (_: Exception) {
                null
            }
            val graphErrors = result?.optJSONArray("errors")
            if (graphErrors != null && graphErrors.length() > 0) {
                val details = (0 until graphErrors.length()).mapNotNull { index ->
                    graphErrors.optJSONObject(index)?.let { error ->
                        val message = error.optString("message").takeIf { it.isNotBlank() } ?: "Unknown GraphQL error"
                        val locations = error.optJSONArray("locations")
                        val location = locations?.optJSONObject(0)?.let { " (line ${it.optInt("line")}, column ${it.optInt("column")})" }.orEmpty()
                        message + location
                    }
                }.joinToString("; ")
                throw IllegalStateException("AniList GraphQL error: " + details.take(700))
            }
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) {
                val detail = body.take(500).takeIf { it.isNotBlank() } ?: response.message
                throw IllegalStateException("AniList HTTP ${response.code}: ${detail}")
            }
            val parsed = result ?: throw IllegalStateException("AniList returned an unreadable response.")
            parse(parsed)
        }
    }
}
