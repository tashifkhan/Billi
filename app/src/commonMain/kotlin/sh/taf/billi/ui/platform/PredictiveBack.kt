package sh.taf.billi.ui.platform

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * How far a predictive back swipe has gone on the page that holds it. The
 * Android back handler writes it while the finger moves; [PredictiveBackPage]
 * shrinks the page to match.
 */
class BackProgress {
    /** 0 at rest, 1 at the end of the swipe. */
    var value by mutableFloatStateOf(0f)

    /** True while a finger is on the gesture, so the page tracks it without lag. */
    var dragging by mutableStateOf(false)

    /** True when the swipe started at the left edge of the screen. */
    var fromLeft by mutableStateOf(true)

    /**
     * True while the page is drawn smaller than full size, including the
     * spring back after a cancelled swipe. [PredictiveBackReveal] draws the
     * screen underneath only then.
     */
    var revealing by mutableStateOf(false)
        internal set

    fun reset() {
        dragging = false
        value = 0f
    }
}

/** The progress of the page around this point, or null outside one. */
val LocalBackProgress = staticCompositionLocalOf<BackProgress?> { null }

/**
 * A back handler that leaves the page where it is during the swipe, for a
 * back that stays on the page: leaving edit mode, clearing a selection,
 * closing a dialog. Shrinking the page there would promise a screen change
 * that never comes.
 */
@Composable
fun InPlaceBackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    CompositionLocalProvider(LocalBackProgress provides null) {
        PlatformBackHandler(enabled, onBack)
    }
}

/**
 * A page that shrinks and slides away from the swiped edge during an Android
 * predictive back gesture, as system apps do. Back handlers inside it drive
 * the animation. On the web nothing writes the progress, so it stays still.
 *
 * With [backdrop] a darker tone fills the space the page gives up. Turn it
 * off when a real screen is drawn underneath instead.
 */
@Composable
fun PredictiveBackPage(
    modifier: Modifier = Modifier,
    progress: BackProgress = remember { BackProgress() },
    backdrop: Boolean = true,
    content: @Composable () -> Unit
) {
    val animated by animateFloatAsState(
        targetValue = progress.value,
        animationSpec = if (progress.dragging) snap() else spring(),
        label = "predictive_back"
    )
    LaunchedEffect(progress) {
        snapshotFlow { animated > 0f }.collect { progress.revealing = it }
    }
    DisposableEffect(progress) {
        onDispose { progress.revealing = false }
    }
    val backdropColor = MaterialTheme.colorScheme.surfaceDim
    CompositionLocalProvider(LocalBackProgress provides progress) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (backdrop) {
                        Modifier.drawBehind { if (animated > 0f) drawRect(backdropColor) }
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    // Material's numbers: down to 90%, and up to a twentieth of
                    // the width minus 8dp toward the side the swipe came from.
                    val scale = 1f - 0.1f * animated
                    scaleX = scale
                    scaleY = scale
                    val shift = (size.width / 20f - 8.dp.toPx()).coerceAtLeast(0f) * animated
                    translationX = if (progress.fromLeft) shift else -shift
                    shape = RoundedCornerShape((28 * animated).dp)
                    clip = animated > 0f
                    // Lifts the card off whatever shows behind it.
                    shadowElevation = (12 * animated).dp.toPx()
                }
                .background(MaterialTheme.colorScheme.background)
        ) {
            content()
        }
    }
}

/**
 * [below], with [cover] drawn over it while [covering] is set. A back swipe
 * on the cover shrinks it and shows [below] behind, so the swipe previews
 * where it leads, as Android does between activities. Lifting the finger runs
 * the cover's back handler, and [below] is already in place when it goes.
 *
 * [below] is composed only while it can be seen: with nothing covering it,
 * or during a swipe. Its saveable state, like scroll, is kept in between.
 *
 * Back handlers in the cover that stay on the page should use
 * [InPlaceBackHandler], or the swipe shows [below] for nothing.
 */
@Composable
fun <T : Any> PredictiveBackReveal(
    covering: T?,
    modifier: Modifier = Modifier,
    below: @Composable () -> Unit,
    cover: @Composable (T) -> Unit
) {
    val progress = remember { BackProgress() }
    // Keeps below's saveable state, like scroll, while a cover hides it.
    val belowState = rememberSaveableStateHolder()
    Box(modifier.fillMaxSize()) {
        // The same slot either way, so a finished swipe keeps what it composed.
        if (covering == null || progress.revealing) {
            belowState.SaveableStateProvider("below", below)
        }
        if (covering != null) {
            key(covering) {
                PredictiveBackPage(progress = progress, backdrop = false) {
                    cover(covering)
                }
            }
        }
    }
}
