package mihon.feature.comments

import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.source.model.Comment
import tachiyomi.i18n.MR

/**
 * How the sheet orders a thread. Applied by the app, since sites don't agree on what their orders
 * mean. A site without likes or dates leaves its comments as they arrived.
 */
enum class CommentSort(val titleRes: StringResource, val comparator: Comparator<Comment>) {
    TOP(MR.strings.comments_sort_top, compareByDescending { it.likes ?: it.score ?: 0 }),
    NEWEST(MR.strings.action_newest, compareByDescending { it.postedAt }),
    OLDEST(MR.strings.action_oldest, compareBy { it.postedAt }),
}
