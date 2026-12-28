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

1. Luta's file watcher monitors `src/` across the application module and all transitive Gradle `ProjectDependency` modules (`30 ms` debounce), logs the modified `.kt` path, and triggers incremental compilation via the Gradle Tooling API daemon.
2. Vite pushes a custom WebSocket swap notification (`luta:hmr-update`) to the active browser tab.
3. The updated ES module is dynamically imported with a cache-busting query string and calls `ComposeViewport(...)` against the active `DomComposeOwner`.
4. **Tier-1 in-place update (plain `remember` + `rememberSaveable` preserved):** `DomComposeOwner.updateContent` atomically swaps the root composable lambda and increments an internal `staticCompositionLocalOf` generation token (`LocalLutaHmrGeneration`). Changing a static `CompositionLocal` propagates `providersInvalid = true` across the subtree and child subcompositions without destroying the `SlotTable`, so every composable—including zero-arg stateless wrappers—re-executes with the freshly loaded module while keeping plain `remember` and `rememberSaveable` state intact with **0 full page reloads**.
5. **Tier-2 automatic fallback (structural edits):** If recomposition throws during an HMR swap (for example, adding or removing a `@Composable` call in a way that shifts existing `SlotTable` slots, or altering a remembered class shape), `DomComposeOwner` catches the failure once and remounts cleanly via `SaveableStateRegistry`, preserving `rememberSaveable` values with **0 full page reloads**. Unrecoverable module import errors (logged with the underlying exception message to the browser console) and `hotRunWasm` rebuilds fall back to `window.location.reload()`.

Measured warm edit-to-DOM update with `0` browser reloads (Intel Mac, headless Chromium): **1.82 s** on minimal `samples/starter`, and **4.88 s – 6.89 s** (median **`5.66 s`**; `~120–170 ms` browser HMR swap after Kotlin/JS incremental linking) on the full Material 3 + Resources [`luta-starter`](https://github.com/aryapreetam/luta-starter) template — compared with `34.46 s` for upstream Canvas Wasm Webpack full-reload rebuilds (`~6×` faster) and `~2.6 s` for Desktop-only JVM Compose Hot Reload `1.0.0` (`hotRunJvm` on JBR 21, which does not exercise browser DOM/CSS/JS). Static Wasm serving via `wasmJsViteRun` starts Vite in `423 ms`.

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

Any composable annotated with `Modifier.testTag("login_button")` emits `data-testid="login_button"` directly onto its rendered HTML element, making Playwright, Cypress, and Parikshan selectors work against real light-DOM nodes (`[data-luta-viewport="true"]` with `shadowRoot === null`, dialogs marked with `data-luta-overlay="dialog"`, `role="dialog"`, and `aria-modal="true"`) without accessibility-tree workarounds.
