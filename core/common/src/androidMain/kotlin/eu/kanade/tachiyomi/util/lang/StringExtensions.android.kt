package eu.kanade.tachiyomi.util.lang

import androidx.core.text.parseAsHtml

/**
 * HTML-decode the string
 */
fun String.htmlDecode(): String {
    return this.parseAsHtml().toString()
}
