# Quickstart

Run a Compose Multiplatform web app rendered to native HTML DOM (`0 B` `skiko.wasm`, `0` `<canvas>` nodes) without changing any `commonMain` UI code. Choose any of the three workflows below.

---

## 1. Clone or Use the `luta-starter` Template

[`aryapreetam/luta-starter`](https://github.com/aryapreetam/luta-starter) is a pre-configured Android + iOS + Desktop + Web (`wasmJs` + `js`) repository pinned to Kotlin `2.5.0` and Compose Multiplatform `1.13.0` ([live DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas baseline](https://aryapreetam.github.io/luta-starter/canvas/)).

On GitHub, click **Use this template → Create a new repository** (or clone `https://github.com/aryapreetam/luta-starter.git` directly):

<figure class="luta-figure" markdown="1">
![aryapreetam/luta-starter repository showing Use this template with Create a new repository and Open in a codespace options](../assets/clone-or-use-luta-starter-template.webp)
<figcaption>The <code>aryapreetam/luta-starter</code> template menu on GitHub: create a new repository locally or launch a ready-to-run GitHub Codespace.</figcaption>
</figure>

Then run from the repository root:

```bash
# 1. Fast dev loop (Kotlin/JS + Vite 8 in-place swap; preserves remember + rememberSaveable)
./gradlew :composeApp:hotRunJs

# 2. Static Vite 8 dev server for Kotlin/Wasm (0 B skiko.wasm)
./gradlew :composeApp:wasmJsViteRun

# 3. Standard Compose Wasm dev server or production bundle
./gradlew :composeApp:wasmJsBrowserRun
./gradlew :composeApp:wasmJsBrowserDistribution   # or :composeApp:wasmJsViteDistribution
```

---

## 2. Run in GitHub Codespaces (Zero Local Setup)

To test `hotRunJs` in the browser without installing JDK, Gradle, or Node locally, open [**`aryapreetam/luta-starter`**](https://github.com/aryapreetam/luta-starter) and select **Use this template → Open in a codespace** (shown above).

Once the Codespace terminal is ready, run `./gradlew :composeApp:hotRunJs` and open Vite port `5173` inside the editor:

<div class="luta-figure-grid" markdown="1">
  <figure class="luta-figure" markdown="1">
  ![Running ./gradlew hotRunJs inside the GitHub Codespaces terminal](../assets/luta-starter-hmr-run_01.webp)
  <figcaption>Start the dev server in the Codespaces terminal with <code>./gradlew :composeApp:hotRunJs</code>.</figcaption>
  </figure>

  <figure class="luta-figure" markdown="1">
  ![Opening forwarded port 5173 via Preview in Editor inside GitHub Codespaces](../assets/luta-starter-editor-preview_02.webp)
  <figcaption>In the <strong>Ports</strong> panel, right-click port <code>5173</code> and select <strong>Preview in Editor</strong> (or <strong>Open in Browser</strong>).</figcaption>
  </figure>
</div>

The template app mounts inside VS Code Simple Browser over real HTML DOM nodes. Edit `composeApp/src/commonMain/kotlin/org/lutastarter/App.kt`, save, and watch the live DOM update in place with zero full-page reloads:

<figure class="luta-figure" markdown="1">
![Initial Cyclone app running inside Codespaces Simple Browser over HTML DOM](../assets/luta-starter-app-running_03.webp)
<figcaption>The starter app running live over native HTML DOM inside Codespaces <strong>Simple Browser</strong>.</figcaption>
</figure>

<figure class="luta-figure" markdown="1">
![Editing App.kt updates the live preview to Cyclone 🤝 DOM in 7000ms without page reload](../assets/luta-starter-app-update_04.webp)
<figcaption>After editing <code>App.kt</code>, <code>:composeApp:hotRunJs</code> incrementally recompiles and swaps the DOM in place without reloading the tab.</figcaption>
</figure>

---

## 3. Add Luta to a New Compose Multiplatform Wizard Project

1. Generate a project at [Compose Multiplatform Wizard](https://terrakok.github.io/Compose-Multiplatform-Wizard/) with **Web (`Wasm` and `JS`)** enabled.
2. In `gradle/libs.versions.toml`, pin Kotlin and Compose Multiplatform to the versions targeted by Luta `0.1.0` (`2.4.20` or `2.5.0` for Kotlin, `1.13.0` for Compose Multiplatform):

    ```toml
    [versions]
    kotlin = "2.5.0" # or "2.4.20"
    compose = "1.13.0"
    ```

3. Verify `mavenCentral()` is present in `settings.gradle.kts` under both `pluginManagement` and `dependencyResolutionManagement` (see [Installation](installation.md)), then apply the Luta plugin in `composeApp/build.gradle.kts` and sync Gradle:

    ```kotlin
    plugins {
      // ...existing multiplatform, compose, android/desktop plugins...
      id("io.github.aryapreetam.luta") version "0.1.0"
    }
    ```

    If the generated project only declared `wasmJs { browser() }`, also include `js { browser(); binaries.executable() }` inside `kotlin { ... }` to enable `./gradlew :composeApp:hotRunJs` alongside `wasmJsViteRun` / `wasmJsBrowserDistribution`.

4. After Gradle sync finishes, `hotRunJs`, `wasmJsViteRun`, and `wasmJsViteDistribution` are ready immediately:

    ```bash
    # Live DOM edits with state preservation
    ./gradlew :composeApp:hotRunJs

    # Static Vite 8 serve for Kotlin/Wasm
    ./gradlew :composeApp:wasmJsViteRun
    ```

---

## Verify `0 B` `skiko.wasm` & Compare Against Canvas

Switch between Luta (`Engine.DOM`) and upstream Skia Canvas (`Engine.CANVAS`) on the same codebase without changing Kotlin code:

```bash
# Build upstream Skia Canvas baseline (ships skiko.wasm)
./gradlew clean :composeApp:wasmJsBrowserDistribution -Pluta.engine=CANVAS

# Build Luta production Zero-Skiko DOM bundle (Vite 8 + Rolldown)
./gradlew clean :composeApp:wasmJsViteDistribution

# Confirm zero Skiko artifacts in DOM output (expected: empty)
find composeApp/build/dist/wasmJs/vite -name "skiko.wasm"
```

Open browser DevTools on any running DOM page to inspect `<div data-luta-viewport>`, `<button>`, `<svg>`, and `<span data-luta-text>` nodes directly (`document.querySelector('canvas') === null`).
