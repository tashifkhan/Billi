package sh.taf.billi.widget

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import sh.taf.billi.R

/**
 * Add a transaction in one tap. At 1x1 it's a single round button; wider,
 * an "Add" pill with shortcuts beside or under it. Buttons take the
 * Appearance shape.
 */
internal class QuickActionsWidget : BilliWidget() {
    override val sizes = setOf(SIZE_1x1, SIZE_2x1, SIZE_4x1, SIZE_2x2, SIZE_4x2)
    override val previewSize = SIZE_4x1

    @Composable
    override fun Content(data: WidgetSnapshot, hidden: Boolean) {
        if (isNarrow) {
            OneByOne()
            return
        }
        WidgetRoot(onClick = null, padding = 10.dp) {
            if (isShort) {
                FullWidthRow {
                    AddPill(GlanceModifier.defaultWeight())
                    if (isWide) {
                        Shortcuts(data, size = 44.dp, count = 3)
                    } else {
                        HGap(6.dp)
                        Shortcut(Shortcuts(data).first(), 44.dp)
                    }
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxSize()) {
                    AddPill(GlanceModifier.fillMaxWidth().defaultWeight())
                    Gap(8.dp)
                    Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight(), verticalAlignment = Alignment.CenterVertically) {
                        Shortcuts(data).take(if (isWide) 4 else 2).forEachIndexed { i, s ->
                            if (i > 0) HGap(6.dp)
                            Tile(LocalWidgetTones.current.high, GlanceModifier.defaultWeight().fillMaxHeight(), radius = 18.dp, padding = 0.dp, onClick = s.action) {
                                Column(
                                    modifier = GlanceModifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    ShapeIcon(s.icon, if (isTall) 48.dp else 40.dp, s.shapeColor(), s.iconColor(), description = s.label)
                                    if (androidx.glance.LocalSize.current.height >= 150.dp) {
                                        Gap(6.dp)
                                        Label(s.short, GlanceTheme.colors.onSurfaceVariant, 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The 1x1: a big primary button in the Appearance shape, no container behind it. */
@Composable
private fun OneByOne() {
    Box(modifier = GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ShapeIcon(
            R.drawable.ic_widget_add,
            56.dp,
            GlanceTheme.colors.primary,
            GlanceTheme.colors.onPrimary,
            description = "Add transaction",
            onClick = open(WidgetDeepLink.DEST_ADD_TRANSACTION)
        )
    }
}

@Composable
private fun AddPill(modifier: GlanceModifier) {
    Row(
        modifier = modifier
            .height(48.dp)
            .rounded(GlanceTheme.colors.primary, PILL)
            .clickable(open(WidgetDeepLink.DEST_ADD_TRANSACTION))
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(ImageProvider(R.drawable.ic_widget_add), null, colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary), modifier = GlanceModifier.size(20.dp))
        HGap(6.dp)
        Text("Add", style = TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1)
    }
}

private class ShortcutSpec(
    val icon: Int,
    val label: String,
    val action: Action,
    val tone: Int,
    /** Under the icon on tall tiles. */
    val short: String
) {
    @Composable
    fun shapeColor() = when (tone) {
        0 -> GlanceTheme.colors.tertiaryContainer
        1 -> GlanceTheme.colors.secondaryContainer
        else -> GlanceTheme.colors.primaryContainer
    }

    @Composable
    fun iconColor() = when (tone) {
        0 -> GlanceTheme.colors.onTertiaryContainer
        1 -> GlanceTheme.colors.onSecondaryContainer
        else -> GlanceTheme.colors.onPrimaryContainer
    }
}

/** The shortcuts in order of use. AI ones drop out when AI is off. */
@Composable
private fun Shortcuts(data: WidgetSnapshot): List<ShortcutSpec> {
    val context = LocalContext.current
    return buildList {
        if (data.aiEnabled) add(ShortcutSpec(R.drawable.ic_widget_ai, "Add with AI", open(WidgetDeepLink.DEST_ADD_WITH_AI), 0, "AI"))
        add(
            ShortcutSpec(
                R.drawable.ic_widget_sync,
                "Rescan bank SMS",
                // Without the permission, the button opens SMS setup rather than doing nothing.
                if (smsGranted(context)) actionRunCallback<RescanSmsAction>() else open(WidgetDeepLink.DEST_SMS_SETUP),
                1,
                "SMS"
            )
        )
        add(ShortcutSpec(R.drawable.ic_widget_chart, "Analytics", open(WidgetDeepLink.DEST_ANALYTICS), 2, "Analytics"))
        add(ShortcutSpec(R.drawable.ic_widget_accounts, "Accounts", open(WidgetDeepLink.DEST_ACCOUNTS), 1, "Accounts"))
    }
}

@Composable
private fun Shortcuts(data: WidgetSnapshot, size: androidx.compose.ui.unit.Dp, count: Int) {
    Shortcuts(data).take(count).forEach {
        HGap(6.dp)
        Shortcut(it, size)
    }
}

@Composable
private fun Shortcut(spec: ShortcutSpec, size: androidx.compose.ui.unit.Dp) {
    ShapeIcon(spec.icon, size, spec.shapeColor(), spec.iconColor(), description = spec.label, onClick = spec.action)
}

class QuickActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickActionsWidget()
}
