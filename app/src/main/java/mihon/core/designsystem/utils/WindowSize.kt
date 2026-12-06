package mihon.core.designsystem.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

@Composable
@ReadOnlyComposable
fun isMediumWidthWindow(): Boolean {
    return LocalWindowInfo.current.containerDpSize.width > MediumWidthWindowSize
}

@Composable
@ReadOnlyComposable
fun isExpandedWidthWindow(): Boolean {
    return LocalWindowInfo.current.containerDpSize.width > ExpandedWidthWindowSize
}

val MediumWidthWindowSize = 600.dp
val ExpandedWidthWindowSize = 840.dp
