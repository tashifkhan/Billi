package sh.taf.billi.ui.statement

import sh.taf.billi.ui.components.BilliMascot
import androidx.compose.ui.unit.dp
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.components.riseIn
import sh.taf.billi.ui.reading.CountUpText
import sh.taf.billi.ui.reading.RevealTitle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import sh.taf.billi.ui.theme.spacing

@Composable
internal fun StatementSuccessContent(
    imported: Int,
    duplicates: Int,
    skipped: Int,
    onDone: () -> Unit,
    onImportAnother: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.spacing.medium),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BilliMascot(mood = BilliMood.Celebrating, size = 64.dp, animate = true)
                Column {
                    RevealTitle(
                        text = "Import complete",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        delayMillis = 200
                    )
                    Spacer(Modifier.height(MaterialTheme.spacing.smaller))
                    Text(
                        "Transactions are in your ledger and account balances were updated.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        StatLine(label = "Imported", value = imported, index = 0)
        StatLine(label = "Duplicates skipped", value = duplicates, index = 1)
        StatLine(label = "Unselected skipped", value = skipped, index = 2)

        Spacer(Modifier.height(MaterialTheme.spacing.smaller))
        Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) {
            Text("Done")
        }
        OutlinedButton(onClick = onImportAnother, modifier = Modifier.fillMaxWidth()) {
            Text("Import another")
        }
    }
}

@Composable
internal fun StatementErrorContent(
    message: String,
    showAiSettings: Boolean,
    onRetry: () -> Unit,
    onOpenAiSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(MaterialTheme.spacing.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)
    ) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MaterialTheme.spacing.medium),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                verticalAlignment = Alignment.Top
            ) {
                BilliMascot(mood = BilliMood.Oops, size = 64.dp, animate = true)
                Column {
                    Text(
                        "Could not import",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(Modifier.height(MaterialTheme.spacing.extraSmall))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
            Text("Try again")
        }
        if (showAiSettings) {
            OutlinedButton(onClick = onOpenAiSettings, modifier = Modifier.fillMaxWidth()) {
                Text("AI settings")
            }
        }
    }
}

@Composable
private fun StatLine(label: String, value: Int, index: Int) {
    Row(
        modifier = Modifier
            .riseIn(delayMillis = 350 + 90 * index)
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.extraSmall),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        CountUpText(value, style = MaterialTheme.typography.bodyMedium, delayMillis = 350 + 90 * index)
    }
}
