package eu.kanade.tachiyomi.ui.reader.model

data class ViewerChapters(
    val currChapter: ReaderChapter,
    val prevChapter: ReaderChapter?,
    val nextChapter: ReaderChapter?,
    /** Loaded chapters merged into one strip in continuous join mode, in manga order. */
    val joinedChapters: List<ReaderChapter> = emptyList(),
) {

    fun ref() {
        heldChapters().forEach { it.ref() }
    }

    fun unref() {
        heldChapters().forEach { it.unref() }
    }

    /**
     * Chapters whose pages must stay loaded. In a joined strip that is every chapter on the strip:
     * ref'ing only [currChapter] / [prevChapter] / [nextChapter] recycles the rest as soon as the
     * viewport moves, the pages disappear, and the recycler jumps.
     */
    private fun heldChapters(): List<ReaderChapter> {
        if (joinedChapters.isEmpty()) {
            return listOfNotNull(currChapter, prevChapter, nextChapter)
        }
        val held = LinkedHashMap<Long, ReaderChapter>()
        for (chapter in joinedChapters) {
            held[chapter.chapter.id] = chapter
        }
        for (chapter in listOfNotNull(currChapter, prevChapter, nextChapter)) {
            held.putIfAbsent(chapter.chapter.id, chapter)
        }
        return held.values.toList()
    }
}
