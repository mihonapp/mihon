package eu.kanade.domain.ui.model

import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class ChapterThumbnailMode(val titleRes: StringResource) {
    ALWAYS(MR.strings.chapter_thumbnail_always),
    WHEN_AVAILABLE(MR.strings.chapter_thumbnail_when_available),
    NEVER(MR.strings.chapter_thumbnail_never),
}
