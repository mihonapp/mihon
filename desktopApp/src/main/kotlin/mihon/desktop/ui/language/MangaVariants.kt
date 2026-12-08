package mihon.desktop.ui.language

import eu.kanade.tachiyomi.source.model.SManga
import mihon.domain.discover.foldedForSearch
import mihon.domain.discover.sortedByLanguage
import tachiyomi.core.common.preference.PreferenceStore

private val NOT_LETTER_OR_DIGIT = Regex("[^\\p{L}\\p{M}\\p{N}]+")

/** A search result of one source. */
data class SourceHit(val sourceId: Long, val lang: String, val manga: SManga)

/** The same title found in several sources, preferred languages first. */
data class MangaGroup(val entries: List<SourceHit>)

/** Identifies a manga by source and address, which survive a backup restore, unlike database ids. */
data class MangaRef(val sourceId: Long, val url: String) {
    fun encoded(): String = "$sourceId|$url"

    companion object {
        fun decode(value: String): MangaRef? {
            val sourceId = value.substringBefore('|').toLongOrNull() ?: return null
            return MangaRef(sourceId, value.substringAfter('|'))
        }
    }
}

/** One source of a manga the reader can choose chapters from. */
data class MangaVariant(
    val mangaId: Long,
    val ref: MangaRef,
    val sourceName: String,
    val lang: String,
    val installed: Boolean,
)

fun titleKey(title: String): String {
    val folded = title.replace('×', 'x').foldedForSearch()
    return folded.replace(NOT_LETTER_OR_DIGIT, "").ifEmpty { folded }
}

fun groupByTitle(hits: List<SourceHit>, priority: List<String>): List<MangaGroup> {
    return hits.sortedByLanguage(priority) { it.lang }
        .groupBy { titleKey(it.manga.title) }
        .values
        .map(::MangaGroup)
}

/**
 * The source picked by hand if it can still be used, otherwise the first preferred language among the installed
 * sources that have chapters.
 */
fun pickVariant(
    variants: List<MangaVariant>,
    priority: List<String>,
    chosen: MangaRef?,
    withoutChapters: Set<Long> = emptySet(),
): MangaVariant? {
    val installed = variants.filter { it.installed }
    return installed.firstOrNull { it.ref == chosen }
        ?: installed.filterNot { it.mangaId in withoutChapters }
            .sortedByLanguage(priority) { it.lang }
            .firstOrNull()
}

/**
 * Remembers which entries of different sources are the same manga. Kept in the preferences so the database stays
 * identical to Android's.
 */
class MangaVariantLinks(private val preferenceStore: PreferenceStore) {

    fun groupPreference(member: MangaRef) =
        preferenceStore.getStringSet("desktop_manga_group_${member.encoded()}")

    fun group(member: MangaRef): Set<MangaRef> {
        return groupPreference(member).get().mapNotNull(MangaRef::decode).toSet()
    }

    fun link(members: List<MangaRef>) {
        val everyone = members.toSet() + members.flatMap { group(it) }
        if (everyone.size < 2) return
        val encoded = everyone.map { it.encoded() }.toSet()
        everyone.forEach { groupPreference(it).set(encoded) }
    }

    fun chosen(member: MangaRef): MangaRef? {
        return MangaRef.decode(chosenPreference(member).get())
    }

    fun choose(choice: MangaRef) {
        (group(choice) + choice).forEach { chosenPreference(it).set(choice.encoded()) }
    }

    private fun chosenPreference(member: MangaRef) =
        preferenceStore.getString("desktop_manga_chosen_${member.encoded()}")
}
