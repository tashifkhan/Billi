package sh.taf.billi.ui.review

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import sh.taf.billi.data.UnrecognizedSms
import sh.taf.billi.review.ReviewItem
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import sh.taf.billi.ui.components.CircleIconButton
import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.theme.spacing
import sh.taf.billi.ui.transaction.DeleteTransactionDialog

/**
 * One item at a time: a payment missing its account, name or category, or a
 * message Billi couldn't read. Skipped ones stay on Home's count and come back
 * the next time this opens.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReviewScreen(onBack: () -> Unit, viewModel: ReviewViewModel = koinViewModel()) {
    val loaded by viewModel.items.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val currency by viewModel.currency.collectAsState()
    var skipped by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var deleting by remember { mutableStateOf<ReviewItem.Payment?>(null) }
    var dismissing by remember { mutableStateOf<List<UnrecognizedSms>?>(null) }
    val items = loaded.orEmpty()
    val waiting = items.filter { it.key !in skipped }
    // Everything this visit has shown, so the bar at the top knows how far along it is.
    var seen by rememberSaveable { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(items) { seen = (seen + items.map { it.key }).distinct() }
    val total = seen.size.coerceAtLeast(waiting.size)
    // What happened this visit, for the receipt at the end. The rest follows from what left the queue.
    var deleted by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var added by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val skip: (ReviewItem) -> Unit = { skipped = skipped + it.key }

    val slide = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    PlatformBackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        ReviewTopBar(
            step = total - waiting.size + 1,
            total = total,
            onBack = onBack,
            action = when (val item = waiting.firstOrNull()) {
                is ReviewItem.Payment -> {
                    { CircleIconButton(Icons.Rounded.DeleteOutline, "Not a payment, delete it") { deleting = item } }
                }
                else -> null
            }
        )
        if (loaded == null) return@Column
        AnimatedContent(
            targetState = waiting.firstOrNull(),
            contentKey = { it?.key },
            transitionSpec = {
                (slideInHorizontally(slide) { it / 3 } + fadeIn(fade)) togetherWith (slideOutHorizontally(slide) { -it / 3 } + fadeOut(fade))
            },
            label = "review_item",
            modifier = Modifier.weight(1f)
        ) { item ->
            when (item) {
                null -> {
                    val gone = seen - items.map { it.key }.toSet()
                    Finished(
                        sorted = gone.count { it.startsWith(ReviewItem.PAYMENT) && it !in deleted },
                        added = gone.count { it in added },
                        dismissed = gone.count { it.startsWith(ReviewItem.MESSAGE) && it !in added && it !in deleted },
                        deleted = gone.count { it in deleted },
                        left = items.size,
                        onBack = onBack
                    )
                }
                is ReviewItem.Payment -> PaymentCard(
                    item = item,
                    accounts = accounts,
                    categories = categories,
                    currency = currency,
                    suggestAccount = { viewModel.suggestedAccount(item) },
                    onSave = {
                        // Was a skipped message, so it counts as one of those.
                        if (item.key.startsWith(ReviewItem.MESSAGE)) added = added + item.key
                        viewModel.settle(item, it)
                    },
                    behind = waiting.size - 1,
                    onSkip = { skip(item) }
                )
                is ReviewItem.Message -> MessageCard(
                    sms = item.sms,
                    accounts = accounts,
                    categories = categories,
                    currency = currency,
                    behind = waiting.size - 1,
                    messagesLeft = waiting.count { it is ReviewItem.Message },
                    suggestAccount = { viewModel.suggestedAccount(item) },
                    alreadySaved = { amount, type -> viewModel.alreadySaved(item.sms, amount, type) },
                    onAdd = { amount, type, name, category, account ->
                        added = added + item.key
                        viewModel.addPayment(item.sms, amount, type, name, category, account)
                    },
                    onSkip = { amount, type -> skip(item); viewModel.keepAsOther(item.sms, amount, type) },
                    onDismiss = { viewModel.dismiss(listOf(item.sms)) },
                    onDismissAll = { dismissing = waiting.filterIsInstance<ReviewItem.Message>().map { it.sms } }
                )
            }
        }
    }

    deleting?.let { item ->
        DeleteTransactionDialog(
            isManual = false,
            onConfirm = { deleted = deleted + item.key; viewModel.delete(item); deleting = null },
            onDismiss = { deleting = null }
        )
    }
    dismissing?.let { messages ->
        AlertDialog(
            onDismissRequest = { dismissing = null },
            title = { Text("Dismiss ${messages.size} messages?") },
            text = { Text("Billi won't ask about them again. Nothing is added to your payments.") },
            confirmButton = {
                TextButton(onClick = { viewModel.dismiss(messages); dismissing = null }) { Text("Dismiss") }
            },
            dismissButton = { TextButton(onClick = { dismissing = null }) { Text("Cancel") } }
        )
    }
}

/** The last receipt: what you got through. */
@Composable
private fun Finished(sorted: Int, added: Int, dismissed: Int, deleted: Int, left: Int, onBack: () -> Unit) {
    val lines = listOf(
        "Payments sorted" to sorted, "Added from messages" to added, "Messages dismissed" to dismissed,
        "Payments deleted" to deleted, "Left for later" to left
    ).filter { it.second > 0 }
    val through = sorted + added + dismissed + deleted
    val mood = if (left == 0) BilliMood.Happy else BilliMood.Sleepy
    ReviewPage(actions = listOf(ReviewAction("Done", primary = true, onClick = onBack)), fill = true) {
        Spacer(Modifier.weight(1f))
        // Everything skipped, or nothing was waiting: no receipt for that.
        if (through == 0) {
            BilliMascot(mood, Modifier.align(Alignment.CenterHorizontally), size = 136.dp)
        } else {
            Receipt(mood, Modifier.align(Alignment.CenterHorizontally), billi = 136.dp) {
                Column {
                    Text(
                        through.toString(),
                        style = MaterialTheme.typography.displayLarge,
                        fontWeight = FontWeight.Bold,
                        color = paperColors().accent
                    )
                    Text("sorted out just now", style = MaterialTheme.typography.titleLarge)
                }
                TearLine()
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small)) {
                    lines.forEach { (label, count) -> ReceiptLine(label, count.toString()) }
                }
            }
        }
        Spacer(Modifier.height(MaterialTheme.spacing.smaller))
        ReviewHeadline(
            if (left == 0) "All done" else "$left left for later",
            if (left == 0) "Nothing is waiting for you." else "Still counted on Home until you sort ${if (left == 1) "it" else "them"} out.",
            centered = true
        )
        Spacer(Modifier.weight(1f))
    }
}

/**
 * Scrolling content with the buttons fixed below it. With [fill], the content
 * is at least as tall as the page, so a child with a weight takes the free space.
 */
@Composable
internal fun ReviewPage(actions: List<ReviewAction>, fill: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().imePadding()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val page = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .then(if (fill) Modifier.heightIn(min = page).height(IntrinsicSize.Min) else Modifier)
                    .padding(horizontal = MaterialTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
                content = content
            )
        }
        ReviewActions(actions)
    }
}
