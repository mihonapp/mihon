package com.ryko.app.data.anilist

data class EntryGenreCategory(val id: String, val label: String, val score: Float, val matchedTags: List<String>)

object EntryGenreClassifier {
    private data class Rule(val id: String, val label: String, val aliases: Set<String>)
    private fun normalize(value: String): String =
        value.trim().lowercase().replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")

    private val rules = listOf(
        Rule("action", "Action", setOf("martial arts", "swordplay", "sword fighting", "combat", "assassins", "guns", "military", "super power", "superpowers", "ninja", "samurai")),
        Rule("adventure", "Adventure", setOf("travel", "exploration", "treasure hunting", "survival", "pirates", "journey", "expedition")),
        Rule("fantasy", "Fantasy", setOf("magic", "dragons", "mythology", "isekai", "elves", "witches", "alchemy", "demons", "gods")),
        Rule("romance", "Romance", setOf("love triangle", "dating", "marriage", "first love", "unrequited love")),
        Rule("comedy", "Comedy", setOf("parody", "slapstick", "gag humor", "satire", "surreal comedy", "romantic comedy")),
        Rule("drama", "Drama", setOf("tragedy", "family life", "coming of age", "revenge", "emotional", "human drama")),
        Rule("sci-fi", "Sci-Fi", setOf("science fiction", "space", "cyberpunk", "robots", "artificial intelligence", "post apocalyptic", "time travel")),
        Rule("mystery", "Mystery", setOf("detective", "investigation", "crime", "conspiracy", "espionage", "missing persons")),
        Rule("horror", "Horror", setOf("psychological horror", "body horror", "haunted", "curses", "monsters")),
        Rule("supernatural", "Supernatural", setOf("ghosts", "spirits", "vampires", "werewolves", "youkai", "occult", "paranormal")),
        Rule("slice-of-life", "Slice of Life", setOf("school life", "workplace", "daily life", "iyashikei", "healing")),
        Rule("sports", "Sports", setOf("basketball", "football", "soccer", "baseball", "volleyball", "tennis", "swimming", "running")),
        Rule("thriller", "Thriller", setOf("suspense", "psychological", "survival game", "death game", "high stakes", "mind games")),
        Rule("music", "Music", setOf("idols", "idol", "band", "bands", "musical", "performing arts", "singing", "dancing")),
        Rule("magical-girl", "Magical Girl", setOf("magical girl", "magical girls"))
    )
    private val directGenres = mapOf(
        "action" to "action", "adventure" to "adventure", "comedy" to "comedy", "drama" to "drama",
        "fantasy" to "fantasy", "horror" to "horror", "mecha" to "sci-fi", "music" to "music",
        "mystery" to "mystery", "psychological" to "thriller", "romance" to "romance",
        "sci fi" to "sci-fi", "slice of life" to "slice-of-life", "sports" to "sports",
        "supernatural" to "supernatural", "thriller" to "thriller", "mahou shoujo" to "magical-girl",
        "ecchi" to "comedy"
    )

    fun classify(genres: List<String>, tags: List<AniTag>): List<EntryGenreCategory> {
        val evidence = linkedMapOf<String, MutableList<Pair<String, Float>>>()
        genres.distinctBy(::normalize).forEach { genre ->
            val id = directGenres[normalize(genre)] ?: return@forEach
            evidence.getOrPut(id) { mutableListOf() }.add(genre to 1.5f)
        }
        tags.distinctBy { normalize(it.name) }.forEach { tag ->
            val key = normalize(tag.name)
            val rule = rules.firstOrNull { rule ->
                normalize(rule.label) == key || rule.aliases.any { alias -> normalize(alias) == key }
            } ?: return@forEach
            // Keep tag rank proportional. The previous noisy-OR formula saturated categories
            // near 100%, making unrelated slices look almost evenly sized.
            val weight = (tag.rank.coerceIn(0, 100) / 100f).coerceIn(0.2f, 1f)
            evidence.getOrPut(rule.id) { mutableListOf() }.add(tag.name to weight)
        }
        return evidence.mapNotNull { (id, matches) ->
            val rule = rules.firstOrNull { it.id == id } ?: return@mapNotNull null
            // Add weighted evidence instead of noisy-OR saturation so categories with
            // more and higher-ranked matching metadata receive proportionally larger slices.
            val score = matches.sumOf { it.second.toDouble() }.toFloat()
            EntryGenreCategory(id, rule.label, score, matches.map { it.first }.distinct())
        }.sortedWith(compareByDescending<EntryGenreCategory> { it.score }.thenBy { it.label })
    }
}