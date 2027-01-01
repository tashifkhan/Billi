package sh.taf.billi.ui.quickadd

import sh.taf.billi.ui.components.groupPositionOf
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import sh.taf.billi.ui.components.riseIn
import sh.taf.billi.ui.reading.RevealTitle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import sh.taf.billi.ai.QuickAddFailure
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.theme.spacing
import sh.taf.billi.ui.transaction.TransactionDatePickerDialog
import sh.taf.billi.ui.transaction.TransactionTimePickerDialog

/** The note and attachments that go to the model. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiNoteForm(
    state: AiAddUiState,
    aiReady: Boolean,
    canHear: Boolean,
    onNoteChange: (String) -> Unit,
    onAddPhotos: () -> Unit,
    onAddFiles: () -> Unit,
    onRemoveFile: (Int) -> Unit,
    onVoiceRecorded: (VoiceClip) -> Unit,
    onRemoveVoice: () -> Unit,
    onBeforeMicPrompt: () -> Unit,
    onDraft: () -> Unit,
    onOpenAiSettings: () -> Unit,
) {
    val haptics = rememberHaptics()
    val recorder = rememberVoiceRecorder()
    var micError by remember { mutableStateOf<String?>(null) }
    fun finishRecording() {
        when (val result = recorder.finish()) {
            is VoiceResult.Clip -> {
                haptics.confirm()
                onVoiceRecorded(result.clip)
            }
            VoiceResult.TooShort -> micError = "That was too short to hear. Hold on a little longer."
            VoiceResult.Silent -> {
                haptics.reject()
                micError = "Didn't catch anything. Check that the mic isn't covered or muted, and speak up a little."
            }
            null -> Unit
        }
    }
    fun startRecording() {
        micError = null
        haptics.click()
        recorder.start(onLimit = ::finishRecording, onError = { micError = it })
    }
    val micPermission = rememberMicPermission { granted ->
        if (granted) {
            startRecording()
        } else {
            micError = "Billi needs the microphone for voice notes. You can allow it in Android settings."
        }
    }
    val showMic = voiceCaptureSupported && canHear && aiReady
    val recording = recorder.recording
    val empty = state.note.isBlank() && state.files.isEmpty() && state.voice == null && !recording
    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        // Examples to start from; gone once there's anything to read.
        AnimatedVisibility(visible = empty) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AI_EXAMPLES.forEach { example ->
                    SuggestionChip(
                        onClick = {
                            haptics.tick()
                            onNoteChange(example)
                        },
                        label = { Text(example, maxLines = 1) },
                        icon = { Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(SuggestionChipDefaults.IconSize)) },
                        shape = MaterialTheme.shapes.large
                    )
                }
            }
        }

        // The composer: files, the note and the actions in one card, like a chat box.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(MaterialTheme.spacing.smaller)) {
                if ((state.files.isNotEmpty() || state.voice != null) && !recording) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(start = 4.dp, end = 4.dp, top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)
                    ) {
                        state.voice?.let { VoiceTile(it, onRemove = onRemoveVoice) }
                        state.files.forEach { file -> FileTile(file) { onRemoveFile(file.id) } }
                    }
                }
                AnimatedContent(
                    targetState = recording,
                    transitionSpec = { fadeIn() togetherWith fadeOut() using SizeTransform(clip = false) },
                    label = "voice composer"
                ) { isRecording ->
                if (isRecording) {
                    VoiceRecordingPanel(
                        recorder = recorder,
                        onDiscard = {
                            haptics.reject()
                            recorder.cancel()
                        },
                        onDone = ::finishRecording
                    )
                } else {
                Column {
                TextField(
                    value = state.note,
                    onValueChange = onNoteChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 8,
                    placeholder = {
                        Text(
                            if (state.files.isEmpty()) "Describe one or more payments…"
                            else "Add anything the files don't show, like which card paid…"
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent
                    )
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onAddPhotos, modifier = Modifier.handCursor()) {
                        Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Add photos")
                    }
                    IconButton(onClick = onAddFiles, modifier = Modifier.handCursor()) {
                        Icon(Icons.Rounded.AttachFile, contentDescription = "Add a PDF or file")
                    }
                    if (showMic) {
                        IconButton(
                            onClick = {
                                if (micPermission.granted) {
                                    startRecording()
                                } else {
                                    onBeforeMicPrompt()
                                    micPermission.request()
                                }
                            },
                            modifier = Modifier.handCursor()
                        ) {
                            Icon(
                                Icons.Rounded.Mic,
                                contentDescription = if (state.voice == null) "Record a voice note" else "Record again"
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onDraft,
                        enabled = state.canDraft && aiReady,
                        shape = RoundedCornerShape(20.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(MaterialTheme.spacing.smaller))
                        Text("Draft", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                }
                }
                }
            }
        }

        Text(
            text = when {
                recording -> "Say the amount, what it was for and how you paid. Several payments are fine."
                state.files.isNotEmpty() && state.voice != null -> "Your note and voice note go along with every file."
                state.files.isNotEmpty() -> "Your note goes along with every file."
                showMic -> "One payment or several, typed or spoken. Attach receipts, bills or screenshots too. " +
                    "You'll check every draft before it's saved."
                else -> "One payment or several, in your own words. Attach receipts, bills or screenshots too. " +
                    "You'll check every draft before it's saved."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = MaterialTheme.spacing.small)
        )

        if (!aiReady) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                shape = MaterialTheme.shapes.large
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "This needs an AI model with your own key.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onOpenAiSettings) { Text("Set up AI") }
                }
            }
        }

        micError?.let { ErrorNote(it) }
        state.error?.let { ErrorNote(it) }
    }
}

private val AI_EXAMPLES = listOf(
    "Lunch 240 at Chaayos yesterday",
    "Uber 180 on my HDFC card",
    "Got 5000 back from Ravi",
    "Rent 28000 on the 1st"
)

/** An attached file inside the composer: type icon, name, and a remove button. */
@Composable
private fun FileTile(file: AttachedFile, onRemove: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(start = if (file.preview != null) 6.dp else 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Crossfade(targetState = file.preview, label = "file thumbnail") { preview ->
                if (preview != null) {
                    Image(
                        bitmap = preview.image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.padding(vertical = 6.dp).size(36.dp).clip(RoundedCornerShape(10.dp))
                    )
                } else {
                    Icon(
                        if (file.isImage) Icons.Rounded.Image else Icons.Rounded.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = 15.dp).size(18.dp)
                    )
                }
            }
            Spacer(Modifier.width(MaterialTheme.spacing.smaller))
            Text(
                file.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 150.dp)
            )
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Remove ${file.name}", modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** The review's title row, with the way back. Several drafts can be ticked or unticked together. */
@Composable
internal fun AiReviewHeading(state: AiAddUiState, onBack: () -> Unit, onSelectAll: (Boolean) -> Unit) {
    val busy = state.busy != null
    val allSelected = state.rows.all { it.selected }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Lines the arrow up with the cards' edge, past the button's own padding.
        IconButton(onClick = onBack, enabled = !busy, modifier = Modifier.offset(x = (-12).dp).handCursor()) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to your note")
        }
        Box(Modifier.weight(1f).offset(x = (-8).dp)) {
            RevealTitle(
                text = if (state.rows.size == 1) "Check this draft" else "Check ${state.rows.size} drafts",
                style = MaterialTheme.typography.headlineSmall,
                delayMillis = 200
            )
        }
        if (state.rows.size > 1) {
            TextButton(onClick = { onSelectAll(!allSelected) }, enabled = !busy) {
                Text(if (allSelected) "Select none" else "Select all")
            }
        }
    }
}

/** The drafts, each editable, with a box to ask the model for changes. */
@Composable
internal fun AiReviewStep(
    state: AiAddUiState,
    categories: List<Category>,
    accounts: List<Account>,
    currency: String,
    onUpdate: (AiDraftRow) -> Unit,
    onRemove: (Int) -> Unit,
    onRefine: (String) -> Unit,
    onSave: () -> Unit,
) {
    var expandedKey by remember { mutableStateOf(state.rows.singleOrNull()?.key) }
    var instruction by rememberSaveable { mutableStateOf("") }
    var pickDateFor by remember { mutableStateOf<AiDraftRow?>(null) }
    var pickTimeFor by remember { mutableStateOf<AiDraftRow?>(null) }
    val busy = state.busy != null

    Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        state.rows.forEachIndexed { index, row ->
            key(row.key) {
            DraftReceipt(
                // One after another, after the heading. Past the first few they arrive together.
                modifier = Modifier.riseIn(rise = 20.dp, delayMillis = 300 + 70 * index.coerceAtMost(6)),
                row = row,
                position = groupPositionOf(index, state.rows.size),
                // A draft on its own has nothing to fold away for.
                expanded = expandedKey == row.key || state.rows.size == 1,
                only = state.rows.size == 1,
                enabled = !busy,
                categories = categories,
                accounts = accounts,
                currency = currency,
                onExpand = { expandedKey = if (expandedKey == row.key) null else row.key },
                onUpdate = onUpdate,
                onRemove = { onRemove(row.key) },
                onPickDate = { pickDateFor = row },
                onPickTime = { pickTimeFor = row },
            )
            }
        }
        }

        state.transcript?.let { TranscriptNote(it) }
        if (state.failures.isNotEmpty()) FailureNote(state.failures)

        OutlinedTextField(
            value = instruction,
            onValueChange = { instruction = it },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("Ask AI to change something") },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent
            ),
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null) },
            trailingIcon = {
                IconButton(
                    onClick = {
                        onRefine(instruction)
                        instruction = ""
                    },
                    enabled = instruction.isNotBlank() && !busy,
                    modifier = Modifier.handCursor()
                ) { Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Ask AI") }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = {
                if (instruction.isNotBlank()) {
                    onRefine(instruction)
                    instruction = ""
                }
            })
        )
        if (state.busy == AiBusy.REFINING) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        state.error?.let { ErrorNote(it) }

        val count = state.selectedCount
        Button(
            onClick = onSave,
            enabled = count > 0 && !busy,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = CircleShape
        ) {
            if (state.busy == AiBusy.SAVING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            } else {
                Text(
                    text = when (count) {
                        0 -> "Nothing picked"
                        1 -> "Save transaction"
                        else -> "Save $count transactions"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    pickDateFor?.let { row ->
        val (y, m, d) = row.date.split("-").map { it.toIntOrNull() ?: 1 }.let { Triple(it[0], it[1] - 1, it[2]) }
        TransactionDatePickerDialog(
            year = y,
            month = m,
            day = d,
            onDismiss = { pickDateFor = null },
            onPicked = { py, pm, pd ->
                val date = "$py-${(pm + 1).toString().padStart(2, '0')}-${pd.toString().padStart(2, '0')}"
                state.rows.firstOrNull { it.key == row.key }?.let { onUpdate(it.copy(date = date)) }
            }
        )
    }
    pickTimeFor?.let { row ->
        val (h, min) = row.time.split(":").map { it.toIntOrNull() ?: 0 }.let { it[0] to it.getOrElse(1) { 0 } }
        TransactionTimePickerDialog(
            hour = h,
            minute = min,
            onDismiss = { pickTimeFor = null },
            onPicked = { ph, pm ->
                val time = "${ph.toString().padStart(2, '0')}:${pm.toString().padStart(2, '0')}"
                state.rows.firstOrNull { it.key == row.key }?.let { onUpdate(it.copy(time = time)) }
            }
        )
    }
}

@Composable
private fun ErrorNote(message: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        shape = MaterialTheme.shapes.large
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium)
        )
    }
}

@Composable
private fun FailureNote(failures: List<QuickAddFailure>) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        shape = MaterialTheme.shapes.large
    ) {
        Row(Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium)) {
            Icon(
                Icons.Rounded.WarningAmber,
                null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(MaterialTheme.spacing.small))
            Text(
                text = "Nothing came from " + failures.joinToString("; ") { "${it.origin} (${it.message})" },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer
            )
        }
    }
}
