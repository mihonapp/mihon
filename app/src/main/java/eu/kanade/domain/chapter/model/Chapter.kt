package eu.kanade.domain.chapter.model

import eu.kanade.tachiyomi.source.model.SChapter
import mihon.core.common.extensions.toEpochMillisOrZero
import mihon.core.common.extensions.toInstantOrNull
import tachiyomi.domain.chapter.model.Chapter

fun Chapter.toSChapter(): SChapter {
    return SChapter.create().also {
        it.url = url
        it.name = name
        it.date_upload = dateUpload.toEpochMillisOrZero()
        it.volume = volume
        it.number = number
        it.scanlators = scanlators
        it.language = language
        it.note = note
        it.memo = memo
    }
}

fun Chapter.copyFromSChapter(sChapter: SChapter): Chapter {
    return this.copy(
        name = sChapter.name,
        url = sChapter.url,
        dateUpload = sChapter.date_upload.toInstantOrNull(),
        volume = sChapter.volume,
        number = sChapter.number,
        scanlators = sChapter.scanlators.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
        language = sChapter.language,
        note = sChapter.note,
        memo = sChapter.memo,
    )
}
