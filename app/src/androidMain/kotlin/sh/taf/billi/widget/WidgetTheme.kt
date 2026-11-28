package sh.taf.billi.widget

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.glance.GlanceTheme
import androidx.glance.color.ColorProvider
import androidx.glance.material3.ColorProviders
import androidx.glance.unit.ColorProvider
import sh.taf.billi.ui.theme.BilliPalette
import sh.taf.billi.ui.theme.colorScheme

/**
 * Glance colors mirroring the in-app [sh.taf.billi.ui.theme.BilliTheme].
 *
 * Widgets can't observe the app's theme composition, so the palette id is read
 * from Settings at load time and expanded here into the same Material 3 tonal
 * schemes the app uses. "dynamic" defers to the launcher's wallpaper colors on
 * Android 12+, which is what a home screen widget should follow anyway.
 */
private fun schemes(context: Context, palette: BilliPalette): Pair<ColorScheme, ColorScheme> {
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    return if (palette == BilliPalette.Dynamic && dynamicAvailable) {
        dynamicLightColorScheme(context) to dynamicDarkColorScheme(context)
    } else {
        palette.colorScheme(darkTheme = false) to palette.colorScheme(darkTheme = true)
    }
}

/**
 * The surface container roles Glance's color set leaves out. Material 3 puts
 * widget content on these: the widget body on [container], cards inside it on
 * [high], chips and tracks on [highest].
 */
internal data class WidgetTones(
    val low: ColorProvider,
    val container: ColorProvider,
    val high: ColorProvider,
    val highest: ColorProvider,
    /** The one bold card a widget leads with: primary in light, primary container in dark. */
    val hero: ColorProvider,
    val onHero: ColorProvider
)

internal val LocalWidgetTones = staticCompositionLocalOf<WidgetTones> { error("No BilliGlanceTheme") }

/** Wraps [content] in the app's palette. Glance picks light/dark by system config. */
@Composable
internal fun BilliGlanceTheme(
    context: Context,
    palette: BilliPalette,
    content: @Composable () -> Unit
) {
    val (light, dark) = schemes(context, palette)
    val tones = WidgetTones(
        low = ColorProvider(day = light.surfaceContainerLow, night = dark.surfaceContainerLow),
        container = ColorProvider(day = light.surfaceContainer, night = dark.surfaceContainer),
        high = ColorProvider(day = light.surfaceContainerHigh, night = dark.surfaceContainerHigh),
        highest = ColorProvider(day = light.surfaceContainerHighest, night = dark.surfaceContainerHighest),
        hero = ColorProvider(day = light.primary, night = dark.primaryContainer),
        onHero = ColorProvider(day = light.onPrimary, night = dark.onPrimaryContainer)
    )
    GlanceTheme(colors = ColorProviders(light = light, dark = dark)) {
        CompositionLocalProvider(LocalWidgetTones provides tones, content = content)
    }
}
