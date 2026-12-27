import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import io.github.aryapreetam.luta.e2e.WebE2eApp

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    ComposeViewport(
        viewportContainerId = "root",
        configure = { enableBrowserWindowInsets = true },
    ) {
        WebE2eApp()
    }
}
