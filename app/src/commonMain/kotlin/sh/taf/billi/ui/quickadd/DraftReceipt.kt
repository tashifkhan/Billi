package sh.taf.billi.ui.quickadd

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import sh.taf.billi.data.Account
import sh.taf.billi.data.Category
import sh.taf.billi.ui.components.AccountPicker
import sh.taf.billi.ui.components.AccountVisuals
import sh.taf.billi.ui.components.CategoryBadge
import sh.taf.billi.ui.components.CategoryPicker
import sh.taf.billi.ui.components.GroupPosition
import sh.taf.billi.ui.components.groupShape
import sh.taf.billi.ui.components.markdown.MarkdownField
import sh.taf.billi.ui.format.dayLabel
import sh.taf.billi.ui.format.formatMoney
import sh.taf.billi.ui.haptics.rememberHaptics
import sh.taf.billi.ui.platform.handCursor
import sh.taf.billi.ui.review.PaperColors
import sh.taf.billi.ui.review.paperColors
import sh.taf.billi.ui.theme.IncomeGreen
import sh.taf.billi.ui.theme.LocalBadgeShape

/**
 * One AI draft. Folded it's a row in the list. Open it's a short paper
 * receipt with what matters, who and how much, both typed over where they
 * stand, and under it the choices as rows, the way the review page does it.
 * An [only] draft is always open and has nothing to tick.
 */
@Composable
internal fun DraftReceipt(
    row: AiDraftRow,
    position: GroupPosition,
    expanded: Boolean,
    only: Boolean,
    enabled: Boolean,
    categories: List<Category>,
    accounts: List<Account>,
    currency: String,
    onExpand: () -> Unit,
    onUpdate: (AiDraftRow) -> Unit,
    onRemove: () -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    modifier: Modifier = Modifier
) {
    val category = categories.firstOrNull { it.id == row.categoryId }
    val tick: (@Composable () -> Unit)? = if (!only || (!row.selected && row.duplicateNote == null)) {
        { IncludeTick(row, enabled, onUpdate) }
    } else {
        null
    }
    Column(modifier.fillMaxWidth().animateContentSize()) {
        if (!expanded) {
            DraftRow(row, category, position, currency, enabled, onExpand, tick)
            return@Column
        }
        // Room above, except for the first, which sits right on Billi's paper.
        if (position == GroupPosition.Middle || position == GroupPosition.Bottom) Spacer(Modifier.height(10.dp))
        Paper(row, category, categories, currency, enabled, onUpdate, tick)
        Spacer(Modifier.height(14.dp))
        row.duplicateNote?.let {
            DuplicateNote(it, row, enabled, onUpdate)
            Spacer(Modifier.height(10.dp))
        }
        Choices(row, categories, accounts, enabled, onUpdate, onPickDate, onPickTime)
        if (!only) Footer(row, enabled, onRemove, onExpand)
    }
}

/** Folded: a row like the ones on Home, with a tick. */
@Composable
private fun DraftRow(
    row: AiDraftRow,
    category: Category?,
    position: GroupPosition,
    currency: String,
    enabled: Boolean,
    onExpand: () -> Unit,
    tick: (@Composable () -> Unit)?
) {
    val income = row.type == "income"
    val shown = if (row.selected) 1f else 0.55f
    Surface(
        onClick = onExpand,
        enabled = enabled,
        shape = groupShape(position),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().handCursor()
    ) {
        Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            CategoryBadge(
                category?.icon, category?.name ?: row.title, category?.color,
                Modifier.graphicsLayer { alpha = shown }, size = 44.dp, merchant = row.title.ifBlank { null }
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).graphicsLayer { alpha = shown }) {
                Text(
                    row.title.ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (row.duplicateNote != null) "May be a duplicate" else listOfNotNull(dayLabel(row.date), category?.name).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                row.amount?.let { (if (income) "+" else "") + formatMoney(currency, it) } ?: "No amount",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = when {
                    row.amount == null -> MaterialTheme.colorScheme.error
                    income -> IncomeGreen
                    else -> Color.Unspecified
                },
                modifier = Modifier.graphicsLayer { alpha = shown }
            )
            tick?.invoke()
        }
    }
}

/** The receipt: who, how much, and which way the money went. */
@Composable
private fun Paper(
    row: AiDraftRow,
    category: Category?,
    categories: List<Category>,
    currency: String,
    enabled: Boolean,
    onUpdate: (AiDraftRow) -> Unit,
    tick: (@Composable () -> Unit)?
) {
    val paper = paperColors()
    val lift by animateFloatAsState(if (row.selected) 1f else 0.3f, label = "draft lift")
    CompositionLocalProvider(LocalContentColor provides paper.ink) {
        Column(
            Modifier
                .fillMaxWidth()
                .paperEdge(paper) { lift }
                .background(paper.paper, PAPER_SHAPE)
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(category?.icon, category?.name ?: row.title, category?.color, size = 48.dp, merchant = row.title.ifBlank { null })
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (row.type == "income") "Received from" else "Paid to",
                        style = MaterialTheme.typography.bodyMedium,
                        color = paper.faded
                    )
                    NameField(row, enabled, paper, onUpdate)
                }
                tick?.invoke()
            }
            // A long amount, or large text, needs the whole line.
            val wide = row.amountText.length * LocalDensity.current.fontScale > 8f
            if (wide) AmountField(row, currency, enabled, paper, onUpdate)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!wide) Box(Modifier.weight(1f)) { AmountField(row, currency, enabled, paper, onUpdate) }
                TypeSwitch(row, category, categories, enabled, paper, onUpdate)
            }
            if (row.amount == null) {
                Text("Billi couldn't find an amount. Type it in.", style = MaterialTheme.typography.bodyMedium, color = MISSING)
            }
        }
    }
}

@Composable
private fun NameField(row: AiDraftRow, enabled: Boolean, paper: PaperColors, onUpdate: (AiDraftRow) -> Unit) {
    val style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, color = paper.ink)
    Row(verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(
            value = row.title,
            onValueChange = { onUpdate(row.copy(title = it)) },
            enabled = enabled,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(paper.accent),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
            modifier = Modifier
                .weight(1f, fill = false)
                // As wide as the name, so the pencil follows it. Empty, it makes room for the hint.
                .then(if (row.title.isEmpty()) Modifier else Modifier.width(IntrinsicSize.Min))
                .semantics { contentDescription = "Title" },
            decorationBox = { inner ->
                if (row.title.isEmpty()) Text("Shop or person", style = style, color = paper.line, maxLines = 1, softWrap = false)
                inner()
            }
        )
        Icon(
            Icons.Rounded.Edit,
            contentDescription = null,
            tint = paper.faded,
            modifier = Modifier.padding(start = 8.dp).size(16.dp)
        )
    }
}

@Composable
private fun AmountField(row: AiDraftRow, currency: String, enabled: Boolean, paper: PaperColors, onUpdate: (AiDraftRow) -> Unit) {
    val income = row.type == "income"
    // Steps down for long amounts so the whole number stays in view.
    val size = when {
        row.amountText.length <= 6 -> 44.sp
        row.amountText.length <= 8 -> 34.sp
        else -> 26.sp
    }
    val style = MaterialTheme.typography.displayMedium.copy(
        fontSize = size,
        fontWeight = FontWeight.Bold,
        color = if (income) IncomeGreen else paper.ink
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text((if (income) "+" else "") + currency, style = style)
        BasicTextField(
            value = row.amountText,
            onValueChange = { text ->
                if (text.isEmpty() || text.matches(AMOUNT)) onUpdate(row.copy(amountText = text))
            },
            enabled = enabled,
            singleLine = true,
            textStyle = style,
            cursorBrush = SolidColor(paper.accent),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Amount" },
            decorationBox = { inner ->
                if (row.amountText.isEmpty()) Text("0", style = style, color = paper.line)
                inner()
            }
        )
    }
}

/** Expense or income. There are only two, so a tap flips it. */
@Composable
private fun TypeSwitch(
    row: AiDraftRow,
    category: Category?,
    categories: List<Category>,
    enabled: Boolean,
    paper: PaperColors,
    onUpdate: (AiDraftRow) -> Unit
) {
    val haptics = rememberHaptics()
    val income = row.type == "income"
    val tone = if (income) IncomeGreen else paper.accent
    Row(
        Modifier
            .clip(CircleShape)
            .background(tone.copy(alpha = 0.12f))
            .clickable(enabled, if (income) "Change to expense" else "Change to income", Role.Button) {
                haptics.tick()
                val type = if (income) "expense" else "income"
                // The same category on the other side if there is one, else that side's first.
                val next = categories.firstOrNull { it.type == type && it.name.equals(category?.name, ignoreCase = true) }
                    ?: categories.firstOrNull { it.type == type }
                onUpdate(row.copy(type = type, categoryId = next?.id))
            }
            .handCursor()
            .heightIn(min = 40.dp)
            .padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (income) "Income" else "Expense", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tone)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = tone, modifier = Modifier.size(18.dp))
    }
}

/** Something like it is already saved, so it starts left out and this brings it back in. */
@Composable
private fun DuplicateNote(note: String, row: AiDraftRow, enabled: Boolean, onUpdate: (AiDraftRow) -> Unit) {
    val haptics = rememberHaptics()
    val on = MaterialTheme.colorScheme.onPrimaryContainer
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = on, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (row.selected) "Adding it anyway" else "You may already have this",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = on
                )
                Text(note, style = MaterialTheme.typography.bodyMedium, color = on.copy(alpha = 0.8f))
            }
            TextButton(
                enabled = enabled,
                onClick = {
                    haptics.toggle(!row.selected)
                    onUpdate(row.copy(selected = !row.selected))
                },
                colors = ButtonDefaults.textButtonColors(contentColor = on),
                modifier = Modifier.handCursor()
            ) { Text(if (row.selected) "Leave out" else "Add anyway", fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Choices(
    row: AiDraftRow,
    categories: List<Category>,
    accounts: List<Account>,
    enabled: Boolean,
    onUpdate: (AiDraftRow) -> Unit,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit
) {
    val haptics = rememberHaptics()
    var writing by rememberSaveable(row.key) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        CategoryPicker(
            categories = categories.filter { it.type == row.type },
            selectedId = row.categoryId,
            onSelect = { onUpdate(row.copy(categoryId = it)) },
            type = row.type
        ) { selected, open ->
            Choice("Category", selected?.name, groupShape(GroupPosition.Top), enabled, open) {
                CategoryBadge(selected?.icon, selected?.name.orEmpty(), selected?.color, size = 40.dp)
            }
        }
        AccountPicker(accounts, row.accountId, onSelect = { onUpdate(row.copy(accountId = it)) }, emptyText = "Add an account in Accounts first") { selected, open ->
            Choice("Account", selected?.name, groupShape(GroupPosition.Middle), enabled, open) {
                IconBadge(
                    AccountVisuals.icon(selected?.type.orEmpty(), selected?.icon.orEmpty()),
                    selected?.let { AccountVisuals.color(it.color) } ?: MaterialTheme.colorScheme.secondaryContainer
                )
            }
        }
        val tone = MaterialTheme.colorScheme.tertiaryContainer
        val inner = groupShape(GroupPosition.Middle)
        val roomy = LocalDensity.current.fontScale > 1.25f
        val date: @Composable (Modifier) -> Unit = { part ->
            Choice("Date", shortDay(row.date), inner, enabled, { haptics.click(); onPickDate() }, part, arrow = roomy) {
                IconBadge(Icons.Rounded.CalendarMonth, tone)
            }
        }
        val time: @Composable (Modifier) -> Unit = { part ->
            Choice("Time", timeLabel(row.time), inner, enabled, { haptics.click(); onPickTime() }, part, arrow = roomy) {
                IconBadge(Icons.Rounded.Schedule, tone)
            }
        }
        // Side by side, unless the text is too large to share a line.
        if (roomy) {
            date(Modifier)
            time(Modifier)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                date(Modifier.weight(1f))
                time(Modifier.weight(1f))
            }
        }
        if (writing) {
            MarkdownField(
                value = row.note,
                onValueChange = { onUpdate(row.copy(note = it)) },
                label = "Description",
                placeholder = "Add a description",
                startOpen = true,
                minHeight = 48.dp
            )
        } else {
            Choice(
                "Description", row.note.trim().lineSequence().first().ifBlank { "Add one" }, groupShape(GroupPosition.Bottom), enabled,
                { haptics.click(); writing = true }, quiet = row.note.isBlank()
            ) {
                IconBadge(Icons.AutoMirrored.Rounded.Notes, MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }
}

/** One thing to choose: a round icon, what it is, and what's picked. Null [value] asks for one. */
@Composable
private fun Choice(
    label: String,
    value: String?,
    shape: Shape,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    arrow: Boolean = true,
    quiet: Boolean = false,
    badge: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick, modifier.fillMaxWidth().handCursor(), enabled, shape, colors.surfaceContainer) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            badge()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                Text(
                    value ?: "Pick one",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (quiet) FontWeight.Normal else FontWeight.SemiBold,
                    color = when {
                        value == null -> colors.error
                        quiet -> colors.onSurfaceVariant
                        else -> colors.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (arrow) Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun IconBadge(icon: ImageVector, color: Color) {
    Box(Modifier.size(40.dp).background(color, LocalBadgeShape.current), contentAlignment = Alignment.Center) {
        // Account and category colours are pastels in both themes, so their icon is always dark.
        val dark = color.luminance() > 0.35f
        Icon(icon, contentDescription = null, tint = if (dark) Color.Black.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.85f), modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Footer(row: AiDraftRow, enabled: Boolean, onRemove: () -> Unit, onDone: () -> Unit) {
    Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "From ${row.origin}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onRemove, enabled = enabled, modifier = Modifier.handCursor()) { Text("Remove") }
        TextButton(onClick = onDone, modifier = Modifier.handCursor()) { Text("Done") }
    }
}

/** A round tick: filled when this draft will be saved. */
@Composable
private fun IncludeTick(row: AiDraftRow, enabled: Boolean, onUpdate: (AiDraftRow) -> Unit) {
    val haptics = rememberHaptics()
    // On a row it takes the page's colours, on the receipt the paper's.
    val accent = MaterialTheme.colorScheme.primary
    val fill by animateColorAsState(if (row.selected) accent else Color.Transparent, label = "tick")
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .toggleable(value = row.selected, enabled = enabled, role = Role.Checkbox) {
                haptics.toggle(it)
                onUpdate(row.copy(selected = it))
            }
            .semantics { contentDescription = "Include ${row.title}" },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(26.dp).background(fill, CircleShape).border(2.dp, if (row.selected) accent else LocalContentColor.current.copy(alpha = 0.4f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (row.selected) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
        }
    }
}

/** A hairline and a soft drop below, lighter when the draft won't be saved. */
private fun Modifier.paperEdge(paper: PaperColors, lift: () -> Float) = drawWithCache {
    val outline = PAPER_SHAPE.createOutline(size, layoutDirection, this)
    val line = Stroke(1.dp.toPx())
    onDrawBehind {
        for (step in 3 downTo 1) {
            translate(top = step * 1.5.dp.toPx() * lift()) { drawOutline(outline, paper.ink.copy(alpha = 0.035f)) }
        }
        drawOutline(outline, paper.ink.copy(alpha = 0.1f), style = line)
    }
}

private val PAPER_SHAPE = RoundedCornerShape(28.dp)
private val AMOUNT = Regex("""\d*\.?\d{0,2}""")

/** Dark enough to read on paper in both themes. */
private val MISSING = Color(0xFFB3261E)

/** "Today", or "3 Nov 2026" without the weekday, to fit half a row. */
private fun shortDay(date: String): String = dayLabel(date).substringAfter(", ")

private fun timeLabel(time: String): String {
    val parts = time.split(":")
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return time
    val m = parts.getOrNull(1)?.toIntOrNull() ?: 0
    val hour12 = if (h % 12 == 0) 12 else h % 12
    return "$hour12:${m.toString().padStart(2, '0')} ${if (h < 12) "AM" else "PM"}"
}
