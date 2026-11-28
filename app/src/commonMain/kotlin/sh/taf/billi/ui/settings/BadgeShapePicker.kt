package sh.taf.billi.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.BadgeShape
import sh.taf.billi.ui.theme.spacing

/**
 * "Icon shape" heading and a scrolling row of every [BadgeShape], each drawn
 * as a sample badge. The pick applies to badges on every screen at once.
 */
@Composable
fun BadgeShapePicker(
    selectedId: String,
    onSelect: (BadgeShape) -> Unit
) {
    val haptics = rememberHaptics()
    val selected = BadgeShape.fromId(selectedId)
    val listState = rememberLazyListState()
    // Open with the current pick in view, even when it's far down the row.
    LaunchedEffect(Unit) { listState.scrollToItem((selected.ordinal - 1).coerceAtLeast(0)) }

    Text(
        text = "Icon shape",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = MaterialTheme.spacing.extraSmall,
            bottom = MaterialTheme.spacing.smaller
        )
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(MaterialTheme.spacing.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)
        ) {
            items(BadgeShape.entries, key = { it.id }) { shape ->
                ShapeTile(
                    shape = shape,
                    selected = shape == selected,
                    onClick = {
                        if (shape != selected) {
                            haptics.tick()
                            onSelect(shape)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ShapeTile(shape: BadgeShape, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val outline = shape.toShape()
    Column(
        modifier = Modifier
            .width(76.dp)
            .clip(MaterialTheme.shapes.large)
            .background(if (selected) colors.secondaryContainer else colors.surfaceContainerLow)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = shape.label
            }
            .padding(vertical = MaterialTheme.spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(if (selected) Modifier.border(2.dp, colors.primary, outline) else Modifier)
                .padding(if (selected) 4.dp else 0.dp)
                .background(if (selected) colors.primary else colors.primaryContainer, outline),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Restaurant,
                contentDescription = null,
                tint = if (selected) colors.onPrimary else colors.onPrimaryContainer,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = shape.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant
        )
    }
}
