package sh.taf.billi.ui.quickadd

import sh.taf.billi.ui.reading.ReadingSubject
import sh.taf.billi.ui.reading.readingShimmer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.taf.billi.ui.theme.spacing
import kotlinx.coroutines.delay

/** True for photos and screenshots, by extension or MIME type. */
internal val AttachedFile.isImage: Boolean
    get() = name.lowercase().let { n ->
        listOf(".jpg", ".jpeg", ".png", ".webp", ".heic").any(n::endsWith)
    } || source.mimeType?.startsWith("image/") == true

/**
 * Takes the place of the note form while the model reads, under the print
 * that [AiAddFlow] keeps on screen. The model call reports no progress, so
 * nothing here pretends to; a seconds counter shows it's alive.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiReadingPanel(state: AiAddUiState, onCancel: () -> Unit) {
    var seconds by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            seconds++
        }
    }

    val images = state.files.count { it.isImage }
    val title = when {
        state.voice != null && state.files.isEmpty() -> "Listening to your voice note…"
        state.files.size > 1 -> "Reading ${state.files.size} files…"
        state.files.size == 1 && images == 1 -> "Reading your image…"
        state.files.size == 1 -> "Reading your file…"
        else -> "Reading your note…"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(top = MaterialTheme.spacing.small)
                .readingShimmer()
                .semantics { liveRegion = LiveRegionMode.Polite }
        )
        Spacer(Modifier.height(MaterialTheme.spacing.smaller))
        Text(
            text = "Finding amounts, dates, merchants and accounts. You'll check every draft before it's saved.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(MaterialTheme.spacing.small))

        Text(
            text = when {
                seconds < 3 -> " "
                seconds < 25 -> "${seconds}s"
                else -> "${seconds}s · big files and slow models can take a minute"
            },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(MaterialTheme.spacing.medium))

        // What else went to the model, read-only. Whatever is on the print isn't repeated.
        if (state.note.isNotBlank() && state.subject !is ReadingSubject.Note) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.padding(MaterialTheme.spacing.medium),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Notes,
                        contentDescription = "Your note",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(MaterialTheme.spacing.small))
                    Text(
                        text = state.note.trim(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(MaterialTheme.spacing.small))
        }
        state.voice?.takeIf { state.subject !is ReadingSubject.Voice }?.let { clip ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StaticWaveform(clip.bars, width = 96.dp)
                    Spacer(Modifier.width(MaterialTheme.spacing.smaller))
                    Text(clock(clip.durationMs), style = MaterialTheme.typography.labelLarge)
                }
            }
            Spacer(Modifier.height(MaterialTheme.spacing.small))
        }
        if (state.files.size > 1) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)
            ) {
                state.files.forEach { file ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (file.isImage) Icons.Rounded.Image else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(MaterialTheme.spacing.smaller))
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(MaterialTheme.spacing.small))
        }

        Spacer(Modifier.height(MaterialTheme.spacing.smaller))
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = MaterialTheme.shapes.extraLarge
        ) {
            Text("Stop", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(MaterialTheme.spacing.smaller))
        Text(
            text = "You can close this sheet. Billi keeps reading and has the drafts ready when you open it again.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
