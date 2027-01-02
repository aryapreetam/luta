import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import io.github.aryapreetam.luta.e2e.TortureParityScene
import io.github.aryapreetam.luta.e2e.WebE2eApp
import kotlinx.browser.window

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val isTorture = window.location.search.contains("scene=torture")
    ComposeViewport(
        viewportContainerId = "root",
        configure = { enableBrowserWindowInsets = true },
    ) {
        if (isTorture) {
            TortureParityScene()
        } else {
            WebE2eApp()
        }
    }
}
