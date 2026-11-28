package sh.taf.billi.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.layout.ContentScale
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import org.koin.mp.KoinPlatform
import sh.taf.billi.R
import sh.taf.billi.data.repository.SettingsRepository
import sh.taf.billi.ui.theme.BadgeShape
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.ExpenseRed
import sh.taf.billi.ui.theme.IncomeGreen

/**
 * What every Billi widget shares: the data load, the theme, the privacy
 * toggle, responsive sizes, and a generated preview for the widget picker
 * drawn from [demoSnapshot], never from real data.
 */
internal abstract class BilliWidget : GlanceAppWidget() {
    /** The layouts this widget has. Glance picks the largest that fits. */
    abstract val sizes: Set<DpSize>

    /** The size the picker preview is drawn at: the widget's default size. */
    abstract val previewSize: DpSize

    override val sizeMode: SizeMode get() = SizeMode.Responsive(sizes)
    override val previewSizeMode get() = SizeMode.Responsive(setOf(previewSize))
    override val stateDefinition = PreferencesGlanceStateDefinition

    @Composable
    abstract fun Content(data: WidgetSnapshot, hidden: Boolean)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = loadWidgetSnapshot(context)
        provideContent {
            // No stored choice yet means the widget was just placed, so follow
            // the app-wide "hide balances" setting.
            val hidden = currentState(HiddenKey) ?: data.hideBalancesByDefault
            Themed(context, data) { Content(data, hidden) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        // The picker follows the user's palette and shape, with made-up numbers.
        val settings = runCatching { KoinPlatform.getKoin().get<SettingsRepository>().getSettings() }.getOrNull()
        val data = demoSnapshot(BilliPalette.fromId(settings?.colorPalette))
            .copy(badgeShape = BadgeShape.fromId(settings?.badgeShape))
        provideContent { Themed(context, data) { Content(data, hidden = false) } }
    }

    /** The widget as the launcher draws it, for previews and screenshot tests. */
    @Composable
    internal fun Render(context: Context, data: WidgetSnapshot, hidden: Boolean) {
        Themed(context, data) { Content(data, hidden) }
    }

    @Composable
    private fun Themed(context: Context, data: WidgetSnapshot, content: @Composable () -> Unit) {
        BilliGlanceTheme(context, data.palette) {
            CompositionLocalProvider(LocalWidgetShape provides data.badgeShape, content = content)
        }
    }
}

/** The badge shape picked in Appearance, for this widget's badges. */
internal val LocalWidgetShape = staticCompositionLocalOf { BadgeShape.Circle }

// ── Size classes ──────────────────────────────────────────────────────────

/** One cell tall: a single row of content. */
internal val isShort: Boolean @Composable get() = LocalSize.current.height < 100.dp

/** Wide enough for two things side by side (about 3 cells). */
internal val isWide: Boolean @Composable get() = LocalSize.current.width >= 200.dp

/** Tall enough for a list under the headline (about 3 cells). */
internal val isTall: Boolean @Composable get() = LocalSize.current.height >= 190.dp

/** One cell wide. */
internal val isNarrow: Boolean @Composable get() = LocalSize.current.width < 100.dp

// Breakpoints shared by the widgets, in dp. A launcher cell is roughly 57-100
// wide and 50-110 tall, depending on grid and orientation.
internal val SIZE_1x1 = DpSize(50.dp, 50.dp)
internal val SIZE_2x1 = DpSize(110.dp, 50.dp)
internal val SIZE_4x1 = DpSize(200.dp, 50.dp)
internal val SIZE_2x2 = DpSize(110.dp, 110.dp)
internal val SIZE_4x2 = DpSize(200.dp, 110.dp)
internal val SIZE_4x3 = DpSize(200.dp, 190.dp)

// ── Containers ────────────────────────────────────────────────────────────

/**
 * The widget body: fills the cell edge to edge on the surface container, with
 * the system's widget corner radius, so it lines up with every other widget.
 */
@Composable
internal fun WidgetRoot(
    onClick: Action?,
    padding: Dp = if (isShort) 10.dp else 14.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .rounded(LocalWidgetTones.current.container, ROOT)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier)
            .padding(padding),
        contentAlignment = Alignment.TopStart
    ) { content() }
}

/** The widget body's radius: the launcher's own on Android 12+, 24dp before. */
internal val ROOT = (-1).dp

/** Fully round ends, whatever the height. */
internal val PILL = 999.dp

/**
 * A [color] fill with rounded corners. Drawn as a tinted shape drawable, not
 * clipped with cornerRadius, so the corners are round on every Android
 * version and in rendered previews too.
 */
internal fun GlanceModifier.rounded(color: ColorProvider, radius: Dp): GlanceModifier {
    val drawable = when {
        radius == ROOT -> R.drawable.widget_round_root
        radius >= PILL -> R.drawable.widget_round_pill
        radius <= 15.dp -> R.drawable.widget_round_14
        radius <= 17.dp -> R.drawable.widget_round_16
        radius <= 19.dp -> R.drawable.widget_round_18
        else -> R.drawable.widget_round_20
    }
    return background(ImageProvider(drawable), ContentScale.FillBounds, ColorFilter.tint(color))
}

/** A tonal card inside a widget. Inner corners are the outer radius minus the padding. */
@Composable
internal fun Tile(
    color: ColorProvider,
    modifier: GlanceModifier = GlanceModifier,
    radius: Dp = 18.dp,
    padding: Dp = 12.dp,
    onClick: Action? = null,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .rounded(color, radius)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier)
            .padding(padding)
    ) { content() }
}

/** Icon in an expressive shape, then the widget's name; the eye toggle on the right when [hidden] is given. */
@Composable
internal fun WidgetHeader(
    iconRes: Int,
    title: String,
    hidden: Boolean? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ShapeIcon(
            iconRes = iconRes,
            size = 26.dp,
            container = GlanceTheme.colors.primaryContainer,
            content = GlanceTheme.colors.onPrimaryContainer
        )
        Spacer(GlanceModifier.width(8.dp))
        Text(
            text = title,
            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight()
        )
        if (trailing != null) trailing()
        if (hidden != null) EyeButton(hidden)
    }
}

/** Shows or hides this widget's amounts. */
@Composable
internal fun EyeButton(hidden: Boolean, size: Dp = 28.dp) {
    Box(
        modifier = GlanceModifier
            .size(size)
            .rounded(LocalWidgetTones.current.highest, PILL)
            .clickable(actionRunCallback<ToggleHiddenAction>()),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(if (hidden) R.drawable.ic_widget_visibility else R.drawable.ic_widget_visibility_off),
            contentDescription = if (hidden) "Show amounts" else "Hide amounts",
            colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
            modifier = GlanceModifier.size(size * 0.5f)
        )
    }
}

// ── Shapes ────────────────────────────────────────────────────────────────

/** An icon on the Appearance badge shape (or [shape]). */
@Composable
internal fun ShapeIcon(
    iconRes: Int,
    size: Dp,
    container: ColorProvider,
    content: ColorProvider,
    shape: BadgeShape = LocalWidgetShape.current,
    description: String? = null,
    onClick: Action? = null
) {
    ShapeBox(size, container, shape, onClick) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = description,
            colorFilter = ColorFilter.tint(content),
            modifier = GlanceModifier.size(size * 0.52f)
        )
    }
}

/** A letter on the Appearance badge shape: people and categories. */
@Composable
internal fun ShapeInitial(
    label: String,
    size: Dp,
    container: ColorProvider,
    content: ColorProvider,
    shape: BadgeShape = LocalWidgetShape.current
) {
    ShapeBox(size, container, shape, null) {
        Text(
            text = label.trim().take(1).uppercase().ifEmpty { "?" },
            style = TextStyle(color = content, fontSize = (size.value * 0.4f).sp, fontWeight = FontWeight.Bold)
        )
    }
}

@Composable
internal fun ShapeBox(
    size: Dp,
    color: ColorProvider,
    shape: BadgeShape,
    onClick: Action?,
    content: @Composable () -> Unit
) {
    val px = (size.value * LocalContext.current.resources.displayMetrics.density).toInt()
    Box(
        modifier = GlanceModifier
            .size(size)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(shapeBitmap(shape, px, px)),
            contentDescription = null,
            colorFilter = ColorFilter.tint(color),
            modifier = GlanceModifier.size(size)
        )
        content()
    }
}

// ── Money ─────────────────────────────────────────────────────────────────

/** An amount, or the shape mask while amounts are hidden. */
@Composable
internal fun Money(
    text: String,
    hidden: Boolean,
    color: ColorProvider,
    fontSize: TextUnit,
    weight: FontWeight = FontWeight.Bold
) {
    if (hidden) {
        val density = LocalContext.current.resources.displayMetrics.density
        val pip = (fontSize.value * 0.5f).coerceIn(6f, 16f)
        Image(
            provider = ImageProvider(maskedMoneyBitmap(density, count = 6, pipDp = pip)),
            contentDescription = "Hidden amount",
            colorFilter = ColorFilter.tint(color),
            modifier = GlanceModifier.height((pip * 1.3f).dp)
        )
    } else {
        Text(text = text, style = TextStyle(color = color, fontSize = fontSize, fontWeight = weight), maxLines = 1)
    }
}

@Composable
internal fun Label(
    text: String,
    color: ColorProvider = GlanceTheme.colors.onSurfaceVariant,
    size: TextUnit = 12.sp,
    weight: FontWeight = FontWeight.Medium,
    modifier: GlanceModifier = GlanceModifier
) {
    Text(text = text, style = TextStyle(color = color, fontSize = size, fontWeight = weight), maxLines = 1, modifier = modifier)
}

/** A small pill: a delta, a count, a status. */
@Composable
internal fun Chip(text: String, container: ColorProvider, content: ColorProvider, iconRes: Int? = null) {
    Row(
        modifier = GlanceModifier
            .rounded(container, PILL)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Image(ImageProvider(iconRes), null, colorFilter = ColorFilter.tint(content), modifier = GlanceModifier.size(14.dp))
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(text = text, style = TextStyle(color = content, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
    }
}

// ── Charts ────────────────────────────────────────────────────────────────

/** A rounded progress bar [width] wide. Over 100% fills it in [overColor]. */
@Composable
internal fun Bar(
    fraction: Float,
    width: Dp,
    color: ColorProvider,
    height: Dp = 8.dp,
    track: ColorProvider = LocalWidgetTones.current.highest,
    overColor: ColorProvider = GlanceTheme.colors.error
) {
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier = GlanceModifier.width(width).height(height).rounded(track, PILL)
    ) {
        if (f > 0f) {
            Box(
                modifier = GlanceModifier
                    .width((width * f).coerceAtLeast(height))
                    .height(height)
                    .rounded(if (fraction > 1f) overColor else color, PILL)
            ) {}
        }
    }
}

/** A progress ring with [content] in the middle. */
@Composable
internal fun Ring(
    fraction: Float,
    size: Dp,
    stroke: Dp,
    color: ColorProvider,
    track: ColorProvider = LocalWidgetTones.current.highest,
    content: @Composable () -> Unit
) {
    val density = LocalContext.current.resources.displayMetrics.density
    val px = (size.value * density).toInt()
    val strokePx = stroke.value * density
    Box(modifier = GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(ImageProvider(ringTrackBitmap(px, strokePx)), null, colorFilter = ColorFilter.tint(track), modifier = GlanceModifier.size(size))
        Image(
            ImageProvider(ringProgressBitmap(px, strokePx, fraction)),
            null,
            colorFilter = ColorFilter.tint(if (fraction > 1f) GlanceTheme.colors.error else color),
            modifier = GlanceModifier.size(size)
        )
        content()
    }
}

/** This month's running total as a line, with last month as a faint line behind it on the same scale. */
@Composable
internal fun Sparkline(
    values: List<Double>,
    ghost: List<Double>?,
    width: Dp,
    height: Dp,
    color: ColorProvider = GlanceTheme.colors.primary,
    ghostColor: ColorProvider = GlanceTheme.colors.outline
) {
    val density = LocalContext.current.resources.displayMetrics.density
    val w = (width.value * density).toInt()
    val h = (height.value * density).toInt()
    // This month's line covers the days so far, on the scale of the whole month.
    val days = ghost?.size ?: values.size
    val max = maxOf(values.maxOrNull() ?: 0.0, ghost?.maxOrNull() ?: 0.0)
    val padded = values.takeIf { values.size >= 2 } ?: listOf(0.0) + values
    Box(modifier = GlanceModifier.width(width).height(height)) {
        if (ghost != null && ghost.size >= 2) {
            Image(
                ImageProvider(sparklineBitmap(ghost, w, h, 1.6f * density, max, area = false, dot = false)),
                null,
                colorFilter = ColorFilter.tint(ghostColor),
                modifier = GlanceModifier.width(width).height(height)
            )
        }
        val share = if (days > 1) ((padded.size - 1).toFloat() / (days - 1)).coerceIn(0.1f, 1f) else 1f
        val lineWidth = width * share
        Image(
            ImageProvider(sparklineBitmap(padded, (w * share).toInt(), h, 2.6f * density, max)),
            null,
            colorFilter = ColorFilter.tint(color),
            modifier = GlanceModifier.width(lineWidth).height(height)
        )
    }
}

// ── Colors ────────────────────────────────────────────────────────────────

internal val Income: ColorProvider get() = ColorProvider(day = IncomeGreen, night = Color(0xFF6EE79B))
internal val Expense: ColorProvider get() = ColorProvider(day = ExpenseRed, night = Color(0xFFFF8A80))
internal val IncomeContainer: ColorProvider get() = ColorProvider(day = Color(0xFFD3F2DB), night = Color(0xFF1B4A2A))
internal val OnIncomeContainer: ColorProvider get() = ColorProvider(day = Color(0xFF0B5A26), night = Color(0xFFB7F0C6))
internal val ExpenseContainer: ColorProvider get() = ColorProvider(day = Color(0xFFFFDAD6), night = Color(0xFF5C1A17))
internal val OnExpenseContainer: ColorProvider get() = ColorProvider(day = Color(0xFF8C1D18), night = Color(0xFFFFDAD6))

private fun ColorProvider(day: Color, night: Color): ColorProvider = androidx.glance.color.ColorProvider(day = day, night = night)

/** A stored category or account color ("#F7B79B"), or [fallback]. */
@Composable
internal fun hexColor(hex: String?, fallback: ColorProvider = GlanceTheme.colors.secondaryContainer): ColorProvider {
    val parsed = hex?.let { runCatching { android.graphics.Color.parseColor(it) }.getOrNull() } ?: return fallback
    return ColorProvider(Color(parsed))
}

/** Dark ink for pastel category and account swatches, which stay light in dark mode too. */
internal val OnSwatch: ColorProvider = ColorProvider(Color(0xA6000000))

// ── Taps ──────────────────────────────────────────────────────────────────

@Composable
internal fun open(destination: String): Action =
    actionStartActivity(WidgetDeepLink.intent(LocalContext.current, destination))

@Composable
internal fun openTransaction(id: Int): Action =
    actionStartActivity(WidgetDeepLink.transactionIntent(LocalContext.current, id))

/** Width left for content in a widget with [padding] on each side. */
@Composable
internal fun contentWidth(padding: Dp = 14.dp): Dp = LocalSize.current.width - padding * 2

@Composable
internal fun Gap(height: Dp) = Spacer(GlanceModifier.height(height))

@Composable
internal fun HGap(width: Dp) = Spacer(GlanceModifier.width(width))

@Composable
internal fun FullWidthRow(content: @Composable RowScope.() -> Unit) {
    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { content() }
}

/**
 * One list item as a single child. Glance drops a Row or Column's children
 * past the tenth, so a list must not spread an item over several.
 */
@Composable
internal fun Item(topGap: Dp = 0.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = GlanceModifier.fillMaxWidth().padding(top = topGap), content = content)
}

@Composable
internal fun Stack(content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = GlanceModifier.fillMaxSize()) { content() }
}
