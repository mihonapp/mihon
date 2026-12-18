package eu.kanade.presentation.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.tachiyomi.data.translate.BubbleData
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel.TranslationState
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Close
import mihon.icons.materialsymbols.rounded.Error
import mihon.icons.materialsymbols.rounded.Refresh
import mihon.icons.materialsymbols.rounded.Save
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun TranslatePageDialog(
    state: TranslationState,
    onDismissRequest: () -> Unit,
    onRetry: () -> Unit,
    onConfirm: (language: String, engine: String, apiKey: String, auto: Boolean, ocr: String) -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSaveTranslation: (List<String>) -> Unit,
    isRtl: Boolean,
    pageLabel: String?,
    initialLanguage: String,
    initialEngine: String,
    initialApiKey: String,
    initialAuto: Boolean,
    initialOcr: String,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            when (state) {
                is TranslationState.Pick -> TranslationPickerContent(
                    initialLanguage = initialLanguage,
                    initialEngine = initialEngine,
                    initialApiKey = initialApiKey,
                    initialAuto = initialAuto,
                    initialOcr = initialOcr,
                    onDismiss = onDismissRequest,
                    onConfirm = onConfirm,
                )
                is TranslationState.Loading -> StateScaffold(
                    title = stringResource(MR.strings.translation_page_title),
                    onDismiss = onDismissRequest,
                ) {
                    TranslatingContent()
                }
                is TranslationState.Done -> TranslatedPageContent(
                    state = state,
                    isRtl = isRtl,
                    pageLabel = pageLabel,
                    onDismissRequest = onDismissRequest,
                    onPreviousPage = onPreviousPage,
                    onNextPage = onNextPage,
                    onSaveTranslation = onSaveTranslation,
                )
                is TranslationState.Error -> StateScaffold(
                    title = stringResource(MR.strings.translation_page_title),
                    onDismiss = onDismissRequest,
                ) {
                    TranslationErrorContent(
                        detail = state.detail,
                        onRetry = onRetry,
                        onPreviousPage = onPreviousPage,
                        onNextPage = onNextPage,
                    )
                }
            }
        }
    }
}

@Composable
private fun StateScaffold(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        DialogTopBar(title = title, onClose = onDismiss)
        HorizontalDivider()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            content()
        }
    }
}

@Composable
private fun DialogTopBar(title: String, onClose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onClose) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Close,
                contentDescription = stringResource(MR.strings.action_close),
            )
        }
    }
}

@Composable
private fun TranslationPickerContent(
    initialLanguage: String,
    initialEngine: String,
    initialApiKey: String,
    initialAuto: Boolean,
    initialOcr: String,
    onDismiss: () -> Unit,
    onConfirm: (language: String, engine: String, apiKey: String, auto: Boolean, ocr: String) -> Unit,
) {
    var language by remember { mutableStateOf(initialLanguage) }
    var engine by remember { mutableStateOf(initialEngine) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var auto by remember { mutableStateOf(initialAuto) }
    var ocr by remember { mutableStateOf(initialOcr) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding(),
    ) {
        DialogTopBar(title = stringResource(MR.strings.translation_page_title), onClose = onDismiss)
        HorizontalDivider()

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            PickerSection(title = stringResource(MR.strings.translation_ocr)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((value, label) in TRANSLATION_OCR) {
                        FilterChip(
                            selected = ocr == value,
                            onClick = { ocr = value },
                            label = { Text(label) },
                        )
                    }
                }
            }

            PickerSection(title = stringResource(MR.strings.translation_language)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((code, label) in TRANSLATION_LANGUAGES) {
                        FilterChip(
                            selected = language == code,
                            onClick = { language = code },
                            label = { Text(label) },
                        )
                    }
                }
            }

            PickerSection(title = stringResource(MR.strings.translation_engine)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((value, label) in TRANSLATION_ENGINES) {
                        FilterChip(
                            selected = engine == value,
                            onClick = { engine = value },
                            label = { Text(label) },
                        )
                    }
                }
                // Google works without a key, so the field is just noise there.
                if (engine != "google") {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(MR.strings.translation_api_key)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )
                    Text(
                        text = stringResource(MR.strings.translation_api_key_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = stringResource(MR.strings.translation_auto),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = stringResource(MR.strings.translation_auto_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = auto, onCheckedChange = { auto = it })
                }
            }
        }

        Surface(tonalElevation = 3.dp) {
            Button(
                onClick = { onConfirm(language, engine, apiKey, auto, ocr) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Text(stringResource(MR.strings.translate_page))
            }
        }
    }
}

@Composable
private fun PickerSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        content()
    }
}

@Composable
private fun TranslatedPageContent(
    state: TranslationState.Done,
    isRtl: Boolean,
    pageLabel: String?,
    onDismissRequest: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSaveTranslation: (List<String>) -> Unit,
) {
    val image = state.image
    var dragX by remember { mutableStateOf(0f) }
    var editingIndex by remember(state.bubbles) { mutableStateOf<Int?>(null) }
    var editText by remember { mutableStateOf("") }
    val editingBubble = editingIndex?.let { state.bubbles.getOrNull(it) }

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(image.width.toFloat() / image.height.toFloat())
                    .pointerInput(image, isRtl) {
                        val threshold = 48.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                val forward = if (isRtl) dragX > threshold else dragX < -threshold
                                val backward = if (isRtl) dragX < -threshold else dragX > threshold
                                when {
                                    forward -> onNextPage()
                                    backward -> onPreviousPage()
                                }
                                dragX = 0f
                            },
                        ) { change, amount ->
                            dragX += amount
                            change.consume()
                        }
                    },
            ) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = pageLabel,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
                if (editingIndex == null && !state.saving && state.bubbles.isNotEmpty()) {
                    BubbleTapOverlay(
                        bubbles = state.bubbles,
                        imageWidth = image.width,
                        imageHeight = image.height,
                        onBubbleClick = { index ->
                            editingIndex = index
                            editText = state.bubbles.getOrNull(index)?.translation.orEmpty()
                        },
                    )
                }
            }
        }

        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
            tonalElevation = 4.dp,
        ) {
            IconButton(onClick = onDismissRequest) {
                Icon(
                    imageVector = MaterialSymbols.Rounded.Close,
                    contentDescription = stringResource(MR.strings.action_close),
                )
            }
        }

        if (editingBubble == null && !state.saving && state.bubbles.isNotEmpty()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                tonalElevation = 4.dp,
            ) {
                Text(
                    text = stringResource(MR.strings.translation_bubble_hint),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }

        if (state.saving) {
            Surface(
                modifier = Modifier.align(Alignment.Center),
                shape = RoundedCornerShape(16.dp),
                tonalElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(
                        text = stringResource(MR.strings.translation_saving),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        if (editingBubble != null) {
            BubbleEditPanel(
                index = editingIndex!! + 1,
                bubble = editingBubble,
                value = editText,
                enabled = !state.saving,
                error = state.error,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding(),
                onValueChange = { editText = it },
                onCancel = { editingIndex = null },
                onSave = {
                    val translations = state.bubbles.mapIndexed { i, bubble ->
                        if (i == editingIndex) editText else bubble.translation
                    }
                    editingIndex = null
                    onSaveTranslation(translations)
                },
            )
        } else {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                tonalElevation = 4.dp,
            ) {
                Column {
                    if (state.error != null) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isRtl) {
                            Button(onClick = onNextPage, modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(MR.strings.spen_next_page),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            PageLabel(pageLabel, Modifier.weight(1f))
                            OutlinedButton(onClick = onPreviousPage, modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(MR.strings.spen_previous_page),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            OutlinedButton(onClick = onPreviousPage, modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(MR.strings.spen_previous_page),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            PageLabel(pageLabel, Modifier.weight(1f))
                            Button(onClick = onNextPage, modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(MR.strings.spen_next_page),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BubbleTapOverlay(
    bubbles: List<BubbleData>,
    imageWidth: Int,
    imageHeight: Int,
    onBubbleClick: (Int) -> Unit,
) {
    if (imageWidth <= 0 || imageHeight <= 0) return
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        bubbles.forEachIndexed { index, bubble ->
            val rect = bubble.rect
            if (rect.size < 4 || rect[2] <= 0 || rect[3] <= 0) return@forEachIndexed
            val left = (boxWidth * (rect[0].toFloat() / imageWidth)).coerceAtLeast(0.dp)
            val top = (boxHeight * (rect[1].toFloat() / imageHeight)).coerceAtLeast(0.dp)
            val width = boxWidth * (rect[2].toFloat() / imageWidth)
            val height = boxHeight * (rect[3].toFloat() / imageHeight)
            if (width <= 0.dp || height <= 0.dp) return@forEachIndexed
            Box(
                modifier = Modifier
                    .offset(x = left, y = top)
                    .size(width = width, height = height)
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(6.dp),
                    )
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { onBubbleClick(index) },
            )
        }
    }
}

@Composable
private fun BubbleEditPanel(
    index: Int,
    bubble: BubbleData,
    value: String,
    enabled: Boolean,
    error: String?,
    onValueChange: (String) -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(MR.strings.translation_bubble_number, index),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (bubble.source.isNotBlank()) {
                        Text(
                            text = bubble.source,
                            style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(onClick = onCancel, enabled = enabled) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Close,
                        contentDescription = stringResource(MR.strings.action_cancel),
                    )
                }
            }
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Content),
                maxLines = 4,
            )
            if (error != null) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCancel, enabled = enabled, modifier = Modifier.weight(1f)) {
                    Text(stringResource(MR.strings.action_cancel))
                }
                Button(onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Save,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(MR.strings.action_save),
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PageLabel(label: String?, modifier: Modifier = Modifier) {
    if (label != null) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = modifier,
        )
    }
}

private val TRANSLATION_LANGUAGES = listOf(
    "ar" to "العربية",
    "en" to "English",
    "fr" to "Français",
    "es" to "Español",
    "de" to "Deutsch",
    "tr" to "Türkçe",
    "it" to "Italiano",
    "pt" to "Português",
    "ru" to "Русский",
    "id" to "Bahasa Indonesia",
)

private val TRANSLATION_ENGINES = listOf(
    "google" to "Google",
    "deepl" to "DeepL",
    "libre" to "LibreTranslate",
    "openai" to "OpenAI",
)

private val TRANSLATION_OCR = listOf(
    "mlkit" to "ML Kit",
    "ppocr" to "PP-OCRv6",
)

@Composable
private fun TranslatingContent() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(
            text = stringResource(MR.strings.translating_page),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun TranslationErrorContent(
    detail: String?,
    onRetry: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = MaterialSymbols.Rounded.Error,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(40.dp),
        )
        Text(
            text = stringResource(MR.strings.translation_failed),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (detail != null) {
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Button(onClick = onRetry) {
            Icon(
                imageVector = MaterialSymbols.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = stringResource(MR.strings.action_retry),
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Row(
            modifier = Modifier.padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton(onClick = onPreviousPage) {
                Text(stringResource(MR.strings.spen_previous_page))
            }
            TextButton(onClick = onNextPage) {
                Text(stringResource(MR.strings.spen_next_page))
            }
        }
    }
}
