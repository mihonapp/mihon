package eu.kanade.domain.ui.model

import androidx.compose.ui.unit.LayoutDirection
import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class SidebarPosition(val titleRes: StringResource) {
    DEFAULT(MR.strings.label_default),
    LEFT(MR.strings.nav_zone_left),
    RIGHT(MR.strings.nav_zone_right),
    ;

    fun direction(systemLayoutDirection: LayoutDirection): LayoutDirection = when (this) {
        DEFAULT -> systemLayoutDirection
        LEFT -> LayoutDirection.Ltr
        RIGHT -> LayoutDirection.Rtl
    }
}
