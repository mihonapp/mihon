package tachiyomi.domain.chapter.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.chapter.model.Chapter

@Inject
class ShouldUpdateDbChapter {

    fun await(dbChapter: Chapter, sourceChapter: Chapter): Boolean {
        return dbChapter.url != sourceChapter.url ||
            dbChapter.scanlators != sourceChapter.scanlators ||
            dbChapter.name != sourceChapter.name ||
            dbChapter.dateUpload != sourceChapter.dateUpload ||
            dbChapter.volume != sourceChapter.volume ||
            dbChapter.number != sourceChapter.number ||
            dbChapter.language != sourceChapter.language ||
            dbChapter.contentAccess != sourceChapter.contentAccess ||
            dbChapter.note != sourceChapter.note ||
            dbChapter.thumbnail != sourceChapter.thumbnail ||
            dbChapter.stats != sourceChapter.stats ||
            dbChapter.hasMusic != sourceChapter.hasMusic ||
            dbChapter.sourceOrder != sourceChapter.sourceOrder ||
            dbChapter.memo != sourceChapter.memo
    }
}
