# Quickstart

This guide builds a Compose Multiplatform web app rendered to native HTML DOM with `0 B` `skiko.wasm`.

!!! tip "Fastest Start: Ready-to-Run GitHub Template"
    If you want a complete Android + iOS + Desktop + Web (`wasmJs` + `js`) project already pinned to Kotlin `2.3.21`, Compose Multiplatform `1.10.1`, Material 3, and Luta `0.0.2`, clone or click **Use this template** on [`aryapreetam/luta-starter`](https://github.com/aryapreetam/luta-starter) (live: [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/)).

## 1. Write Shared UI (`commonMain`)

Create `src/commonMain/kotlin/App.kt`:

```kotlin
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
fun App() {
  var count by rememberSaveable { mutableIntStateOf(0) }
  Column(modifier = Modifier.padding(16.dp)) {
    BasicText("Hello from Luta!")
    BasicText(
      text = "Clicks: $count",
      modifier = Modifier
        .padding(top = 8.dp)
        .background(Color(0xFFEEF2FF))
        .padding(8.dp)
        .testTag("counter_btn")
        .clickable { count++ }
    )
  }
}
```

## 2. Mount in Web Entry Point

Create `src/wasmJsMain/kotlin/Main.kt` (and copy to `src/jsMain/kotlin/Main.kt` if using `hotRunJs`):

```kotlin
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
  ComposeViewport(viewportContainerId = "root") {
    App()
  }
}
```

Create `src/wasmJsMain/resources/index.html`:

```html
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>Luta App</title>
</head>
<body>
  <div id="root" style="width: 100vw; height: 100vh;"></div>
  <script src="app.js"></script>
</body>
</html>
```

## 3. Run in Development

```bash
# Fast dev loop (Kotlin/JS + Vite 8, preserves plain remember + rememberSaveable across edits)
./gradlew hotRunJs

# Kotlin/Wasm dev loop (Vite 8, full reload on recompile)
./gradlew hotRunWasm

# Direct static Vite serve for Wasm without file watcher
./gradlew wasmJsViteRun
```

## 4. Build Production Wasm & Verify Zero Skiko

```bash
# Standard Compose Multiplatform distribution (Webpack + Binaryen)
./gradlew wasmJsBrowserDistribution

# Or bundle with Vite 8 + Rolldown
./gradlew wasmJsViteDistribution
```

Confirm no Skiko runtime is present in the output:

```bash
find build/dist -name "skiko.wasm"
# Expected output: empty
```

Serve `build/dist/wasmJs/productionExecutable/` locally (`python3 -m http.server 8080 --directory build/dist/wasmJs/productionExecutable`) and open browser DevTools:

- `document.querySelector('canvas')` returns `null`.
- `document.querySelector('[data-testid="counter_btn"]')` returns the rendered DOM node.
- Clicking increments `Clicks: 0` to `Clicks: 1` synchronously inside the browser click event.

## 5. Compare DOM vs. Canvas on the Same Project

Switch between Luta (`Engine.DOM`) and upstream Skia Canvas (`Engine.CANVAS`) from the command line without editing `build.gradle.kts`:

```bash
# 1. Build upstream Skia Canvas baseline (includes skiko.wasm)
./gradlew clean wasmJsBrowserDistribution -Pluta.engine=CANVAS

# 2. Switch to Luta native HTML DOM (0 B skiko.wasm)
./gradlew clean wasmJsViteDistribution
```
