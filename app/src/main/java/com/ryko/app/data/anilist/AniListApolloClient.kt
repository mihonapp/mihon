package com.ryko.app.data.anilist

import android.content.Context
import com.apollographql.apollo.ApolloClient
import com.apollographql.cache.normalized.memory.MemoryCacheFactory
import com.apollographql.cache.normalized.sql.SqlNormalizedCacheFactory
import com.ryko.app.data.anilist.graphql.cache.Cache.cache
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared authenticated Apollo clients.
 *
 * Each AniList account gets an isolated persistent cache so a sign-out/sign-in
 * with another account cannot expose the previous account's cached profile.
 */
object AniListApolloClient {
    private const val ENDPOINT = "https://graphql.anilist.co"
    private const val MEMORY_CACHE_BYTES = 8L * 1024L * 1024L

    @Volatile
    private var appContext: Context? = null

    private val clients = ConcurrentHashMap<String, ApolloClient>()

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    fun forToken(token: String): ApolloClient {
        require(token.isNotBlank()) { "AniList is not connected." }
        val context = checkNotNull(appContext) {
            "AniList Apollo client has not been initialized."
        }
        val accountKey = token.sha256().take(24)
        return clients.getOrPut(accountKey) {
            val cacheFactory = MemoryCacheFactory(maxSizeBytes = MEMORY_CACHE_BYTES)
                .chain(SqlNormalizedCacheFactory(context, "ryko-anilist-$accountKey.db"))

            ApolloClient.Builder()
                .serverUrl(ENDPOINT)
                .addHttpHeader("Authorization", "Bearer $token")
                .addHttpHeader("Accept", "application/json")
                .addHttpHeader("Referer", "https://anilist.co")
                .cache(cacheFactory)
                .build()
        }
    }

    private fun String.sha256(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
}
