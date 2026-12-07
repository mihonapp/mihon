package eu.kanade.tachiyomi.network

import eu.kanade.tachiyomi.util.system.WebViewUtil

actual fun defaultUserAgent(): String = WebViewUtil.getDefaultUserAgent()
