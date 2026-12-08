package mihon.desktop.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.rememberAsyncImagePainter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val COVER_SHAPE = RoundedCornerShape(12.dp)

private const val BOOK_REST_YAW_DEG = -22f
private const val BOOK_REST_PITCH_DEG = 8f
private const val BOOK_MIN_YAW_DEG = -34f
private const val BOOK_MAX_YAW_DEG = 18f
private const val BOOK_MIN_PITCH_DEG = 2f
private const val BOOK_MAX_PITCH_DEG = 18f

private const val COVER_WIDTH_FRACTION = 0.78f
private const val COVER_HEIGHT_FRACTION = 0.88f
private const val BOOK_DEPTH_TO_WIDTH_RATIO = 0.19f

internal data class BookTiltState(
    val yawDeg: Float,
    val pitchDeg: Float,
    val sheenX: Float,
    val sheenY: Float,
)

internal data class ProjectedBookBox(
    val frontTopLeft: Offset,
    val frontTopRight: Offset,
    val frontBottomRight: Offset,
    val frontBottomLeft: Offset,
    val backTopLeft: Offset,
    val backTopRight: Offset,
    val backBottomRight: Offset,
    val backBottomLeft: Offset,
    val showRightSpine: Boolean,
    val showLeftPages: Boolean,
    val showTopPages: Boolean,
)

/**
 * Computes resting 3/4 tankōbon angles (showing front cover, right Japanese spine, and top pages)
 * or pointer-driven inspection angles when hovered.
 */
internal fun calculateBookTilt(
    hovered: Boolean,
    pointerX: Float,
    pointerY: Float,
    width: Float,
    height: Float,
): BookTiltState {
    if (!hovered || width <= 0f || height <= 0f) {
        return BookTiltState(
            yawDeg = BOOK_REST_YAW_DEG,
            pitchDeg = BOOK_REST_PITCH_DEG,
            sheenX = 0.28f,
            sheenY = 0.22f,
        )
    }

    val nx = ((pointerX / width) * 2f - 1f).coerceIn(-1f, 1f)
    val ny = ((pointerY / height) * 2f - 1f).coerceIn(-1f, 1f)

    // Sweeping left opens the right spine wider; sweeping right reveals the left page fore-edge.
    val yaw = (BOOK_REST_YAW_DEG + nx * 24f).coerceIn(BOOK_MIN_YAW_DEG, BOOK_MAX_YAW_DEG)
    val pitch = (BOOK_REST_PITCH_DEG - ny * 7f).coerceIn(BOOK_MIN_PITCH_DEG, BOOK_MAX_PITCH_DEG)
    return BookTiltState(
        yawDeg = yaw,
        pitchDeg = pitch,
        sheenX = (pointerX / width).coerceIn(0f, 1f),
        sheenY = (pointerY / height).coerceIn(0f, 1f),
    )
}

/**
 * Projects the 8 corners of a 3D manga volume box of size ([bookWidth], [bookHeight], [bookDepth])
 * centered at [center] using exact orthographic 3D rotation so every face shares identical vertices.
 */
internal fun projectBookBox(
    center: Offset,
    bookWidth: Float,
    bookHeight: Float,
    bookDepth: Float,
    yawDeg: Float,
    pitchDeg: Float,
): ProjectedBookBox {
    val yawRad = yawDeg * (PI / 180.0)
    val pitchRad = pitchDeg * (PI / 180.0)
    val cosY = cos(yawRad).toFloat()
    val sinY = sin(yawRad).toFloat()
    val cosX = cos(pitchRad).toFloat()
    val sinX = sin(pitchRad).toFloat()

    fun project(x: Float, y: Float, z: Float): Offset {
        val x1 = x * cosY + z * sinY
        val z1 = -x * sinY + z * cosY
        // Positive pitch tips the top toward the camera so the top page block is visible.
        val y2 = y * cosX + z1 * sinX
        return Offset(center.x + x1, center.y + y2)
    }

    val hw = bookWidth / 2f
    val hh = bookHeight / 2f
    val hd = bookDepth / 2f

    return ProjectedBookBox(
        frontTopLeft = project(-hw, -hh, hd),
        frontTopRight = project(hw, -hh, hd),
        frontBottomRight = project(hw, hh, hd),
        frontBottomLeft = project(-hw, hh, hd),
        backTopLeft = project(-hw, -hh, -hd),
        backTopRight = project(hw, -hh, -hd),
        backBottomRight = project(hw, hh, -hd),
        backBottomLeft = project(-hw, hh, -hd),
        showRightSpine = sinY < -0.005f,
        showLeftPages = sinY > 0.005f,
        showTopPages = sinX > 0.005f,
    )
}

/** Builds a 2D affine matrix mapping rectangle (0..srcW, 0..srcH) onto parallelogram (tl, tr, bl). */
private fun quadAffineMatrix(
    srcWidth: Float,
    srcHeight: Float,
    topLeft: Offset,
    topRight: Offset,
    bottomLeft: Offset,
): Matrix {
    val ux = (topRight.x - topLeft.x) / srcWidth
    val uy = (topRight.y - topLeft.y) / srcWidth
    val vx = (bottomLeft.x - topLeft.x) / srcHeight
    val vy = (bottomLeft.y - topLeft.y) / srcHeight
    return Matrix(
        floatArrayOf(
            ux, uy, 0f, 0f,
            vx, vy, 0f, 0f,
            0f, 0f, 1f, 0f,
            topLeft.x, topLeft.y, 0f, 1f,
        ),
    )
}

/** Cover art that fills its box, with a book icon when there is none. */
@Composable
fun CoverImage(
    coverUrl: String?,
    contentDescription: String,
    modifier: Modifier = Modifier,
    shape: Shape = COVER_SHAPE,
) {
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier,
    ) {
        if (!coverUrl.isNullOrBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.Book,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A 3D physical Japanese tankōbon manga volume with sharp paper corners, a right-hand spine
 * displaying the vertical title, a receding top page block, grounded shadow, and hover inspection.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MangaBook3D(
    title: String,
    coverUrl: String?,
    modifier: Modifier = Modifier,
    tintColors: TintColors? = null,
    highlight: Color? = null,
    badge: String? = null,
    interactionSource: MutableInteractionSource? = null,
) {
    val ownInteractionSource = remember { MutableInteractionSource() }
    val activeInteractionSource = interactionSource ?: ownInteractionSource
    val hovered by activeInteractionSource.collectIsHoveredAsState()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var pointerPosition by remember { mutableStateOf(Offset.Zero) }

    val resolvedTint = tintColors ?: rememberTintColors(coverUrl)
    val coverPainter = rememberAsyncImagePainter(model = coverUrl?.takeIf { it.isNotBlank() })
    val painterState by coverPainter.state.collectAsState()
    val textMeasurer = rememberTextMeasurer()

    val surfaceFallback = MaterialTheme.colorScheme.surfaceContainerHighest
    val onSurfaceFallback = MaterialTheme.colorScheme.onSurfaceVariant
    val badgeBg = MaterialTheme.colorScheme.primary
    val badgeFg = MaterialTheme.colorScheme.onPrimary

    val targetTilt = calculateBookTilt(
        hovered = hovered,
        pointerX = pointerPosition.x,
        pointerY = pointerPosition.y,
        width = canvasSize.width.toFloat(),
        height = canvasSize.height.toFloat(),
    )

    val springSpec = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow,
    )
    val yawDeg by animateFloatAsState(targetTilt.yawDeg, animationSpec = springSpec)
    val pitchDeg by animateFloatAsState(targetTilt.pitchDeg, animationSpec = springSpec)
    val liftDp by animateFloatAsState(if (hovered) -6f else 0f, animationSpec = springSpec)
    val scale by animateFloatAsState(if (hovered) 1.04f else 1f, animationSpec = springSpec)
    val sheenAlpha by animateFloatAsState(if (hovered) 0.22f else 0.07f, animationSpec = springSpec)
    val sheenX by animateFloatAsState(targetTilt.sheenX, animationSpec = springSpec)
    val sheenY by animateFloatAsState(targetTilt.sheenY, animationSpec = springSpec)

    val spineBaseColor = remember(resolvedTint.tint, resolvedTint.accent) {
        lerp(resolvedTint.tint, resolvedTint.accent, 0.22f)
    }
    val spineTextColor = remember(spineBaseColor) {
        val lum = 0.2126f * spineBaseColor.red + 0.7152f * spineBaseColor.green + 0.0722f * spineBaseColor.blue
        if (lum > 0.45f) Color(0xFF161618) else Color(0xFFF4F3F6)
    }

    val hoverModifier = if (interactionSource == null) {
        Modifier.hoverable(activeInteractionSource)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(hoverModifier)
            .onSizeChanged { canvasSize = it }
            .onPointerEvent(PointerEventType.Move) { event ->
                event.changes.firstOrNull()?.position?.let { pointerPosition = it }
            }
            .onPointerEvent(PointerEventType.Enter) { event ->
                event.changes.firstOrNull()?.position?.let { pointerPosition = it }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val bookW = size.width * COVER_WIDTH_FRACTION * scale
            val bookH = size.height * COVER_HEIGHT_FRACTION * scale
            val bookD = bookW * BOOK_DEPTH_TO_WIDTH_RATIO
            val center = Offset(
                x = size.width * 0.49f,
                y = size.height * 0.51f + liftDp.dp.toPx(),
            )

            val box = projectBookBox(
                center = center,
                bookWidth = bookW,
                bookHeight = bookH,
                bookDepth = bookD,
                yawDeg = yawDeg,
                pitchDeg = pitchDeg,
            )

            // 1. Grounded cast shadow on the shelf beneath the standing manga volume.
            drawGroundedBookShadow(box, hovered, liftDp.dp.toPx())

            // 2. Top stacked paper page block receding between front cover and back cover.
            if (box.showTopPages) {
                drawTopPageBlock(box, spineBaseColor)
            }

            // 3. Right-hand Japanese manga spine (or left page fore-edge when rotated right).
            if (box.showRightSpine) {
                drawRightSpine(
                    box = box,
                    spineWidth = bookD,
                    spineHeight = bookH,
                    spineColor = spineBaseColor,
                    accentColor = resolvedTint.accent,
                    textColor = spineTextColor,
                    title = title,
                    textMeasurer = textMeasurer,
                )
            } else if (box.showLeftPages) {
                drawLeftPageForeEdge(box)
            }

            // 4. Front cover mapped onto the exact projected 3D front face.
            drawFrontCover(
                box = box,
                coverWidth = bookW,
                coverHeight = bookH,
                painter = coverPainter,
                hasLoadedImage = painterState is AsyncImagePainter.State.Success,
                fallbackBg = surfaceFallback,
                fallbackFg = onSurfaceFallback,
                highlight = highlight,
                sheenX = sheenX,
                sheenY = sheenY,
                sheenAlpha = sheenAlpha,
                badge = badge,
                badgeBg = badgeBg,
                badgeFg = badgeFg,
                textMeasurer = textMeasurer,
            )
        }
    }
}

/** A 3D manga volume cover with its title below. */
@Composable
fun CoverCard(
    title: String,
    coverUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlight: Color? = null,
    badge: String? = null,
    titleScale: Float = 1f,
    titleAlign: TextAlign = TextAlign.Start,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val baseTitleStyle = MaterialTheme.typography.titleSmall
    val titleStyle = if (titleScale == 1f) {
        baseTitleStyle
    } else {
        baseTitleStyle.copy(
            fontSize = baseTitleStyle.fontSize * titleScale,
            lineHeight = baseTitleStyle.lineHeight * titleScale,
        )
    }

    Column(
        modifier = modifier
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MangaBook3D(
            title = title,
            coverUrl = coverUrl,
            highlight = highlight,
            badge = badge,
            interactionSource = interactionSource,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        )

        Text(
            text = title,
            style = titleStyle,
            textAlign = titleAlign,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun DrawScope.drawGroundedBookShadow(
    box: ProjectedBookBox,
    hovered: Boolean,
    liftPx: Float,
) {
    val dropY = (3.dp.toPx() - liftPx * 0.55f).coerceAtLeast(2.dp.toPx())
    val castX = 8.dp.toPx()
    val castY = 5.dp.toPx()

    // Soft cast shadow projected back-right from the base of the standing book.
    val castPath = Path().apply {
        moveTo(box.frontBottomLeft.x + 2.dp.toPx(), box.frontBottomLeft.y + dropY)
        lineTo(box.frontBottomRight.x + 2.dp.toPx(), box.frontBottomRight.y + dropY)
        lineTo(box.backBottomRight.x + castX, box.backBottomRight.y + dropY + castY)
        lineTo(box.backBottomLeft.x + castX * 0.6f, box.backBottomLeft.y + dropY + castY)
        close()
    }
    drawPath(
        path = castPath,
        color = Color.Black.copy(alpha = if (hovered) 0.22f else 0.18f),
    )

    // Tight contact shadow directly under the bottom edges of the book.
    val contactPath = Path().apply {
        moveTo(box.frontBottomLeft.x, box.frontBottomLeft.y + dropY * 0.45f)
        lineTo(box.frontBottomRight.x, box.frontBottomRight.y + dropY * 0.45f)
        lineTo(box.backBottomRight.x + 2.dp.toPx(), box.backBottomRight.y + dropY * 0.7f)
        lineTo(box.backBottomLeft.x + 2.dp.toPx(), box.backBottomLeft.y + dropY * 0.7f)
        close()
    }
    drawPath(
        path = contactPath,
        color = Color.Black.copy(alpha = if (hovered) 0.30f else 0.38f),
    )
}

private fun DrawScope.drawTopPageBlock(
    box: ProjectedBookBox,
    coverEdgeColor: Color,
) {
    val topPath = Path().apply {
        moveTo(box.frontTopLeft.x, box.frontTopLeft.y)
        lineTo(box.frontTopRight.x, box.frontTopRight.y)
        lineTo(box.backTopRight.x, box.backTopRight.y)
        lineTo(box.backTopLeft.x, box.backTopLeft.y)
        close()
    }

    // Warm cream/off-white stacked manga paper top face.
    drawPath(
        path = topPath,
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFECE6D9),
                Color(0xFFDCD5C5),
                Color(0xFFC8C0B0),
            ),
            start = box.frontTopLeft,
            end = box.backTopRight,
        ),
    )

    // Stacked page strata lines receding from front cover to back cover.
    val strataCount = 8
    for (i in 1 until strataCount) {
        val t = i / strataCount.toFloat()
        val pLeft = Offset(
            x = box.frontTopLeft.x + (box.backTopLeft.x - box.frontTopLeft.x) * t,
            y = box.frontTopLeft.y + (box.backTopLeft.y - box.frontTopLeft.y) * t,
        )
        val pRight = Offset(
            x = box.frontTopRight.x + (box.backTopRight.x - box.frontTopRight.x) * t,
            y = box.frontTopRight.y + (box.backTopRight.y - box.frontTopRight.y) * t,
        )
        drawLine(
            color = Color(0x30524A3E),
            start = pLeft,
            end = pRight,
            strokeWidth = 0.75.dp.toPx(),
        )
    }

    // Thin front-cover and back-cover cardboard lips framing the pages (like real tankōbon).
    val coverRim = lerp(coverEdgeColor, Color.Black, 0.35f)
    drawLine(
        color = coverRim,
        start = box.backTopLeft,
        end = box.backTopRight,
        strokeWidth = 1.6.dp.toPx(),
    )
    drawLine(
        color = Color.Black.copy(alpha = 0.25f),
        start = box.frontTopLeft,
        end = box.backTopLeft,
        strokeWidth = 1.dp.toPx(),
    )
    drawLine(
        color = Color.White.copy(alpha = 0.28f),
        start = box.frontTopLeft,
        end = box.frontTopRight,
        strokeWidth = 1.dp.toPx(),
    )
}

private fun DrawScope.drawRightSpine(
    box: ProjectedBookBox,
    spineWidth: Float,
    spineHeight: Float,
    spineColor: Color,
    accentColor: Color,
    textColor: Color,
    title: String,
    textMeasurer: TextMeasurer,
) {
    val matrix = quadAffineMatrix(
        srcWidth = spineWidth,
        srcHeight = spineHeight,
        topLeft = box.frontTopRight,
        topRight = box.backTopRight,
        bottomLeft = box.frontBottomRight,
    )

    withTransform({ transform(matrix) }) {
        clipRect(0f, 0f, spineWidth, spineHeight) {
            // Base spine dust-jacket color.
            drawRect(color = spineColor, size = Size(spineWidth, spineHeight))

            // Top tankōbon accent band (like Jump Comics / Dragon Ball spines).
            val bandHeight = spineHeight * 0.085f
            drawRect(
                color = accentColor.copy(alpha = 0.85f),
                topLeft = Offset(0f, spineHeight * 0.045f),
                size = Size(spineWidth, bandHeight),
            )

            // Small publisher mark near the bottom of the spine.
            drawRect(
                color = textColor.copy(alpha = 0.28f),
                topLeft = Offset(spineWidth * 0.22f, spineHeight * 0.90f),
                size = Size(spineWidth * 0.56f, spineHeight * 0.032f),
            )

            // Vertical manga title rotated 90° clockwise along the spine.
            val availableLength = (spineHeight * 0.68f).toInt().coerceAtLeast(1)
            val fontSizeSp = (spineWidth * 0.44f / density).coerceIn(7f, 11.5f).sp
            val textLayout = textMeasurer.measure(
                text = title,
                style = TextStyle(
                    color = textColor.copy(alpha = 0.92f),
                    fontSize = fontSizeSp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.4.sp,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                constraints = Constraints(maxWidth = availableLength),
            )
            val textStartY = spineHeight * 0.17f
            val centerX = spineWidth * 0.5f
            rotate(degrees = 90f, pivot = Offset(centerX, textStartY)) {
                drawText(
                    textLayoutResult = textLayout,
                    topLeft = Offset(
                        x = centerX,
                        y = textStartY - textLayout.size.height / 2f,
                    ),
                )
            }

            // Cylindrical spine shading + hinge shadow on the left edge (where it meets the front cover).
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.36f),
                        0.16f to Color.White.copy(alpha = 0.14f),
                        0.65f to Color.Black.copy(alpha = 0.08f),
                        1.0f to Color.Black.copy(alpha = 0.42f),
                    ),
                    startX = 0f,
                    endX = spineWidth,
                ),
                size = Size(spineWidth, spineHeight),
            )

            // Subtle dust-jacket fold shadows at top and bottom of spine.
            drawRect(
                brush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.24f),
                        0.05f to Color.Transparent,
                        0.95f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.30f),
                    ),
                    startY = 0f,
                    endY = spineHeight,
                ),
                size = Size(spineWidth, spineHeight),
            )
        }
    }
}

private fun DrawScope.drawLeftPageForeEdge(box: ProjectedBookBox) {
    val leftPath = Path().apply {
        moveTo(box.backTopLeft.x, box.backTopLeft.y)
        lineTo(box.frontTopLeft.x, box.frontTopLeft.y)
        lineTo(box.frontBottomLeft.x, box.frontBottomLeft.y)
        lineTo(box.backBottomLeft.x, box.backBottomLeft.y)
        close()
    }

    drawPath(
        path = leftPath,
        brush = Brush.linearGradient(
            colors = listOf(
                Color(0xFFC6BEB0),
                Color(0xFFEAE4D7),
                Color(0xFFD5CEBF),
            ),
            start = box.backTopLeft,
            end = box.frontTopLeft,
        ),
    )

    val strataCount = 8
    for (i in 1 until strataCount) {
        val t = i / strataCount.toFloat()
        val pTop = Offset(
            x = box.backTopLeft.x + (box.frontTopLeft.x - box.backTopLeft.x) * t,
            y = box.backTopLeft.y + (box.frontTopLeft.y - box.backTopLeft.y) * t,
        )
        val pBottom = Offset(
            x = box.backBottomLeft.x + (box.frontBottomLeft.x - box.backBottomLeft.x) * t,
            y = box.backBottomLeft.y + (box.frontBottomLeft.y - box.backBottomLeft.y) * t,
        )
        drawLine(
            color = Color(0x334E463A),
            start = pTop,
            end = pBottom,
            strokeWidth = 0.75.dp.toPx(),
        )
    }
}

private fun DrawScope.drawFrontCover(
    box: ProjectedBookBox,
    coverWidth: Float,
    coverHeight: Float,
    painter: AsyncImagePainter,
    hasLoadedImage: Boolean,
    fallbackBg: Color,
    fallbackFg: Color,
    highlight: Color?,
    sheenX: Float,
    sheenY: Float,
    sheenAlpha: Float,
    badge: String?,
    badgeBg: Color,
    badgeFg: Color,
    textMeasurer: TextMeasurer,
) {
    val matrix = quadAffineMatrix(
        srcWidth = coverWidth,
        srcHeight = coverHeight,
        topLeft = box.frontTopLeft,
        topRight = box.frontTopRight,
        bottomLeft = box.frontBottomLeft,
    )

    withTransform({ transform(matrix) }) {
        clipRect(0f, 0f, coverWidth, coverHeight) {
            drawRect(color = fallbackBg, size = Size(coverWidth, coverHeight))

            if (hasLoadedImage) {
                val src = painter.intrinsicSize
                if (src.isSpecified && src.width > 0f && src.height > 0f) {
                    val cropScale = maxOf(coverWidth / src.width, coverHeight / src.height)
                    val drawW = src.width * cropScale
                    val drawH = src.height * cropScale
                    translate(
                        left = (coverWidth - drawW) / 2f,
                        top = (coverHeight - drawH) / 2f,
                    ) {
                        with(painter) {
                            draw(Size(drawW, drawH))
                        }
                    }
                } else {
                    with(painter) {
                        draw(Size(coverWidth, coverHeight))
                    }
                }
            } else {
                // Minimal printed placeholder motif when cover image is absent or loading.
                val inset = coverWidth * 0.16f
                drawRect(
                    color = fallbackFg.copy(alpha = 0.12f),
                    topLeft = Offset(inset, inset),
                    size = Size(coverWidth - inset * 2f, coverHeight - inset * 2f),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
            }

            // Right-edge Japanese spine hinge groove & dust-jacket fold highlight.
            val hingeWidth = (coverWidth * 0.08f).coerceIn(7.dp.toPx(), 13.dp.toPx())
            drawRect(
                brush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.45f to Color.White.copy(alpha = 0.14f),
                        0.62f to Color.Black.copy(alpha = 0.30f),
                        0.82f to Color.White.copy(alpha = 0.18f),
                        1.0f to Color.Black.copy(alpha = 0.34f),
                    ),
                    startX = coverWidth - hingeWidth,
                    endX = coverWidth,
                ),
                topLeft = Offset(coverWidth - hingeWidth, 0f),
                size = Size(hingeWidth, coverHeight),
            )

            // Crisp paper-edge highlight along the left opening edge.
            val leftEdgeWidth = 3.dp.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                    startX = 0f,
                    endX = leftEdgeWidth,
                ),
                size = Size(leftEdgeWidth, coverHeight),
            )

            // Dynamic gloss/satin paper sheen tracking cursor position.
            val sheenCenter = Offset(coverWidth * sheenX, coverHeight * sheenY)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = sheenAlpha),
                        Color.White.copy(alpha = sheenAlpha * 0.22f),
                        Color.Transparent,
                    ),
                    center = sheenCenter,
                    radius = maxOf(coverWidth, coverHeight) * 0.9f,
                ),
                size = Size(coverWidth, coverHeight),
            )

            // Crisp outer edge border (or accent highlight ring).
            drawRect(
                color = highlight ?: Color.White.copy(alpha = 0.16f),
                size = Size(coverWidth, coverHeight),
                style = Stroke(width = if (highlight != null) 3.dp.toPx() else 1.dp.toPx()),
            )

            // Unread chapter count badge on the top-left corner of the front cover.
            if (!badge.isNullOrBlank()) {
                val badgeLayout = textMeasurer.measure(
                    text = badge,
                    style = TextStyle(
                        color = badgeFg,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
                val padH = 7.dp.toPx()
                val padV = 3.dp.toPx()
                val margin = 7.dp.toPx()
                val pillW = badgeLayout.size.width + padH * 2f
                val pillH = badgeLayout.size.height + padV * 2f
                drawRoundRect(
                    color = badgeBg,
                    topLeft = Offset(margin, margin),
                    size = Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                )
                drawText(
                    textLayoutResult = badgeLayout,
                    topLeft = Offset(margin + padH, margin + padV),
                )
            }
        }
    }
}
