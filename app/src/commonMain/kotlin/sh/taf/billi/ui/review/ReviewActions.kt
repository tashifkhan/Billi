package sh.taf.billi.ui.review

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import sh.taf.billi.ui.theme.spacing

/** One button under the review. [primary] is the filled one that finishes the step, one per page. */
internal class ReviewAction(
    /** One to three words: M3 never cuts a label short. */
    val label: String,
    val primary: Boolean = false,
    val enabled: Boolean = true,
    val icon: ImageVector? = null,
    val onClick: () -> Unit
)

/**
 * A Material 3 Expressive standard button group of medium buttons. A pressed
 * button gets squarer and wider while its neighbours give way. Secondary
 * actions are neutral and hug their label; the primary one is filled and takes
 * the rest of the row.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReviewActions(actions: List<ReviewAction>) {
    Box(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(MaterialTheme.spacing.medium),
        contentAlignment = Alignment.Center
    ) {
        ButtonGroup(
            // Every action fits, so nothing moves into an overflow menu.
            overflowIndicator = {},
            // Capped, so a tablet doesn't get one long flat button.
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MEDIUM_GAP)
        ) {
            actions.forEach { action ->
                customItem(
                    buttonGroupContent = {
                        val press = remember { MutableInteractionSource() }
                        MediumButton(
                            action = action,
                            interactionSource = press,
                            tight = actions.size > 2,
                            modifier = (if (action.primary) Modifier.weight(1f) else Modifier).animateWidth(press)
                        )
                    },
                    menuContent = {}
                )
            }
        }
    }
}

/** The 56dp M3 button, round at rest and squarer while pressed. [tight] trims the sides so three fit on a small phone. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MediumButton(
    action: ReviewAction,
    modifier: Modifier = Modifier,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    tight: Boolean = false
) {
    val height = ButtonDefaults.MediumContainerHeight
    Button(
        onClick = action.onClick,
        shapes = ButtonDefaults.shapesFor(height),
        modifier = modifier.heightIn(min = height),
        enabled = action.enabled,
        // Neutral instead of tonal, so the one orange button is the only thing calling.
        colors = if (action.primary) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurface
        ),
        contentPadding = if (tight) PaddingValues(horizontal = 16.dp) else ButtonDefaults.contentPaddingFor(height),
        interactionSource = interactionSource
    ) {
        // With large text the label needs the icon's room.
        if (action.icon != null && LocalDensity.current.fontScale <= 1.2f) {
            Icon(action.icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.MediumIconSize))
            Spacer(Modifier.width(ButtonDefaults.MediumIconSpacing))
        }
        Text(
            action.label,
            style = ButtonDefaults.textStyleFor(height),
            maxLines = 1,
            softWrap = false,
            // A pressed neighbour squeezes this button for a moment. The label then
            // borrows the side padding instead of losing its last letter.
            modifier = Modifier.wrapContentWidth(unbounded = true)
        )
    }
}

/** The gap M3 gives a standard group of medium buttons. */
private val MEDIUM_GAP = 8.dp
