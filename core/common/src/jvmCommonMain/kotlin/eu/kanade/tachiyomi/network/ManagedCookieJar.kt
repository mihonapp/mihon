package eu.kanade.tachiyomi.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

interface ManagedCookieJar : CookieJar {
    fun get(url: HttpUrl): List<Cookie>

    @IgnorableReturnValue
    fun remove(url: HttpUrl, cookieNames: List<String>? = null, maxAge: Int = -1): Int

    fun removeAll()
}
