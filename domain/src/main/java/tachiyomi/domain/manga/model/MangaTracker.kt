package tachiyomi.domain.manga.model

/** A tracker whose ids mean the same everywhere, for a manga's id on it. [trackerId] is `null` if the app lacks it. */
enum class MangaTracker(val key: String, val trackerId: Long?) {
    AniList("anilist", 2),
    Bangumi("bangumi", 5),
    Comick("comick", 12),
    Hikka("hikka", 10),
    Kitsu("kitsu", 3),
    MangaBaka("mangabaka", 11),
    MangaUpdates("mangaupdates", 7),
    MyAnimeList("myanimelist", 1),
    Shikimori("shikimori", 4),
    AnimePlanet("animeplanet", null),
    NovelUpdates("novelupdates", null),
    ;

    companion object {
        fun fromKey(key: String): MangaTracker? = entries.find { it.key == key }
    }
}
