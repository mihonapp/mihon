package eu.kanade.presentation.manga

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import io.github.alexzhirkevich.qrose.options.QrBallShape
import io.github.alexzhirkevich.qrose.options.QrBrush
import io.github.alexzhirkevich.qrose.options.QrErrorCorrectionLevel
import io.github.alexzhirkevich.qrose.options.QrFrameShape
import io.github.alexzhirkevich.qrose.options.QrPixelShape
import io.github.alexzhirkevich.qrose.options.roundCorners
import io.github.alexzhirkevich.qrose.options.solid
import io.github.alexzhirkevich.qrose.rememberQrCodePainter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.secondaryItemAlpha

@Composable
fun MangaQrCodeDialog(
    link: String,
    title: String,
    sourceName: String,
    onDismissRequest: () -> Unit,
) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        MangaQrCodeContent(link = link, title = title, sourceName = sourceName)
    }
}

@Composable
private fun MangaQrCodeContent(
    link: String,
    title: String,
    sourceName: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(MaterialTheme.padding.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        val qrCode = rememberQrCodePainter(link) {
            shapes {
                darkPixel = QrPixelShape.roundCorners()
                frame = QrFrameShape.roundCorners(0.25f)
                ball = QrBallShape.roundCorners(0.25f)
            }
            colors {
                dark = QrBrush.solid(QrDark)
            }
            errorCorrectionLevel = QrErrorCorrectionLevel.Medium
        }
        // Dark on light in both themes, since many scanners can't read an inverted code
        Surface(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .fillMaxWidth()
                .aspectRatio(1f),
            shape = RoundedCornerShape(16.dp),
            color = QrLight,
        ) {
            Image(
                painter = qrCode,
                contentDescription = stringResource(MR.strings.action_show_qr_code),
                modifier = Modifier.padding(MaterialTheme.padding.medium),
            )
        }
        Text(
            text = title,
            modifier = Modifier.padding(top = MaterialTheme.padding.small),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = sourceName,
            modifier = Modifier.secondaryItemAlpha(),
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            text = stringResource(MR.strings.share_link_qr_hint),
            modifier = Modifier.secondaryItemAlpha(),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

private val QrDark = Color.Black
private val QrLight = Color.White

@PreviewLightDark
@Composable
private fun MangaQrCodeContentPreview() {
    TachiyomiPreviewTheme {
        Surface {
            MangaQrCodeContent(
                link = "mihon://manga?source=1&url=%2Fmanga%2F1&title=One%20Piece&sourceName=MangaDex",
                title = "One Piece",
                sourceName = "MangaDex",
            )
        }
    }
}
