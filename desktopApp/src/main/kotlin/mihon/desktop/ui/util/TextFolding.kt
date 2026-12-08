package mihon.desktop.ui.util

import java.text.Normalizer

private val COMBINING_MARKS = Regex("\\p{Mn}+")

/** Lowercase without accents, so that typed text matches accented names. */
fun String.foldedForSearch(): String {
    return Normalizer.normalize(this, Normalizer.Form.NFD)
        .replace(COMBINING_MARKS, "")
        .lowercase()
}
