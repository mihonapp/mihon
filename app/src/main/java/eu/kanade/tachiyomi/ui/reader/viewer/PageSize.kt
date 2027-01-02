package eu.kanade.tachiyomi.ui.reader.viewer

import eu.kanade.tachiyomi.ui.reader.setting.ReaderPreferences
import kotlin.math.min

/**
 * Per-series page size for paged viewers: a share of the scale at which the whole page fits the view.
 */
object PageSize {

    fun isOn(percent: Int): Boolean = percent > 0

    fun fitScale(viewWidth: Float, viewHeight: Float, pageWidth: Float, pageHeight: Float): Float =
        min(viewWidth / pageWidth, viewHeight / pageHeight)

    fun fitScale(viewWidth: Int, viewHeight: Int, pageWidth: Int, pageHeight: Int): Float =
        fitScale(viewWidth.toFloat(), viewHeight.toFloat(), pageWidth.toFloat(), pageHeight.toFloat())

    fun scale(viewWidth: Float, viewHeight: Float, pageWidth: Float, pageHeight: Float, percent: Int): Float {
        val share = percent.coerceIn(ReaderPreferences.PAGE_SIZE_MIN, ReaderPreferences.PAGE_SIZE_MAX) / 100f
        return fitScale(viewWidth, viewHeight, pageWidth, pageHeight) * share
    }

    fun scale(viewWidth: Int, viewHeight: Int, pageWidth: Int, pageHeight: Int, percent: Int): Float =
        scale(viewWidth.toFloat(), viewHeight.toFloat(), pageWidth.toFloat(), pageHeight.toFloat(), percent)
}
