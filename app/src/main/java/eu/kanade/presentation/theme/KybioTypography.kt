package eu.kanade.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import eu.kanade.tachiyomi.R

private val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_medium, FontWeight.Medium),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
    Font(R.font.geist_bold, FontWeight.Bold),
)

private val GeistSerif = FontFamily(Font(R.font.geist_serif_regular, FontWeight.Normal))

// Geist Serif only ships a regular weight; asking it for bold would fake one.
private fun TextStyle.serif() = copy(fontFamily = GeistSerif, fontWeight = FontWeight.Normal)

/** The desktop app's type: Geist Serif for display, headline and large titles, Geist for the rest. */
val KybioTypography: Typography = Typography().let { base ->
    Typography(
        displayLarge = base.displayLarge.serif(),
        displayMedium = base.displayMedium.serif(),
        displaySmall = base.displaySmall.serif(),
        headlineLarge = base.headlineLarge.serif(),
        headlineMedium = base.headlineMedium.serif(),
        headlineSmall = base.headlineSmall.serif(),
        titleLarge = base.titleLarge.serif(),
        titleMedium = base.titleMedium.copy(fontFamily = Geist, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontFamily = Geist),
        bodyLarge = base.bodyLarge.copy(fontFamily = Geist),
        bodyMedium = base.bodyMedium.copy(fontFamily = Geist),
        bodySmall = base.bodySmall.copy(fontFamily = Geist),
        labelLarge = base.labelLarge.copy(fontFamily = Geist),
        labelMedium = base.labelMedium.copy(fontFamily = Geist),
        labelSmall = base.labelSmall.copy(fontFamily = Geist),
    )
}
