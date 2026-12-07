package eu.kanade.tachiyomi.network.interceptor

import java.io.IOException

/**
 * Thrown on Desktop JVM when a request hits a Cloudflare challenge page that cannot be solved
 * automatically without an embedded WebView.
 */
class CloudflareChallengeException(
    val url: String,
    message: String = "Cloudflare challenge required for $url. Import a cf_clearance cookie to continue.",
) : IOException(message)
