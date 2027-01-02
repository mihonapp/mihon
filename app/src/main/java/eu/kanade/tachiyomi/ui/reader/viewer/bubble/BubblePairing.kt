package eu.kanade.tachiyomi.ui.reader.viewer.bubble

/**
 * Pairs the areas that lie in the same place on two versions of a page.
 *
 * @param others roughly moved to where they are on the page of [areas].
 * @return the positions of each pair in [areas] and [others].
 */
fun pairAreas(areas: List<PixelArea>, others: List<PixelArea>): List<Pair<Int, Int>> {
    val roughPairs = pairOverlapping(areas, others, MIN_ROUGH_OVERLAP)
    if (roughPairs.isEmpty()) return emptyList()

    // What is left of the offset between the pages is the same for all of them
    val moveX = roughPairs.map { (area, other) -> areas[area].centerX - others[other].centerX }.median()
    val moveY = roughPairs.map { (area, other) -> areas[area].centerY - others[other].centerY }.median()
    return pairOverlapping(areas, others.map { it.move(moveX, moveY) }, MIN_OVERLAP)
}

private fun pairOverlapping(
    areas: List<PixelArea>,
    others: List<PixelArea>,
    minOverlap: Float,
): List<Pair<Int, Int>> {
    val candidates = areas.indices
        .flatMap { area -> others.indices.map { other -> area to other } }
        .map { pair -> pair to overlap(areas[pair.first], others[pair.second]) }
        .filter { (_, overlap) -> overlap >= minOverlap }
        .sortedByDescending { (_, overlap) -> overlap }

    val pairedAreas = mutableSetOf<Int>()
    val pairedOthers = mutableSetOf<Int>()
    return candidates.mapNotNull { (pair, _) ->
        val (area, other) = pair
        if (area in pairedAreas || other in pairedOthers) return@mapNotNull null
        pairedAreas += area
        pairedOthers += other
        pair
    }
}

/** The part of both areas together that they share, from 0 to 1. */
private fun overlap(first: PixelArea, second: PixelArea): Float {
    val shared = first.intersect(second).size
    return shared.toFloat() / (first.size + second.size - shared).coerceAtLeast(1)
}

private fun List<Int>.median() = sorted()[size / 2]

private const val MIN_ROUGH_OVERLAP = 0.3f
private const val MIN_OVERLAP = 0.4f
