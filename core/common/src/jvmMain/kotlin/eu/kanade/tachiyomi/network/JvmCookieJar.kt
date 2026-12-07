package eu.kanade.tachiyomi.network

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class JvmCookieJar(
    private val storagePath: Path? = null,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val clock: () -> Long = System::currentTimeMillis,
) : ManagedCookieJar {

    private val lock = ReentrantLock()
    private val json = Json { ignoreUnknownKeys = true }
    private val cookies = LinkedHashMap<CookieKey, Cookie>()

    init {
        loadFromDisk()
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        lock.withLock {
            val now = clock()
            for (cookie in cookies) {
                val key = cookie.toKey()
                if (cookie.expiresAt <= now) {
                    this.cookies.remove(key)
                } else {
                    this.cookies[key] = cookie
                }
            }
            persistToDisk()
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = get(url)

    override fun get(url: HttpUrl): List<Cookie> = lock.withLock {
        val now = clock()
        val removedAny = cookies.entries.removeIf { it.value.expiresAt <= now }
        if (removedAny) {
            persistToDisk()
        }
        cookies.values.filter { it.matches(url) }
    }

    /**
     * Parses a `Set-Cookie` style header (e.g. `cf_clearance=token; Path=/; Secure`) for [url]
     * and stores it in this jar so desktop users can import Cloudflare or session cookies.
     */
    fun addCookie(url: HttpUrl, cookieHeader: String): Boolean {
        val parsed = Cookie.parse(url, cookieHeader) ?: return false
        saveFromResponse(url, listOf(parsed))
        return true
    }

    fun addCookie(url: String, cookieHeader: String): Boolean {
        val httpUrl = url.toHttpUrlOrNull() ?: return false
        return addCookie(httpUrl, cookieHeader)
    }

    @IgnorableReturnValue
    override fun remove(url: HttpUrl, cookieNames: List<String>?, maxAge: Int): Int = lock.withLock {
        val keysToRemove = cookies.entries
            .filter { (_, cookie) ->
                cookie.matches(url) && (cookieNames == null || cookie.name in cookieNames)
            }
            .map { it.key }

        keysToRemove.forEach { cookies.remove(it) }
        if (keysToRemove.isNotEmpty()) {
            persistToDisk()
        }
        keysToRemove.size
    }

    override fun removeAll() {
        lock.withLock {
            cookies.clear()
            persistToDisk()
        }
    }

    fun clear() = removeAll()

    private fun loadFromDisk() {
        val path = storagePath ?: return
        if (!fileSystem.exists(path)) return

        val stored = try {
            val raw = fileSystem.read(path) { readUtf8() }
            if (raw.isBlank()) return
            json.decodeFromString<List<StoredCookie>>(raw)
        } catch (_: Exception) {
            return
        }

        val now = clock()
        for (entry in stored) {
            if (entry.expiresAt <= now) continue
            val cookie = entry.toOkHttpCookie() ?: continue
            cookies[cookie.toKey()] = cookie
        }
    }

    private fun persistToDisk() {
        val path = storagePath ?: return
        val parent = path.parent
        if (parent != null && !fileSystem.exists(parent)) {
            fileSystem.createDirectories(parent)
        }

        val now = clock()
        val payload = cookies.values
            .filter { it.expiresAt > now }
            .map { it.toStoredCookie() }
        val encoded = json.encodeToString(payload)

        val tempFileName = "${path.name}.${UUID.randomUUID()}.tmp"
        val tempPath = parent?.resolve(tempFileName) ?: tempFileName.toPath()
        try {
            fileSystem.write(tempPath) { writeUtf8(encoded) }
            fileSystem.atomicMove(tempPath, path)
        } catch (e: Exception) {
            fileSystem.delete(tempPath, mustExist = false)
            throw e
        }
    }

    private data class CookieKey(
        val domain: String,
        val path: String,
        val name: String,
    )

    @Serializable
    private data class StoredCookie(
        val name: String,
        val value: String,
        val expiresAt: Long,
        val domain: String,
        val path: String,
        val secure: Boolean,
        val httpOnly: Boolean,
        val hostOnly: Boolean,
    ) {
        fun toOkHttpCookie(): Cookie? = try {
            Cookie.Builder()
                .name(name)
                .value(value)
                .expiresAt(expiresAt)
                .path(path)
                .apply {
                    if (hostOnly) hostOnlyDomain(domain) else domain(domain)
                    if (secure) secure()
                    if (httpOnly) httpOnly()
                }
                .build()
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private fun Cookie.toKey() = CookieKey(domain = domain, path = path, name = name)

    private fun Cookie.toStoredCookie() = StoredCookie(
        name = name,
        value = value,
        expiresAt = expiresAt,
        domain = domain,
        path = path,
        secure = secure,
        httpOnly = httpOnly,
        hostOnly = hostOnly,
    )
}
