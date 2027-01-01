package sh.taf.billi.ui.review

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.data.Transaction
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.platform.formatDate
import sh.taf.billi.review.MessageGuess
import sh.taf.billi.review.knownMerchant
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.components.CategoryPicker
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoneyAmount
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.theme.spacing
import sh.taf.billi.ui.transaction.TransactionTypeChoice

/** A message Billi couldn't read. Dismiss it, or open the form and save it as a payment. */
@Composable
internal fun MessageCard(
    sms: UnrecognizedSms,
    accounts: List<Account>,
    categories: List<Category>,
    currency: String,
    /** How many more are waiting after this one. */
    behind: Int,
    messagesLeft: Int,
    suggestAccount: suspend () -> Int?,
    alreadySaved: suspend (amount: Double, type: String) -> Transaction?,
    onAdd: (amount: Double, type: String, name: String, categoryId: Int?, accountId: Int) -> Unit,
    onSkip: (amount: Double?, type: String) -> Unit,
    onDismiss: () -> Unit,
    onDismissAll: () -> Unit
) {
    val haptics = rememberHaptics()
    var adding by rememberSaveable(sms.id) { mutableStateOf(false) }
    var amountText by rememberSaveable(sms.id) { mutableStateOf(MessageGuess.amount(sms.body).orEmpty()) }
    var type by rememberSaveable(sms.id) { mutableStateOf(MessageGuess.type(sms.body)) }
    var name by rememberSaveable(sms.id) { mutableStateOf("") }
    var categoryId by rememberSaveable(sms.id) { mutableStateOf<Int?>(null) }
    var accountId by rememberSaveable(sms.id) { mutableStateOf<Int?>(null) }
    var twin by remember(sms.id) { mutableStateOf<Transaction?>(null) }
    // A tap on a button may not count twice while the next item slides in.
    var sent by remember(sms.id) { mutableStateOf(false) }
    val amount = amountText.toDoubleOrNull()?.takeIf { it > 0 }
    val account = accounts.firstOrNull { it.id == accountId }

    LaunchedEffect(sms.id) { suggestAccount()?.let { if (accountId == null) accountId = it } }
    LaunchedEffect(sms.id, amount, type) { twin = amount?.let { alreadySaved(it, type) } }
    PlatformBackHandler(enabled = adding) { adding = false }

    ReviewPage(
        fill = !adding,
        actions = if (adding) listOf(
            ReviewAction("Back") { haptics.click(); adding = false },
            ReviewAction(
                label = "Save",
                primary = true,
                enabled = !sent && amount != null && account != null && name.isNotBlank(),
                icon = Icons.Rounded.Check
            ) {
                if (amount != null && account != null) {
                    sent = true
                    haptics.confirm()
                    onAdd(amount, type, name.trim(), categoryId, account.id)
                }
            }
        ) else listOf(
            ReviewAction("Skip") { haptics.click(); onSkip(amount, type) },
            ReviewAction("Dismiss", enabled = !sent) { sent = true; haptics.click(); onDismiss() },
            ReviewAction("Add", primary = true, enabled = !sent, icon = Icons.Rounded.Add) { haptics.click(); adding = true }
        )
    ) {
        val note: @Composable () -> Unit = {
            twin?.let {
                ReviewNote(
                    "You already have ${formatMoneyAmount(currency, it.amount)} " +
                        (it.knownMerchant?.let { who -> (if (it.type == "income") "from " else "to ") + who + ", " } ?: "on ") +
                        "${dayLabel(it.transactionDate.take(10))}. If that's this payment, dismiss the message."
                )
            }
        }
        if (!adding) {
            val paper = paperColors()
            // Receipt and question sit together in the middle, whatever the screen's height.
            Spacer(Modifier.weight(1f))
            Receipt(BilliMood.Curious, Modifier.align(Alignment.CenterHorizontally), behind) {
                ReceiptLine(
                    sms.senderName?.takeIf { it.isNotBlank() } ?: sms.sender,
                    dayLabel(formatDate(sms.timestamp, "yyyy-MM-dd", machine = true)) + ", " + formatDate(sms.timestamp, "h:mm a"),
                    title = true
                )
                Text(
                    highlighted(sms.body, MessageGuess.amountRange(sms.body), paper.accent),
                    // A long message stays at reading size.
                    style = if (sms.body.length <= 140) MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium)
                    else MaterialTheme.typography.bodyLarge
                )
                if (amount != null) {
                    TearLine()
                    ReceiptLine(if (type == "income") "Money in?" else "Money out?", formatMoneyAmount(currency, amount), strong = true)
                }
            }
            Spacer(Modifier.height(MaterialTheme.spacing.smaller))
            ReviewHeadline("Is this a payment?", if (amount != null && twin == null) "Skip keeps it in your list under Other."
                else "Billi couldn't read it, so nothing is saved yet.", centered = true)
            note()
            if (messagesLeft > 1) {
                TextButton(onClick = onDismissAll, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Dismiss all $messagesLeft messages")
                }
            }
            Spacer(Modifier.weight(1f))
        } else {
            ReviewHeadline("Add the payment")
            Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Text(
                    highlighted(sms.body, MessageGuess.amountRange(sms.body), MaterialTheme.colorScheme.primary),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(MaterialTheme.spacing.medium)
                )
            }
            note()
            TransactionTypeChoice(type) {
                if (type != it) categoryId = null
                type = it
            }
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                label = { Text("Amount") },
                prefix = { Text(currency) },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth()
            )
            NameField(name) { name = it }
            CategoryPicker(
                categories = categories.filter { it.type == type },
                selectedId = categoryId,
                onSelect = { categoryId = it },
                type = type,
                placeholder = "Pick one, or let the name decide"
            )
            Question(if (type == "income") "Which account got this?" else "Which account paid?")
            AccountChoice(accounts, accountId) { accountId = it }
        }
    }
}
