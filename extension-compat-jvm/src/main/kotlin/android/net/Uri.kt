package android.net

import java.nio.charset.StandardCharsets

class Uri private constructor(
    val scheme: String?,
    val authority: String?,
    val encodedPath: String?,
    val encodedQuery: String?,
    val encodedFragment: String?,
) {

    val host: String? by lazy {
        val auth = authority ?: return@lazy null
        val atIndex = auth.lastIndexOf('@')
        val hostPort = if (atIndex >= 0) auth.substring(atIndex + 1) else auth
        if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            if (endBracket > 0) hostPort.substring(0, endBracket + 1) else hostPort
        } else {
            val colonIndex = hostPort.indexOf(':')
            if (colonIndex >= 0) hostPort.substring(0, colonIndex) else hostPort
        }.ifEmpty { null }
    }

    val port: Int by lazy {
        val auth = authority ?: return@lazy -1
        val atIndex = auth.lastIndexOf('@')
        val hostPort = if (atIndex >= 0) auth.substring(atIndex + 1) else auth
        val colonIndex = if (hostPort.startsWith("[")) {
            val endBracket = hostPort.indexOf(']')
            if (endBracket >= 0) hostPort.indexOf(':', endBracket) else -1
        } else {
            hostPort.indexOf(':')
        }
        if (colonIndex >= 0) {
            hostPort.substring(colonIndex + 1).toIntOrNull() ?: -1
        } else {
            -1
        }
    }

    val path: String? by lazy { decode(encodedPath) }

    val query: String? by lazy { decode(encodedQuery) }

    val fragment: String? by lazy { decode(encodedFragment) }

    val pathSegments: List<String> by lazy {
        val p = encodedPath ?: return@lazy emptyList()
        if (p.isEmpty() || p == "/") return@lazy emptyList()
        p.trimStart('/')
            .split('/')
            .filter { it.isNotEmpty() }
            .map { decode(it).orEmpty() }
    }

    val lastPathSegment: String?
        get() = pathSegments.lastOrNull()

    val queryParameterNames: Set<String> by lazy {
        parseQueryPairs().mapTo(LinkedHashSet()) { it.first }
    }

    fun getQueryParameter(key: String): String? {
        return parseQueryPairs().firstOrNull { it.first == key }?.second
    }

    fun getQueryParameters(key: String): List<String> {
        return parseQueryPairs().filter { it.first == key }.map { it.second }
    }

    fun buildUpon(): Builder {
        return Builder()
            .scheme(scheme)
            .encodedAuthority(authority)
            .encodedPath(encodedPath)
            .encodedQuery(encodedQuery)
            .encodedFragment(encodedFragment)
    }

    private fun parseQueryPairs(): List<Pair<String, String>> {
        val q = encodedQuery ?: return emptyList()
        if (q.isEmpty()) return emptyList()
        return q.split('&')
            .filter { it.isNotEmpty() }
            .map { part ->
                val eqIndex = part.indexOf('=')
                if (eqIndex < 0) {
                    decode(part).orEmpty() to ""
                } else {
                    decode(part.substring(0, eqIndex)).orEmpty() to decode(part.substring(eqIndex + 1)).orEmpty()
                }
            }
    }

    override fun toString(): String {
        val sb = StringBuilder()
        if (scheme != null) {
            sb.append(scheme).append(':')
        }
        if (authority != null) {
            sb.append("//").append(authority)
        }
        if (encodedPath != null) {
            sb.append(encodedPath)
        }
        if (encodedQuery != null) {
            sb.append('?').append(encodedQuery)
        }
        if (encodedFragment != null) {
            sb.append('#').append(encodedFragment)
        }
        return sb.toString()
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Uri) return false
        return toString() == other.toString()
    }

    override fun hashCode(): Int = toString().hashCode()

    class Builder {
        private var scheme: String? = null
        private var authority: String? = null
        private var encodedPath: String? = null
        private var encodedQuery: String? = null
        private var encodedFragment: String? = null

        fun scheme(scheme: String?): Builder = apply {
            this.scheme = scheme
        }

        fun authority(authority: String?): Builder = apply {
            this.authority = encode(authority, "@:")
        }

        fun encodedAuthority(authority: String?): Builder = apply {
            this.authority = authority
        }

        fun path(path: String?): Builder = apply {
            this.encodedPath = encode(path, "/")
        }

        fun encodedPath(path: String?): Builder = apply {
            this.encodedPath = path
        }

        fun appendPath(newSegment: String): Builder = apply {
            appendEncodedPath(encode(newSegment).orEmpty())
        }

        fun appendEncodedPath(newSegment: String): Builder = apply {
            val current = encodedPath.orEmpty()
            val cleanedSegment = newSegment.trimStart('/')
            encodedPath = when {
                current.isEmpty() -> "/$cleanedSegment"
                current.endsWith("/") -> "$current$cleanedSegment"
                else -> "$current/$cleanedSegment"
            }
        }

        fun query(query: String?): Builder = apply {
            this.encodedQuery = encode(query)
        }

        fun encodedQuery(query: String?): Builder = apply {
            this.encodedQuery = query
        }

        fun appendQueryParameter(key: String, value: String?): Builder = apply {
            val encodedKey = encode(key).orEmpty()
            val encodedValue = encode(value).orEmpty()
            val pair = "$encodedKey=$encodedValue"
            encodedQuery = if (encodedQuery.isNullOrEmpty()) {
                pair
            } else {
                "$encodedQuery&$pair"
            }
        }

        fun clearQuery(): Builder = apply {
            encodedQuery = null
        }

        fun fragment(fragment: String?): Builder = apply {
            this.encodedFragment = encode(fragment)
        }

        fun encodedFragment(fragment: String?): Builder = apply {
            this.encodedFragment = fragment
        }

        fun build(): Uri {
            val normalizedPath = if (authority != null && !encodedPath.isNullOrEmpty() &&
                !encodedPath!!.startsWith("/")
            ) {
                "/$encodedPath"
            } else {
                encodedPath
            }
            return Uri(
                scheme = scheme,
                authority = authority,
                encodedPath = normalizedPath,
                encodedQuery = encodedQuery,
                encodedFragment = encodedFragment,
            )
        }
    }

    companion object {
        @JvmField
        val EMPTY: Uri = Uri(null, null, "", null, null)

        private const val HEX_DIGITS = "0123456789ABCDEF"

        @JvmStatic
        fun parse(uriString: String): Uri {
            if (uriString.isEmpty()) return EMPTY

            var remaining = uriString
            var fragment: String? = null
            val hashIndex = remaining.indexOf('#')
            if (hashIndex >= 0) {
                fragment = remaining.substring(hashIndex + 1)
                remaining = remaining.substring(0, hashIndex)
            }

            var query: String? = null
            val queryIndex = remaining.indexOf('?')
            if (queryIndex >= 0) {
                query = remaining.substring(queryIndex + 1)
                remaining = remaining.substring(0, queryIndex)
            }

            var scheme: String? = null
            val colonIndex = remaining.indexOf(':')
            val slashIndex = remaining.indexOf('/')
            if (colonIndex > 0 && (slashIndex < 0 || colonIndex < slashIndex)) {
                val candidate = remaining.substring(0, colonIndex)
                if (candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
                    scheme = candidate
                    remaining = remaining.substring(colonIndex + 1)
                }
            }

            var authority: String? = null
            if (remaining.startsWith("//")) {
                val afterSlashes = remaining.substring(2)
                val pathStart = afterSlashes.indexOf('/')
                if (pathStart >= 0) {
                    authority = afterSlashes.substring(0, pathStart)
                    remaining = afterSlashes.substring(pathStart)
                } else {
                    authority = afterSlashes
                    remaining = ""
                }
            }

            return Uri(
                scheme = scheme,
                authority = authority,
                encodedPath = remaining.ifEmpty { null },
                encodedQuery = query,
                encodedFragment = fragment,
            )
        }

        @JvmStatic
        fun withAppendedPath(baseUri: Uri, pathSegment: String): Uri {
            return baseUri.buildUpon().appendEncodedPath(pathSegment).build()
        }

        @JvmStatic
        @JvmOverloads
        fun encode(s: String?, allow: String? = null): String? {
            if (s == null) return null
            val sb = StringBuilder(s.length)
            for (ch in s) {
                if (isAllowed(ch, allow)) {
                    sb.append(ch)
                } else {
                    val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                    for (b in bytes) {
                        val unsigned = b.toInt() and 0xFF
                        sb.append('%')
                        sb.append(HEX_DIGITS[unsigned ushr 4])
                        sb.append(HEX_DIGITS[unsigned and 0x0F])
                    }
                }
            }
            return sb.toString()
        }

        @JvmStatic
        fun decode(s: String?): String? {
            if (s == null) return null
            if ('%' !in s) return s
            val out = ArrayList<Byte>(s.length)
            var i = 0
            while (i < s.length) {
                val ch = s[i]
                if (ch == '%' && i + 2 < s.length) {
                    val hi = Character.digit(s[i + 1], 16)
                    val lo = Character.digit(s[i + 2], 16)
                    if (hi >= 0 && lo >= 0) {
                        out.add(((hi shl 4) or lo).toByte())
                        i += 3
                        continue
                    }
                }
                val bytes = ch.toString().toByteArray(StandardCharsets.UTF_8)
                for (b in bytes) out.add(b)
                i++
            }
            val byteArray = ByteArray(out.size) { out[it] }
            return String(byteArray, StandardCharsets.UTF_8)
        }

        private fun isAllowed(c: Char, allow: String?): Boolean {
            return (c in 'A'..'Z') ||
                (c in 'a'..'z') ||
                (c in '0'..'9') ||
                c in "_-!.~'()*" ||
                (allow != null && c in allow)
        }
    }
}
