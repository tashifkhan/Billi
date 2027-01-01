package sh.taf.billi.ui.moments

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** A short scene over the app, after something was saved or deleted. */
internal sealed interface Moment {
    /** A paper slip with this written on it. */
    val title: String
    val amount: String?

    /** False for a count or a file size, which shows even while balances are hidden. */
    val isMoney: Boolean

    /** The slip drops into Billi's wallet. Money coming in brings [coins] along. */
    data class Tucked(
        override val title: String,
        override val amount: String?,
        val coins: Boolean = false,
        override val isMoney: Boolean = amount != null
    ) : Moment

    /** The slip tears in two and falls away. */
    data class Torn(override val title: String, override val amount: String?) : Moment {
        override val isMoney: Boolean get() = amount != null
    }
}

/** Plays one [Moment] at a time. A new one replaces the one that's playing. */
@Stable
internal class Moments {
    internal var playing by mutableStateOf<Playing?>(null)
        private set
    private var count = 0

    fun show(moment: Moment) {
        playing = Playing(count++, moment)
    }

    internal fun finished(which: Playing) {
        if (playing === which) playing = null
    }

    internal class Playing(val id: Int, val moment: Moment)
}

/** Where screens ask for a [Moment]. Outside [MomentHost] nothing plays. */
internal val LocalMoments = staticCompositionLocalOf { Moments() }

/**
 * Draws moments over [content]. They take no touches, so the app underneath
 * keeps working. With [hideMoney], amounts are masked as they are in the app.
 */
@Composable
internal fun MomentHost(hideMoney: Boolean = false, content: @Composable () -> Unit) {
    val moments = remember { Moments() }
    CompositionLocalProvider(LocalMoments provides moments) {
        Box(Modifier.fillMaxSize()) {
            content()
            moments.playing?.let { playing ->
                key(playing.id) {
                    MomentScene(
                        moment = playing.moment,
                        hideMoney = hideMoney,
                        onDone = { moments.finished(playing) },
                        modifier = Modifier.align(Alignment.Center)
                    )
                }
            }
        }
    }
}
