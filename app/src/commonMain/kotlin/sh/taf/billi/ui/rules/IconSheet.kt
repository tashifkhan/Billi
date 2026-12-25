package sh.taf.billi.ui.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.data.IconRef
import sh.taf.billi.ui.components.AdaptiveSheet
import sh.taf.billi.ui.components.BrandLogoBadge
import sh.taf.billi.ui.components.BrandLogos
import sh.taf.billi.ui.components.CategoryVisuals
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.LocalBadgeShape
import sh.taf.billi.ui.theme.spacing

/**
 * Picks an icon: a picture of the user's, a bundled logo, or a symbol. [onPick]
 * gets the reference, or the picture's bytes, or neither to go back to Billi's icon.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconSheet(
    hasIcon: Boolean,
    onPick: (IconRef?, ByteArray?) -> Unit,
    onDismiss: () -> Unit,
    viewModel: RulesViewModel = koinViewModel()
) {
    val haptics = rememberHaptics()
    var query by remember { mutableStateOf("") }
    val openPictures = rememberIconImagePicker { bytes ->
        if (bytes == null) viewModel.notAPicture() else onPick(null, bytes)
    }
    val wanted = query.trim().lowercase()
    val logos = remember(wanted) { BrandLogos.all.filter { (key, _) -> wanted in key } }
    val symbols = remember(wanted) { CategoryVisuals.iconNames.filter { wanted in it.replace('_', ' ') } }

    AdaptiveSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = MaterialTheme.spacing.medium)) {
            Text("Choose an icon", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(MaterialTheme.spacing.small))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                FilledTonalButton(onClick = {
                    haptics.click()
                    viewModel.onPickerOpening()
                    openPictures()
                }) {
                    Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(MaterialTheme.spacing.smaller))
                    Text("Use a picture")
                }
                if (hasIcon) TextButton(onClick = { haptics.click(); onPick(null, null) }) { Text("Reset") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search logos and symbols") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(vertical = MaterialTheme.spacing.small)
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(60.dp),
            modifier = Modifier.fillMaxWidth().height(420.dp),
            contentPadding = PaddingValues(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
        ) {
            if (logos.isEmpty() && symbols.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) { Text("No logo called that. Use a picture instead.") }
            }
            items(logos, key = { "logo:" + it.first }) { (key, logo) ->
                Cell(key, onClick = { haptics.confirm(); onPick(IconRef.Brand(key), null) }) { BrandLogoBadge(logo, 48.dp) }
            }
            items(symbols, key = { "symbol:$it" }) { name ->
                Cell(name.replace('_', ' '), onClick = { haptics.confirm(); onPick(IconRef.Symbol(name), null) }) {
                    Box(
                        Modifier.size(48.dp).background(MaterialTheme.colorScheme.secondaryContainer, LocalBadgeShape.current),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            CategoryVisuals.icon(name),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Cell(name: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.clickable(onClick = onClick).padding(4.dp).semantics { contentDescription = name },
        contentAlignment = Alignment.Center
    ) { content() }
}
