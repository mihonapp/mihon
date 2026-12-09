package eu.kanade.tachiyomi.source.model

@Suppress("UNUSED")
class SMangaUpdate(
    val manga: suspend () -> SManga,
    val chapters: suspend () -> List<SChapter>,
    val related: (suspend () -> List<SManga>)? = null,
) {
    private var legacyManga: SManga? = null
    private var legacyChapters: List<SChapter>? = null

    constructor(
        manga: SManga,
        chapters: List<SChapter>,
        related: List<SManga>? = null,
    ) : this({ manga }, { chapters }, related?.let { list -> suspend { list } }) {
        legacyManga = manga
        legacyChapters = chapters
    }

    constructor(
        manga: SManga,
        chapters: suspend () -> List<SChapter>,
        related: (suspend () -> List<SManga>)? = null,
    ) : this({ manga }, chapters, related)

    @Deprecated("Use the constructor with related instead", level = DeprecationLevel.HIDDEN)
    constructor(manga: SManga, chapters: List<SChapter>) : this(manga, chapters, null)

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
