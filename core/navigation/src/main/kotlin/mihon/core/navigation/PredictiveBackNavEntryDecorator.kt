/*
 * Copyright (C) 2007-2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Adapted from AOSP:
 * - https://android.googlesource.com/platform/packages/apps/Launcher3 at 2663cf0a414bd603d6a833cb691cea76eb1897b7
 *   quickstep/src/com/android/quickstep/LauncherBackAnimationController.java
 *   quickstep/src/com/android/launcher3/QuickstepTransitionManager.java
 *   quickstep/res/values/dimens.xml
 * - https://android.googlesource.com/platform/frameworks/libs/systemui at 89da99e2435efec403883849efac27a137ae56f3
 *   animationlib/src/com/android/app/animation/Interpolators.java
 * - https://android.googlesource.com/platform/frameworks/base at 1cdfff555f4a21f71ccc978290e2e212e2f8b168
 *   core/java/android/view/animation/AccelerateDecelerateInterpolator.java
 */

package mihon.core.navigation

import android.os.Build
import android.view.RoundedCorner
import android.view.View
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign

private const val MIN_SCALE = 0.85f
private const val SCRIM_FADE_DURATION_MILLIS = 233
private const val MAX_SCRIM_ALPHA_DARK = 0.8f
private const val MAX_SCRIM_ALPHA_LIGHT = 0.2f

private const val CLOSING_DURATION_MILLIS = 250
private const val CLOSING_FADE_START_MILLIS = 25
private const val CLOSING_FADE_END_MILLIS = 125
private val ClosingTranslationY = 115.dp

// Matches the emulator, as the launcher resource holding it isn't in AOSP
private val WindowMargin = 8.dp

private val GestureEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)
private val ClosingEasing = Easing { 1f - (1f - it).pow(3.4f) }
private val ScrimEasing = Easing { (cos((it + 1) * PI) / 2 + 0.5).toFloat() }

// NavDisplay settles a released gesture over this long times the progress left, and the leaving screen needs it to
// outlast its fade out
private const val SETTLE_DURATION_MILLIS = 1000

/**
 * Keeps both screens of a back gesture as they are, for [rememberPredictiveBackNavEntryDecorator] to move them.
 */
fun predictiveBackPop(): ContentTransform {
    val enter = fadeIn(tween(SETTLE_DURATION_MILLIS), initialAlpha = 1f)
    val exit = fadeOut(tween(SETTLE_DURATION_MILLIS), targetAlpha = 1f)
    return enter togetherWith exit
}

/**
 * Moves the screens of a back gesture like the system does when going back to the home screen: the leaving one
 * shrinks toward the side and follows the finger over the dimmed previous one, then drops away once the gesture
 * finishes. Needs [predictiveBackPop] as the predictive pop transition of the [NavigatorDisplay] showing [navigator].
 */
@Composable
fun <T : Any> rememberPredictiveBackNavEntryDecorator(navigator: Navigator): NavEntryDecorator<T> {
    val gestures = LocalNavigationEventDispatcherOwner.current!!.navigationEventDispatcher.transitionState
    return remember(gestures, navigator) {
        NavEntryDecorator { entry ->
            PredictiveBack(gestures, navigator) { entry.Content() }
        }
    }
}

private class GestureMotion {
    var closing by mutableStateOf(false)
    var startY = Float.NaN
    var startRoute: NavKey? = null
    var event: NavigationEvent? by mutableStateOf(null)
    var progress by mutableFloatStateOf(0f)
    val commit = Animatable(0f)

    suspend fun reset() {
        event = null
        progress = 0f
        commit.snapTo(0f)
    }
}

/**
 * Follows the settle animation of NavDisplay back to the start, ending with the transition in case NavDisplay settles
 * sooner than this expects.
 */
private suspend fun settle(motion: GestureMotion, transition: Transition<EnterExitState>) = coroutineScope {
    val settleMillis = (motion.progress * SETTLE_DURATION_MILLIS).toInt()
    val follow = launch {
        animate(motion.progress, 0f, animationSpec = tween(settleMillis)) { value, _ ->
            motion.progress = value
        }
    }
    snapshotFlow { transition.currentState == transition.targetState }.first { it }
    follow.cancel()
}

@Composable
private fun PredictiveBack(
    gestures: StateFlow<NavigationEventTransitionState>,
    navigator: Navigator,
    content: @Composable () -> Unit,
) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val motion = remember { GestureMotion() }

    LaunchedEffect(motion) {
        // Runs apart from the collector so the next gesture takes over right away instead of waiting for it
        var ending: Job? = null
        gestures.collect { gesture ->
            if (gesture is NavigationEventTransitionState.InProgress) {
                ending?.takeIf { it.isActive }?.let {
                    it.cancel()
                    motion.reset()
                }
                if (motion.event == null) {
                    val closing = transition.targetState == EnterExitState.PostExit
                    val entering = transition.currentState == EnterExitState.PreEnter &&
                        transition.targetState == EnterExitState.Visible
                    // Only the screens the gesture seeks between take part, once the seek has started
                    if (!closing && !entering) return@collect
                    motion.closing = closing
                    motion.startY = gesture.latestEvent.touchY
                    motion.startRoute = navigator.current
                }
                motion.event = gesture.latestEvent
                motion.progress = gesture.latestEvent.progress
                return@collect
            }
            if (motion.event == null || ending?.isActive == true) return@collect
            ending = launch {
                // The state only says that the gesture ended, but a finished one has popped the back stack by now
                if (navigator.current != motion.startRoute) {
                    motion.commit.animateTo(1f, tween(CLOSING_DURATION_MILLIS, easing = LinearEasing))
                    // Stays faded out until the transition removes it
                    if (motion.closing) return@launch
                } else {
                    settle(motion, transition)
                }
                motion.reset()
            }
        }
    }

    val view = LocalView.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val maxScrimAlpha = if (dark) MAX_SCRIM_ALPHA_DARK else MAX_SCRIM_ALPHA_LIGHT

    Box(
        modifier = Modifier
            .drawWithContent {
                drawContent()
                if (!motion.closing && motion.event != null) drawScrim(motion, maxScrimAlpha)
            }
            .graphicsLayer {
                val event = motion.event ?: return@graphicsLayer
                if (motion.closing) applyClosingMotion(motion, event, view)
            },
        propagateMinConstraints = true,
    ) {
        content()
    }
}

private fun DrawScope.drawScrim(motion: GestureMotion, maxScrimAlpha: Float) {
    val closingMillis = motion.commit.value * CLOSING_DURATION_MILLIS
    val scrimFade = min(closingMillis / SCRIM_FADE_DURATION_MILLIS, 1f)
    drawRect(Color.Black, alpha = maxScrimAlpha * (1f - ScrimEasing.transform(scrimFade)))
}

private fun GraphicsLayerScope.applyClosingMotion(motion: GestureMotion, event: NavigationEvent, view: View) {
    val width = size.width
    val height = size.height
    val margin = WindowMargin.toPx()
    val progress = GestureEasing.transform(motion.progress)
    val scale = lerp(1f, MIN_SCALE, progress)
    val scaledWidth = width * scale
    val scaledHeight = height * scale

    val halfHeight = height / 2
    val deltaY = event.touchY - motion.startY
    val deltaYRatio = min(halfHeight, abs(deltaY)) / halfHeight
    val easedYRatio = 1f - (1f - deltaYRatio).pow(2)
    val gestureTranslationY = sign(deltaY) * easedYRatio * max(0f, (height - scaledHeight) / 2 - margin)

    val left = when (event.swipeEdge) {
        NavigationEvent.EDGE_RIGHT -> progress * margin
        NavigationEvent.EDGE_LEFT -> width - progress * margin - scaledWidth
        else -> (width - scaledWidth) / 2
    }

    val closingMillis = motion.commit.value * CLOSING_DURATION_MILLIS
    val fadeFraction =
        (closingMillis - CLOSING_FADE_START_MILLIS) / (CLOSING_FADE_END_MILLIS - CLOSING_FADE_START_MILLIS)
    val closingTranslationY = ClosingEasing.transform(motion.commit.value) * ClosingTranslationY.toPx()

    // Starts square, as the screen fills the window, and the shape is drawn before the scale shrinks it
    val cornerRadius = progress * displayCornerRadius(view) / scale

    scaleX = scale
    scaleY = scale
    translationX = left - (width - scaledWidth) / 2
    translationY = gestureTranslationY + closingTranslationY
    alpha = 1f - fadeFraction.coerceIn(0f, 1f)
    shape = RoundedCornerShape(cornerRadius)
    clip = true
    // Moves the drawn screen as one image, like the system moves a window, so its parts can't snap to pixels apart
    compositingStrategy = CompositingStrategy.Offscreen
}

private fun displayCornerRadius(view: View): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
    val corner = view.rootWindowInsets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT) ?: return 0f
    return corner.radius.toFloat()
}
