# Roadmap

## Shipped (`v0.0.1` – `v0.0.3`)

- **Zero-Skiko `webMain` Compose UI engine (`ui`, `ui-graphics`, `ui-text`):** Published to Maven Central for `wasmJs` and `js` (Compose Multiplatform `1.10.1`, Kotlin `2.3.21`), with `0` edits outside `core/compose/ui/*/src/webMain/`.
- **Native HTML DOM & Phase 2 CSS Flexbox/Grid:** Geometric `DomLayoutClassifier` mapping container bounds directly to `display: flex` and `display: grid` (`<= 0.1px` `translate3d` fallback), inline SVG paths/gradients/filters, `<clipPath>` scopes, decoupled elevation shadows, `WebElementView` DOM mounting, W3C `FontFace` loading, synchronous click dispatch, `user-select: text`, W3C ARIA projection, `DomUriHandler`, and `data-testid`.
- **Forms, `autocomplete` & OS/Extension IME:** Foreground `<input>` (`singleLine` / `type="password"` inside `<form data-luta-form="true" novalidate>`) and `<textarea>` controls inside `innerTextField` bounds supporting OS IMEs, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z`, `DomAutofillManager`, and 36 `ContentType` HTML `autocomplete` tokens.
- **Gradle Plugin (`0.0.3`) & Production Safety:** Strict web-only scoping, `Engine.DOM` / `Engine.CANVAS` toggle, `Optimization.Safe` (default IEEE 754 + trap-preserving Binaryen policy) vs. `Optimization.Aggressive`, `validateWasmBinary` Node V8 closure/Zero-Skiko gate, automatic `KotlinJsIrLink` cache isolation across version/engine switches, multi-module `hotRunJs` HMR (`Remember` + `SaveableStateRegistry` + transitive `ProjectDependency` watching), `wasmJsViteDistribution`, and `verifyWebParity`.

---

## Validation Status

### Automated 3-App Downstream Regression Gate (`0.0.3`)
- Verified `luta-starter`, `compose-material-3-gallery`, and `now-in-cmp` on `0.0.3` with `0 B` `skiko.wasm`, `0` `<canvas>`, `0` `IrLinkageError`s, and `validateWasmBinary` `PASS`. See [Benchmarks](reference/benchmarks.md) and [Known Limitations](reference/known-limitations.md).

### Near-Term Web App Completeness (`0.0.4`)
- Dynamic `LayoutDirection.Rtl` propagation (including `<html dir="rtl">` and RTL drawers), `window.visualViewport` / safe-area `WindowInsets` (`imePadding()`), browser `popstate` -> `BackHandler` wiring, `Tab`/`Shift+Tab` keyboard focus traversal across Compose nodes and `WebElementView`, `Paragraph.web.kt` inline/multiline queries, and Playwright **WebKit + Firefox** CI checks alongside Chromium.

### Upstream Baseline Alignment (`0.1.0`)
- Rebase `core/` onto Compose Multiplatform `1.13.0` (`Kotlin 2.4.20` KLibs verified across `2.4.20` and `2.5.0` consumer builds, `HtmlElementView` + `FocusGroupNode` wiring, and `KotlinBrowserBundler.NONE` / Build Tools API plugin support).

### Phase 3: `$0` Edge/SSG-First SSR, Hydration & Route Splitting
- Headless `webMain` `ServerDomComposeOwner` supporting static SSG and Edge/CDN `fetch` workers (`LutaHead`, `rememberSsrData` / `__LUTA_STATE__`, `ClientOnly` boundaries, optional Ktor JVM adapter) with in-place `[data-luta-node]` DOM hydration (`CLS = 0.00`), paired with lean public SSR entrypoints / Vite JS chunk splitting ahead of runtime Wasm module splitting, sub-`1.5 s` `hotRunJs`, and Engine Bundle Pruning toward `< 100 KiB`.
