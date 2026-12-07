package mihon.desktop.ui.browse

private val GITHUB_WEB_FILE_REGEX = Regex(
    """^https?://(?:www\.)?github\.com/([^/]+)/([^/]+)/(?:blob|raw)/(.+)$""",
    RegexOption.IGNORE_CASE,
)

/**
 * Converts GitHub web file URLs (`/blob/` or `/raw/`) into `raw.githubusercontent.com` URLs.
 * GitHub's web frontend returns HTML and aggressively rate-limits (HTTP 429) non-browser clients.
 */
internal fun normalizeExtensionRepoUrl(rawInput: String): String {
    val trimmed = rawInput.trim()
    val match = GITHUB_WEB_FILE_REGEX.matchEntire(trimmed) ?: return trimmed
    val owner = match.groupValues[1]
    val repo = match.groupValues[2]
    val path = match.groupValues[3].substringBefore('?')
    return "https://raw.githubusercontent.com/$owner/$repo/$path"
}
