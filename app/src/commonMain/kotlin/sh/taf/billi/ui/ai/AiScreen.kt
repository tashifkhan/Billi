package sh.taf.billi.ui.ai

import sh.taf.billi.ui.platform.PlatformBackHandler
import sh.taf.billi.ui.platform.PredictiveBackReveal
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import sh.taf.billi.ai.ladder.AiService

/**
 * The AI feature: the overview, plus a provider page and a ladder page that
 * open on top of it. Pages are kept as a short route string so they survive
 * rotation; back goes to the overview, then closes.
 */
@Composable
fun AiScreen(onBack: () -> Unit) {
    var route by rememberSaveable { mutableStateOf(AiRoute.OVERVIEW) }
    val toOverview = { route = AiRoute.OVERVIEW }
    PlatformBackHandler(onBack = onBack)

    // A provider, ladder or on-device page covers the overview. A back swipe
    // shrinks it and shows the overview behind; the later handler wins.
    PredictiveBackReveal(
        covering = route.takeIf { it != AiRoute.OVERVIEW },
        below = {
            AiOverviewScreen(
                onBack = onBack,
                onOpenProvider = { route = AiRoute.PROVIDER + it },
                onOpenLadder = { route = AiRoute.LADDER + (it?.id ?: AiRoute.DEFAULT) },
                onOpenLocalAi = { route = AiRoute.LOCAL }
            )
        }
    ) { page ->
        PlatformBackHandler(onBack = toOverview)
        when {
            page.startsWith(AiRoute.PROVIDER) -> AiProviderScreen(
                providerId = page.removePrefix(AiRoute.PROVIDER),
                onBack = toOverview
            )
            page.startsWith(AiRoute.LADDER) -> AiLadderScreen(
                service = AiService.fromId(page.removePrefix(AiRoute.LADDER)),
                onBack = toOverview
            )
            page == AiRoute.LOCAL -> LocalAiScreen(onBack = toOverview)
        }
    }
}

private object AiRoute {
    const val OVERVIEW = "overview"
    const val PROVIDER = "provider:"
    const val LADDER = "ladder:"
    const val LOCAL = "local"
    const val DEFAULT = "default"
}
