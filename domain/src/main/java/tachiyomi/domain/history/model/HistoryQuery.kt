package tachiyomi.domain.history.model

/**
 * What to search the history for: words of the title, and terms like `tag:shonen` or `group:"hirohiko araki"` for the
 * rest. An entry has to match all of them, and none of the ones after a `-`.
 */
class HistoryQuery private constructor(private val terms: List<Term>) {

    fun matches(history: HistoryWithRelations, sourceName: String): Boolean {
        return terms.all { term ->
            val isMatch = term.field.valuesOf(history, sourceName).any { it.contains(term.value, ignoreCase = true) }
            isMatch != term.isExcluded
        }
    }

    private class Term(val field: Field, val value: String, val isExcluded: Boolean)

    private enum class Field(val names: Set<String>) {
        Title(setOf("title")),
        Tag(setOf("tag", "genre")),
        Group(setOf("group", "scanlator")),
        Author(setOf("author")),
        Artist(setOf("artist")),
        Source(setOf("source")),
        ;

        fun valuesOf(history: HistoryWithRelations, sourceName: String): List<String> = when (this) {
            Title -> listOf(history.title)
            Tag -> history.tags
            // Who made it is told in different places, like in tags such as "group:name"
            Group -> history.scanlators + listOfNotNull(history.author, history.artist) + history.tags
                .filter { tag -> tag.substringBefore(':', "").trim().lowercase() in names }
                .map { it.substringAfter(':') }
            Author -> listOfNotNull(history.author)
            Artist -> listOfNotNull(history.artist)
            Source -> listOf(sourceName)
        }
    }

    companion object {
        private val fieldNames = Field.entries.flatMap { it.names }.joinToString("|")

        /** An optional `-`, an optional field, and a value that's in quotes if it has spaces. */
        private val term = Regex(
            """(-?)(?:($fieldNames):\s*(?:"([^"]*)"?|([^\s",]*))|"([^"]*)"?|([^\s",]+))""",
            RegexOption.IGNORE_CASE,
        )

        fun parse(query: String): HistoryQuery {
            val terms = term.findAll(query).mapNotNull { match ->
                val (minus, name) = match.destructured
                val field = Field.entries.find { name.lowercase() in it.names } ?: Field.Title
                val value = match.groupValues.drop(3).joinToString("").trim()
                // It's empty while the term is still being typed
                if (value.isEmpty()) null else Term(field, value, isExcluded = minus.isNotEmpty())
            }
            return HistoryQuery(terms.toList())
        }
    }
}
