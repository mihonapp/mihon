package eu.kanade.tachiyomi.source.model

@Suppress("UNUSED")
class SMangaUpdate(
    val manga: suspend () -> SManga,
    val chapters: suspend () -> List<SChapter>,
) {
    private var legacyManga: SManga? = null
    private var legacyChapters: List<SChapter>? = null

    constructor(manga: SManga, chapters: List<SChapter>) : this({ manga }, { chapters }) {
        legacyManga = manga
        legacyChapters = chapters
    }
    constructor(manga: SManga, chapters: suspend () -> List<SChapter>) : this({ manga }, chapters)

    @Deprecated("Use the suspend API instead", level = DeprecationLevel.HIDDEN)
    @JvmName("getManga")
    fun getMangaLegacy(): SManga = legacyManga ?: error(LEGACY_ONLY)

    @Deprecated("Use the suspend API instead", level = DeprecationLevel.HIDDEN)
    @JvmName("getChapters")
    fun getChaptersLegacy(): List<SChapter> = legacyChapters ?: error(LEGACY_ONLY)

    private companion object {
        const val LEGACY_ONLY = "Only available for an SMangaUpdate made with values, as before tachiyomix 1.7"
    }
}
