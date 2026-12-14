package eu.kanade.presentation.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import eu.kanade.tachiyomi.ui.reader.ReaderViewModel.TranslationState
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
            Box(modifier = Modifier.fillMaxSize()) {
                when (state) {
                    is TranslationState.Pick -> TranslationPickerContent(
                        initialLanguage = initialLanguage,
                        initialEngine = initialEngine,
                        initialApiKey = initialApiKey,
                        initialAuto = initialAuto,
                        initialOcr = initialOcr,
                        onConfirm = onConfirm,
                    )
                    is TranslationState.Loading -> TranslatingContent()
                    is TranslationState.Done -> Box(modifier = Modifier.fillMaxSize()) {
                        var dragX by remember { mutableStateOf(0f) }
                        Image(
                            bitmap = state.image.asImageBitmap(),
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .safeDrawingPadding()
                                .padding(8.dp)
                                .pointerInput(state, isRtl) {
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
                            contentScale = ContentScale.Fit,
                        )
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                            tonalElevation = 4.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .safeDrawingPadding()
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (isRtl) {
                                    Button(
                                        onClick = onNextPage,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(MR.strings.spen_next_page))
                                    }
                                    if (pageLabel != null) {
                                        Text(
                                            text = pageLabel,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Button(
                                        onClick = onPreviousPage,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(MR.strings.spen_previous_page))
                                    }
                                } else {
                                    Button(
                                        onClick = onPreviousPage,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(MR.strings.spen_previous_page))
                                    }
                                    if (pageLabel != null) {
                                        Text(
                                            text = pageLabel,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    Button(
                                        onClick = onNextPage,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(stringResource(MR.strings.spen_next_page))
                                    }
                                }
                            }
                        }
                    }
                    is TranslationState.Error -> TranslationErrorContent(
                        detail = state.detail,
                        onRetry = onRetry,
                        onPreviousPage = onPreviousPage,
                        onNextPage = onNextPage,
                    )
                }

                TextButton(
                    onClick = onDismissRequest,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .safeDrawingPadding()
                        .padding(8.dp),
                ) {
                    Text(stringResource(MR.strings.action_close))
                }
            }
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
    onConfirm: (language: String, engine: String, apiKey: String, auto: Boolean, ocr: String) -> Unit,
) {
    var language by remember { mutableStateOf(initialLanguage) }
    var engine by remember { mutableStateOf(initialEngine) }
    var apiKey by remember { mutableStateOf(initialApiKey) }
    var auto by remember { mutableStateOf(initialAuto) }
    var ocr by remember { mutableStateOf(initialOcr) }

    val ocrOptions = listOf(
        "mlkit" to stringResource(MR.strings.translation_ocr_mlkit),
        "ppocr" to stringResource(MR.strings.translation_ocr_ppocr),
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 64.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = stringResource(MR.strings.translation_ocr),
            style = MaterialTheme.typography.titleMedium,
        )
        for ((value, label) in ocrOptions) {
            ChoiceRow(label = label, selected = ocr == value) { ocr = value }
        }

        Text(
            text = stringResource(MR.strings.translation_language),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp),
        )
        for ((code, label) in TRANSLATION_LANGUAGES) {
            ChoiceRow(label = label, selected = language == code) { language = code }
        }

        Text(
            text = stringResource(MR.strings.translation_engine),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 20.dp),
        )
        for ((value, label) in TRANSLATION_ENGINES) {
            ChoiceRow(label = label, selected = engine == value) { engine = value }
        }

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text(stringResource(MR.strings.translation_api_key)) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            singleLine = true,
        )
        Text(
            text = stringResource(MR.strings.translation_api_key_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.padding(top = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Switch(checked = auto, onCheckedChange = { auto = it })
            Text(stringResource(MR.strings.translation_auto))
        }

        Button(
            onClick = { onConfirm(language, engine, apiKey, auto, ocr) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 20.dp),
        ) {
            Text(stringResource(MR.strings.translate_page))
        }
    }
}

@Composable
private fun ChoiceRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label)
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
        TextButton(onClick = onRetry) {
            Text(stringResource(MR.strings.action_retry))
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
