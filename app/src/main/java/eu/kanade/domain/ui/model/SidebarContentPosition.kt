package eu.kanade.domain.ui.model

import androidx.compose.foundation.layout.Arrangement
import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR

enum class SidebarContentPosition(val titleRes: StringResource) {
    TOP(MR.strings.pref_sidebar_content_position_top),
    CENTER(MR.strings.pref_sidebar_content_position_center),
    BOTTOM(MR.strings.pref_sidebar_content_position_bottom),
    ;

    val arrangement: Arrangement.Vertical
        get() = when (this) {
            TOP -> Arrangement.Top
            CENTER -> Arrangement.Center
            BOTTOM -> Arrangement.Bottom
        }
}
