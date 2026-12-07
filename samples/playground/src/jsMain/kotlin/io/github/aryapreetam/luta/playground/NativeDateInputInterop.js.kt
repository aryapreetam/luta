package io.github.aryapreetam.luta.playground

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun NativeDateInputInterop(
    value: String,
    accentHex: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    WebElementView(
        factory = {
            (document.createElement("input") as HTMLInputElement).apply {
                type = "date"
                this.value = value
                setAttribute("data-testid", "playground_native_date_input")
                setAttribute("aria-label", "Native HTML date picker")
                style.width = "100%"
                style.height = "100%"
                style.boxSizing = "border-box"
                style.border = "1px solid #CBD5E1"
                style.borderRadius = "8px"
                style.padding = "0 10px"
                style.fontSize = "13.5px"
                style.fontFamily = "Roboto, -apple-system, BlinkMacSystemFont, 'Segoe UI', sans-serif"
                style.color = "#0F172A"
                style.backgroundColor = "#FFFFFF"
                style.outline = "none"
                addEventListener("change", {
                    latestOnChange(this.value)
                })
                addEventListener("input", {
                    latestOnChange(this.value)
                })
            }
        },
        modifier = modifier,
        update = { input ->
            if (input.value != value) {
                input.value = value
            }
            input.style.setProperty("accent-color", accentHex)
        },
    )
}

actual fun isLutaDomEngine(): Boolean =
    document.querySelector("[data-luta-viewport]") != null
