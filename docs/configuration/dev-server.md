# Dev Server & Hot Reload

Luta pairs Kotlin/JS incremental compilation with Vite 8 for local iteration while keeping Kotlin/Wasm for production distributions.

## Why `hotRunJs` for Dev and `wasmJs` for Production

Kotlin/Wasm whole-program compilation takes several seconds per rebuild and resets browser memory on reload. Kotlin/JS supports incremental IR compilation (`compileDevelopmentExecutableKotlinJs`) and ES modules (`useEsModules()`), which Luta automatically enables under `Engine.DOM`.

1. Run `./gradlew hotRunJs` during daily UI development.
2. Build `./gradlew wasmJsBrowserDistribution` (or `./gradlew wasmJsViteDistribution`) for production.

Because both targets compile the same `commonMain` code against the same `webMain` DOM engine, component behavior and DOM structure stay aligned between dev and prod.

---

## How State-Preserved In-Place Swap Works (`ReloadMode.HMR`)

When you edit a `.kt` file while `./gradlew hotRunJs` is running:

1. Luta's file watcher detects the change (30 ms debounce) and triggers incremental compilation via the Gradle Tooling API daemon.
2. Vite pushes a custom WebSocket swap notification to the active browser tab.
3. Before tearing down the old Compose root, `DomComposeOwner` snapshots active `SaveableStateRegistry` state, detaches event listeners, and clears the container DOM.
4. The updated ES module is dynamically imported with a cache-busting query string and re-mounted with the restored `SaveableStateRegistry` — preserving `rememberSaveable` values with **0 full page reloads**.
5. If module swapping throws an error (or if running `hotRunWasm`), the runtime falls back cleanly to `window.location.reload()`.

Measured on `samples/starter` (Intel Mac, Playwright real Chrome verification): **1.82s** edit-to-DOM update with `0` browser reloads and preserved counter state across edits.

---

## Pure DOM Engine Mode (`ReloadMode.DISABLED`)

If you prefer standard Kotlin/Compose Gradle tasks (`wasmJsBrowserDevelopmentRun`, `wasmJsBrowserDistribution`) without Vite file watching:

```kotlin
luta {
  devServer {
    reloadMode.set(ReloadMode.DISABLED)
  }
}
```

This disables `hotRunJs`, `hotRunWasm`, and dev IR build-cache overrides while preserving `0 KB` Skiko substitution.

---

## E2E Testability (`data-testid`)

Any composable annotated with `Modifier.testTag("login_button")` emits `data-testid="login_button"` directly onto its rendered HTML element, making Playwright, Cypress, and Parikshan selectors work against real DOM nodes without accessibility-tree workarounds.
