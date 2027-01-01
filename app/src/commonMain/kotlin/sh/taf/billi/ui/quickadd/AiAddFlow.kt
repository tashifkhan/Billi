package sh.taf.billi.ui.quickadd

import kotlin.math.roundToInt
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.reading.BilliReading
import sh.taf.billi.ui.reading.ReadingSubject

internal enum class AiAddPhase { WRITING, READING, REVIEWING }

internal val AiAddUiState.phase: AiAddPhase
    get() = when {
        reviewing -> AiAddPhase.REVIEWING
        busy == AiBusy.DRAFTING -> AiAddPhase.READING
        else -> AiAddPhase.WRITING
    }

/** The one thing to put in front of Billi: a photo first, then any file, the voice note, the written note. */
internal val AiAddUiState.subject: ReadingSubject?
    get() = files.firstNotNullOfOrNull { it.preview }?.let { ReadingSubject.Photo(it) }
        ?: files.firstOrNull()?.let { ReadingSubject.Page(it.name) }
        ?: voice?.let { ReadingSubject.Voice(it.bars) }
        ?: note.takeIf { it.isNotBlank() }?.let { ReadingSubject.Note(it) }

/**
 * The AI side of the add sheet: write, wait, review. What's being read stays
 * on screen from the wait into the review and shrinks to make room, while
 * the part under it changes.
 */
@Composable
internal fun AiAddFlow(
    state: AiAddUiState,
    onCancel: () -> Unit,
    /** The review's title, above the print so nothing comes between that and the draft. */
    heading: @Composable (AiAddUiState) -> Unit,
    form: @Composable (AiAddUiState) -> Unit,
    review: @Composable (AiAddUiState) -> Unit,
) {
    val phase = state.phase
    val haptics = rememberHaptics()
    var before by remember { mutableStateOf(phase) }
    LaunchedEffect(phase) {
        if (before == AiAddPhase.READING && phase == AiAddPhase.REVIEWING) haptics.confirm()
        before = phase
    }

    val tucked by animateFloatAsState(
        if (phase == AiAddPhase.REVIEWING) 1f else 0f,
        spring(dampingRatio = 0.8f, stiffness = 260f),
        label = "tuck"
    )

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (phase == AiAddPhase.REVIEWING) heading(state)
        // Saving clears the state, so the print keeps its last subject while it leaves.
        var subject by remember { mutableStateOf(state.subject) }
        if (phase != AiAddPhase.WRITING) subject = state.subject ?: subject
        AnimatedVisibility(
            visible = phase != AiAddPhase.WRITING && subject != null,
            // The draft overlaps the print's lower edge, so the two read as one thing.
            modifier = Modifier.layout { measurable, constraints ->
                val print = measurable.measure(constraints)
                // A photo is worth seeing. Small writing isn't, so only its top edge shows, in Billi's paws.
                val covered = if (subject is ReadingSubject.Photo) TUCK.roundToPx() else print.height - EDGE.roundToPx()
                layout(print.width, (print.height - covered.coerceAtLeast(0) * tucked).roundToInt().coerceAtLeast(0)) { print.place(0, 0) }
            },
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 380f), clip = false) + fadeIn(tween(120)),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 450f)) + fadeOut(tween(160))
        ) {
            subject?.let {
                BilliReading(
                    subject = it,
                    // Asking for a change sends Billi back to the page.
                    reading = state.busy == AiBusy.DRAFTING || state.busy == AiBusy.REFINING,
                    scale = if (phase == AiAddPhase.REVIEWING) 0.5f else 1f,
                    behind = (state.files.size - 1).coerceAtLeast(0)
                )
            }
        }
        AnimatedContent(
            targetState = phase,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                fadeIn(tween(260, delayMillis = 90)) togetherWith fadeOut(tween(120)) using SizeTransform(clip = false)
            },
            label = "ai add phase"
        ) { shown ->
            // The part that's leaving keeps what it last showed.
            val kept = remember { arrayOf(state) }
            if (shown == phase) kept[0] = state
            when (shown) {
                AiAddPhase.WRITING -> form(kept[0])
                AiAddPhase.READING -> AiReadingPanel(state = kept[0], onCancel = onCancel)
                AiAddPhase.REVIEWING -> review(kept[0])
            }
        }
    }
}

/** How much of a photo the draft covers. */
private val TUCK = 40.dp

/** What's left of any other print: Billi's head and a strip of paper. */
private val EDGE = 41.dp
