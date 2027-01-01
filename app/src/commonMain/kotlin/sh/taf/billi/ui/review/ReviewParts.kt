@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package sh.taf.billi.ui.review

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import sh.taf.billi.data.Account
import sh.taf.billi.ui.components.AccountVisuals
import sh.taf.billi.ui.components.CircleIconButton
import sh.taf.billi.ui.components.SettingsItemIcon
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.spacing

/**
 * Back, how far along the review is, and on the right the page's rarely needed
 * action, if it has one. The bar counts the item you're on, so it's never empty.
 */
@Composable
internal fun ReviewTopBar(step: Int, total: Int, onBack: () -> Unit, action: (@Composable () -> Unit)?) {
    val filled by animateFloatAsState(
        if (total == 0) 0f else step.toFloat() / total, MaterialTheme.motionScheme.slowSpatialSpec(), label = "review_progress"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large)
    ) {
        CircleIconButton(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", onClick = onBack)
        // Gone once the last item is, when there's nothing left to count.
        if (step <= total && total > 0) {
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)
            ) {
                Text("$step of $total", style = MaterialTheme.typography.labelLarge)
                LinearWavyProgressIndicator(
                    progress = { filled.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    // Waves from the first item to the last.
                    amplitude = { 1f }
                )
            }
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { action?.invoke() }
        }
    }
}

/** The page's question. */
@Composable
internal fun ReviewHeadline(title: String, supporting: String? = null, centered: Boolean = false) {
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.extraSmall)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.semantics { heading() }
        )
        if (supporting != null) {
            Text(
                supporting,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = if (centered) TextAlign.Center else TextAlign.Start
            )
        }
    }
}

/** Something to notice before answering. */
@Composable
internal fun ReviewNote(text: String) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(MaterialTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/**
 * Every account as one joined list. The picked row gets an outline and rounds
 * off, the same change of shape M3 gives a selected button.
 */
@Composable
internal fun AccountChoice(accounts: List<Account>, pickedId: Int?, onPick: (Int) -> Unit) {
    if (accounts.isEmpty()) {
        ReviewNote("Add your bank account from the Accounts tab first.")
        return
    }
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(JOIN_GAP)) {
        accounts.forEachIndexed { index, account ->
            AccountRow(account, account.id == pickedId, index == 0, index == accounts.lastIndex) { onPick(account.id) }
        }
    }
}

@Composable
private fun AccountRow(account: Account, picked: Boolean, first: Boolean, last: Boolean, onPick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberHaptics()
    val container by animateColorAsState(
        if (picked) colors.surfaceContainerHighest else colors.surfaceContainerLow, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "account"
    )
    val outline by animateColorAsState(
        if (picked) colors.primary else colors.primary.copy(alpha = 0f), MaterialTheme.motionScheme.defaultEffectsSpec(), label = "outline"
    )
    val top = corner(picked || first)
    val bottom = corner(picked || last)
    Surface(
        shape = RoundedCornerShape(top, top, bottom, bottom),
        color = container,
        contentColor = colors.onSurface,
        border = BorderStroke(2.dp, outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier
                .selectable(selected = picked, role = Role.RadioButton) { haptics.tick(); onPick() }
                .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SettingsItemIcon(
                AccountVisuals.icon(account.type, account.icon),
                if (picked) colors.primary else colors.surfaceContainerHighest,
                if (picked) colors.onPrimary else colors.onSurfaceVariant
            )
            Spacer(Modifier.width(MaterialTheme.spacing.medium))
            Column(Modifier.weight(1f)) {
                Text(account.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(account.type, account.accountLast4?.let { "••$it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            }
            RadioButton(selected = picked, onClick = null)
        }
    }
}

@Composable
private fun corner(round: Boolean): Dp {
    // A bouncy spring may dip below zero, which a corner can't be.
    val size by animateDpAsState(if (round) 28.dp else INNER, MaterialTheme.motionScheme.fastSpatialSpec(), label = "corner")
    return size.coerceAtLeast(0.dp)
}

/** Small corners and a hairline gap where the rows of a joined list meet. */
private val INNER = 8.dp
private val JOIN_GAP = 2.dp
