package sh.taf.billi.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import sh.taf.billi.ui.components.BilliMascot
import sh.taf.billi.ui.components.BilliMood
import java.io.File

/**
 * Every mascot mood, still, on a light and a dark background, written to
 * build/mascot-shots. Opt in with MASCOT_SHOTS=1; it's a picture, not a check.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp-xhdpi")
class MascotShotsTest {

    @get:Rule
    val compose = createComposeRule()

    @OptIn(ExperimentalLayoutApi::class)
    private fun shot(dark: Boolean, name: String) {
        assumeTrue(System.getenv("MASCOT_SHOTS") == "1")
        compose.setContent {
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                FlowRow(
                    modifier = Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp).width(760.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BilliMood.entries.forEach { mood ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            BilliMascot(mood = mood, size = 120.dp)
                            Text(mood.name, color = MaterialTheme.colorScheme.onBackground)
                        }
                    }
                }
            }
        }
        val bitmap: Bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val out = File(System.getenv("MASCOT_SHOTS_DIR") ?: "build/mascot-shots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun light() = shot(dark = false, name = "moods-light")

    @Test
    fun dark() = shot(dark = true, name = "moods-dark")
}
