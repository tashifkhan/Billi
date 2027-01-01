package sh.taf.billi.ui.review

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.platform.formatDate
import sh.taf.billi.platform.parseDate
import sh.taf.billi.review.MessageGuess
import sh.taf.billi.review.ReviewItem
import sh.taf.billi.review.ReviewQueue
import sh.taf.billi.review.knownMerchant
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.components.CategoryPicker
import sh.taf.billi.ui.components.MerchantIcon
import sh.taf.billi.ui.components.SheetToggleCard
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoneyAmount
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.theme.LocalBadgeShape
import sh.taf.billi.ui.theme.spacing

/** A saved payment. Asks only for the parts Billi couldn't tell: name, category, account. */
@Composable
internal fun PaymentCard(
    item: ReviewItem.Payment,
    accounts: List<Account>,
    categories: List<Category>,
    currency: String,
    suggestAccount: suspend () -> Int?,
    onSave: (ReviewQueue.PaymentAnswer) -> Unit,
    /** How many more are waiting after this one. */
    behind: Int,
    onSkip: () -> Unit
) {
    val haptics = rememberHaptics()
    val tx = item.transaction
    val awaiting = item.awaiting
    val from = awaiting?.let { a -> a.last4?.let { "${a.appName} ••$it" } ?: a.appName }
        ?: accounts.firstOrNull { it.id == tx.accountId }?.name
        ?: tx.bankName.orEmpty()
    var name by rememberSaveable(tx.id) { mutableStateOf("") }
    var categoryId by rememberSaveable(tx.id) { mutableStateOf<Int?>(null) }
    var alwaysCategory by rememberSaveable(tx.id) { mutableStateOf(false) }
    var accountId by rememberSaveable(tx.id) { mutableStateOf<Int?>(null) }
    var alwaysAccount by rememberSaveable(tx.id) { mutableStateOf(false) }
    // A tap on the button may not count twice while the next item slides in.
    var sent by remember(tx.id) { mutableStateOf(false) }
    if (awaiting != null) {
        LaunchedEffect(tx.id) { suggestAccount()?.let { if (accountId == null) accountId = it } }
    }
    val account = accounts.firstOrNull { it.id == accountId }
    val category = categories.firstOrNull { it.id == categoryId }
    val income = tx.type == "income"
    val nameQuestion = if (income) "Who was it from?" else "Who did you pay?"
    val categoryQuestion = "What was it for?"
    val questions = listOfNotNull(
        awaiting?.question, nameQuestion.takeIf { item.needsName }, categoryQuestion.takeIf { item.needsCategory }
    )
    val at = parseDate(tx.transactionDate.take(19), "yyyy-MM-dd'T'HH:mm:ss")
    val merchant = name.trim().ifEmpty { tx.knownMerchant }

    ReviewPage(
        actions = listOf(
            ReviewAction("Skip") { haptics.click(); onSkip() },
            ReviewAction(
                label = when {
                    awaiting != null && account == null -> "Pick an account"
                    awaiting != null || name.isNotBlank() || category != null -> "Save"
                    else -> "Keep as is"
                },
                primary = true,
                enabled = !sent && (awaiting == null || account != null),
                icon = Icons.Rounded.Check.takeIf { awaiting == null || account != null }
            ) {
                sent = true
                haptics.confirm()
                onSave(
                    ReviewQueue.PaymentAnswer(
                        name = name.takeIf { it.isNotBlank() },
                        categoryId = categoryId,
                        accountId = account?.id,
                        alwaysAccount = alwaysAccount,
                        alwaysCategory = alwaysCategory
                    )
                )
            }
        )
    ) {
        val paper = paperColors()
        Receipt(BilliMood.Curious, behind = behind, billi = 92.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium)) {
                // The shop's logo, or the app's when Billi has none for the shop.
                MerchantIcon(listOfNotNull(tx.knownMerchant, awaiting?.appName), 48.dp) {
                    Initial(tx.knownMerchant ?: "?", paper.accent)
                }
                Column {
                    Text(if (income) "Received from" else "Paid to", style = MaterialTheme.typography.bodyMedium, color = paper.faded)
                    Text(tx.knownMerchant ?: "Someone", style = MaterialTheme.typography.titleLarge)
                }
            }
            Text(
                formatMoneyAmount(currency, tx.amount),
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = 45.sp)
            )
            TearLine()
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller)) {
                ReceiptLine(if (awaiting == null) "Account" else if (tx.source == "sms") "SMS from" else "Paid with", from)
                ReceiptLine(
                    "When",
                    dayLabel(tx.transactionDate.take(10)) + ", " + (at?.let { formatDate(it, "h:mm a") } ?: tx.transactionDate.drop(11).take(5))
                )
            }
            // The message is the best hint for what the payment was.
            val message = tx.smsBody?.takeIf { it.isNotBlank() && (item.needsName || item.needsCategory) }
            if (message != null) {
                TearLine()
                Text(
                    highlighted(message, MessageGuess.amountRange(message), paper.accent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = paper.faded
                )
            }
        }
        // One gap is the headline. Several get their own titles further down.
        ReviewHeadline(questions.singleOrNull() ?: "Fill in the gaps")
        if (awaiting != null) {
            if (questions.size > 1) Question(awaiting.question)
            AccountChoice(accounts, accountId) { accountId = it }
            // Only apps have a lasting link to an account. An SMS sender Billi can't read doesn't.
            if (tx.source != "sms") {
                SheetToggleCard(
                    icon = Icons.Rounded.Link,
                    title = "Always use for $from",
                    subtitle = "Stops asking, and moves its other waiting payments too",
                    checked = alwaysAccount,
                    onCheckedChange = { alwaysAccount = it }
                )
            }
        }
        if (item.needsName) {
            if (questions.size > 1) Question(nameQuestion)
            NameField(name) { name = it }
        }
        if (item.needsCategory) {
            if (questions.size > 1) Question(categoryQuestion)
            CategoryPicker(
                categories = categories.filter { it.type == tx.type },
                selectedId = categoryId ?: tx.categoryId,
                onSelect = { categoryId = it },
                type = tx.type
            )
            if (category != null && category.id != tx.categoryId && merchant != null) {
                SheetToggleCard(
                    icon = Icons.Rounded.Bookmark,
                    title = "Always put “$merchant” in ${category.name}",
                    subtitle = "New payments with this name. Asks before changing past ones",
                    checked = alwaysCategory,
                    onCheckedChange = { alwaysCategory = it }
                )
            }
        }
    }
}

/** A payee with no logo, by initial. It may be a person or a shop, so no icon for either. */
@Composable
private fun Initial(name: String, accent: Color) =
    Box(Modifier.size(48.dp).background(accent.copy(alpha = 0.14f), LocalBadgeShape.current), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = accent)
    }

@Composable
internal fun Question(text: String) =
    Text(text, style = MaterialTheme.typography.titleLarge)

@Composable
internal fun NameField(name: String, onChange: (String) -> Unit) = OutlinedTextField(
    value = name,
    onValueChange = onChange,
    label = { Text("Name") },
    placeholder = { Text("Shop or person") },
    singleLine = true,
    shape = MaterialTheme.shapes.extraLarge,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
    modifier = Modifier.fillMaxWidth()
)
