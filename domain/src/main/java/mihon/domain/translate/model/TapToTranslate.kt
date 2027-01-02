package mihon.domain.translate.model

data class TapToTranslate(
    val scope: TapToTranslateScope = TapToTranslateScope.Off,
    val englishMangaId: Long? = null,
)

/** The chapters of an entry whose speech bubbles can be translated. */
enum class TapToTranslateScope {
    Off,
    DownloadedChapters,
    AllChapters,
}
