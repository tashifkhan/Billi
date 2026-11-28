package sh.taf.billi.ui.debts.split

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import sh.taf.billi.export.SplitReceipt
import sh.taf.billi.ui.haptics.rememberHaptics

/**
 * Opens the system share sheet with [SplitReceipt]: a PDF receipt and the
 * same thing as text on Android, the text alone on the web.
 */
@Composable
internal expect fun rememberReceiptSharer(): (SplitReceipt) -> Unit

/** "Share receipt" under a split's Save button. [receipt] is built when tapped. */
@Composable
internal fun ShareReceiptButton(enabled: Boolean, receipt: () -> SplitReceipt) {
    val share = rememberReceiptSharer()
    val haptics = rememberHaptics()
    FilledTonalButton(
        onClick = {
            haptics.click()
            share(receipt())
        },
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        shape = MaterialTheme.shapes.extraLarge
    ) {
        Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Share receipt", fontWeight = FontWeight.SemiBold)
    }
}
