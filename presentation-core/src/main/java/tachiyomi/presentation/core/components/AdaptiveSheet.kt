package tachiyomi.presentation.core.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

/**
 * Whether the [AdaptiveSheet] around the content has opened. Don't animate the content's size before that, as every
 * size change restarts the opening animation of [ModalBottomSheet] and holds the sheet back.
 */
val LocalSheetOpened = compositionLocalOf { true }

@Composable
fun AdaptiveSheet(
    isTabletUi: Boolean,
    enableImplicitDismiss: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    if (isTabletUi) {
        Dialog(
            onDismissRequest = onDismissRequest,
            properties = dialogProperties,
        ) {
            val alpha = remember { Animatable(0f) }
            val internalOnDismissRequest: () -> Unit = {
                if (alpha.targetValue > 0f) {
                    scope.launch {
                        alpha.animateTo(0f, sheetAnimationSpec)
                        onDismissRequest()
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        enabled = enableImplicitDismiss,
                        onClick = internalOnDismissRequest,
                    )
                    .fillMaxSize()
                    .alpha(alpha.value),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            onClick = {},
                        )
                        .safeDrawingPadding()
                        .padding(vertical = 16.dp)
                        .then(modifier),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    content = {
                        BackHandler(
                            enabled =
                            enableImplicitDismiss && remember { derivedStateOf { alpha.targetValue > 0f } }.value,
                            onBack = internalOnDismissRequest,
                        )
                        content()
                    },
                )

                LaunchedEffect(Unit) {
                    alpha.animateTo(1f, sheetAnimationSpec)
                }
            }
        }
    } else {
        val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            sheetMaxWidth = 460.dp,
            sheetGesturesEnabled = enableImplicitDismiss,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            dragHandle = null,
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = enableImplicitDismiss,
                shouldDismissOnClickOutside = enableImplicitDismiss,
            ),
        ) {
            CompositionLocalProvider(LocalSheetOpened provides (sheetState.currentValue == SheetValue.Expanded)) {
                Box(modifier = modifier) {
                    content()
                }
            }
        }
    }
}

private val dialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
)

private val sheetAnimationSpec = tween<Float>(durationMillis = 350)
