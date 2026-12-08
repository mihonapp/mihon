package tachiyomi.presentation.core.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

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
            var targetAlpha by remember { mutableFloatStateOf(0f) }
            val alpha by animateFloatAsState(
                targetValue = targetAlpha,
                animationSpec = sheetAnimationSpec,
                label = "alpha",
            )
            val internalOnDismissRequest: () -> Unit = {
                scope.launch {
                    targetAlpha = 0f
                    onDismissRequest()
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
                    .alpha(alpha),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    modifier = Modifier
                        .requiredWidthIn(max = 460.dp)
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
                            enabled = enableImplicitDismiss && remember { derivedStateOf { alpha > 0f } }.value,
                            onBack = internalOnDismissRequest,
                        )
                        content()
                    },
                )

                LaunchedEffect(Unit) {
                    targetAlpha = 1f
                }
            }
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            sheetMaxWidth = 460.dp,
            sheetGesturesEnabled = enableImplicitDismiss,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            dragHandle = null,
            properties = ModalBottomSheetProperties(
                shouldDismissOnBackPress = enableImplicitDismiss,
                shouldDismissOnClickOutside = enableImplicitDismiss,
            ),
        ) {
            content()
        }
    }
}

private val dialogProperties = DialogProperties(
    usePlatformDefaultWidth = false,
    decorFitsSystemWindows = false,
)

private val sheetAnimationSpec = tween<Float>(durationMillis = 350)
