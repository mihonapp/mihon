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
    val customLists: List<String>
)

object AniListAccountApi {
    const val CLIENT_ID = "59267"
    const val REDIRECT_URI = "com.ryko.app://auth"
    const val LOGIN_URL = "https://anilist.co/api/v2/oauth/authorize?client_id=$CLIENT_ID&response_type=token"
    private const val ENDPOINT = "https://graphql.anilist.co"
    private val jsonType = "application/json; charset=utf-8".toMediaType()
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

    /** Full authenticated AniList profile, statistics, favourites, social counts, activity and reviews. */
    suspend fun profile(token: String): JSONObject = graph(token, """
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
              anime(page: 1, perPage: 6) { nodes { id title { userPreferred } } pageInfo { total } }
              manga(page: 1, perPage: 6) { nodes { id title { userPreferred } } pageInfo { total } }
              characters(page: 1, perPage: 6) { nodes { id name { full } } pageInfo { total } }
              staff(page: 1, perPage: 6) { nodes { id name { full } } pageInfo { total } }
              studios(page: 1, perPage: 6) { nodes { id name } pageInfo { total } }
            }
            followers(page: 1, perPage: 1) { pageInfo { total } }
            following(page: 1, perPage: 1) { pageInfo { total } }
            activities(page: 1, perPage: 8, sort: ID_DESC) {
              nodes { ... on ListActivity { id status progress createdAt media { type title { userPreferred } } } }
            }
            reviews(page: 1, perPage: 8, sort: ID_DESC) {
              nodes { id summary score media { title { userPreferred } } }
            }
          }
        }
    """.trimIndent()) { root ->
        root.optJSONObject("data")?.optJSONObject("Viewer")
            ?: throw IllegalStateException("AniList did not return a profile. Please reconnect.")
    }

    suspend fun listPage(
        token: String,
        userId: Int,
        type: String,
        page: Int
    ): List<AniListRemoteEntry> = graph(token, """
        query(${'$'}userId: Int!, ${'$'}type: MediaType!, ${'$'}page: Int!) {
          Page(page: ${'$'}page, perPage: 50) {
            mediaList(userId: ${'$'}userId, type: ${'$'}type) {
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
            query (${'userId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId: Int!) {
              MediaList(userId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }userId, mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId) { id }
            }
        """.trimIndent(), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}userId: Int!, ${'mediaId: Int!) {
              MediaList(userId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }userId, mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId) { id }
            }
        """.trimIndent(), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}mediaId: Int!) {
              MediaList(userId: ${'userId, mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId) { id }
            }
        """.trimIndent(), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}userId, mediaId: ${'mediaId) { id }
            }
        """.trimIndent(), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}mediaId) { id }
            }
        """.trimIndent(), JSONObject().put("userId", userId).put("mediaId", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("MediaList")?.optInt("id")?.takeIf { it > 0 }
        }

    /** Adds immediately with AniList PLANNING status; score and progress remain unset. */
    suspend fun addToList(token: String, mediaId: Int): Int =
        graph(token, """
            mutation (${'mediaId: Int!, ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}mediaId: Int!, ${'status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}status: MediaListStatus!) {
              SaveMediaListEntry(mediaId: ${'mediaId, status: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}mediaId, status: ${'status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}status) { id }
            }
        """.trimIndent(), JSONObject().put("mediaId", mediaId).put("status", "PLANNING")) { root ->
            root.optJSONObject("data")?.optJSONObject("SaveMediaListEntry")?.optInt("id")
                ?.takeIf { it > 0 } ?: throw IllegalStateException("AniList did not confirm the new entry.")
        }

    suspend fun deleteListEntry(token: String, entryId: Int): Boolean =
        graph(token, """
            mutation (${'id: Int!) { DeleteMediaListEntry(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}id: Int!) { DeleteMediaListEntry(id: ${'id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}id) { deleted } }
        """.trimIndent(), JSONObject().put("id", entryId)) { root ->
            root.optJSONObject("data")?.optJSONObject("DeleteMediaListEntry")?.optBoolean("deleted") ?: false
        }

    suspend fun isFavourite(token: String, mediaId: Int): Boolean =
        graph(token, """
            query (${'id: Int!) { Media(id: ${ '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
 }id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}id: Int!) { Media(id: ${'id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
    }
}id) { isFavourite } }
        """.trimIndent(), JSONObject().put("id", mediaId)) { root ->
            root.optJSONObject("data")?.optJSONObject("Media")?.optBoolean("isFavourite") ?: false
        }

    suspend fun toggleFavourite(token: String, mediaType: String, mediaId: Int): Boolean {
        require(mediaType == "ANIME" || mediaType == "MANGA") { "Unsupported favourite type." }
        val variable = if (mediaType == "ANIME") "animeId" else "mangaId"
        val dollar = '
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}

        val query = """
            mutation ($dollar$variable: Int!) {
              ToggleFavourite($variable: $dollar$variable) {
                anime { nodes { id } }
                manga { nodes { id } }
              }
            }
        """.trimIndent()
        return graph(token, query, JSONObject().put(variable, mediaId)) { root ->
            val favourites = root.optJSONObject("data")?.optJSONObject("ToggleFavourite")
                ?: throw IllegalStateException("AniList did not confirm the favourite change.")
            val key = if (mediaType == "ANIME") "anime" else "manga"
            val nodes = favourites.optJSONObject(key)?.optJSONArray("nodes") ?: JSONArray()
            (0 until nodes.length()).any { nodes.optJSONObject(it)?.optInt("id") == mediaId }
        }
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
            if (response.code == 401) throw IllegalStateException("AniList login expired. Please reconnect your account.")
            if (!response.isSuccessful) throw IllegalStateException("AniList request failed (${response.code}).")
            val result = JSONObject(body)
            if (result.has("errors")) {
                val message = result.optJSONArray("errors")?.optJSONObject(0)?.optString("message")
                throw IllegalStateException(message ?: "AniList returned an error.")
            }
            parse(result)
        }
    }
}
