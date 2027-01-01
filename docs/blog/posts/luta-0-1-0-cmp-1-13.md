---
date: 2026-12-28
description: Luta 0.1.0 rebases onto Compose Multiplatform 1.13.0's ui-skiko SPI, verifies Kotlin 2.5.0 consumer apps, cuts shipped gzip payloads by 57.5% to 90.6% against CMP 1.13.0 Canvas, and adds RTL, insets, popstate back navigation, focus traversal, inline text metrics, and 3-browser CI.
categories:
  - Releases
  - Architecture
---

# Luta `0.1.0`: Compose Multiplatform `1.13.0`, Kotlin `2.5.0`, and Browser Runtime Updates

Luta `0.1.0` moves the zero-Skiko DOM web engine from Compose Multiplatform `1.10.1` to `1.13.0`. Core web artifacts compile on Kotlin `2.4.20` and run with both Kotlin `2.4.20` and Kotlin `2.5.0` consumer apps, with `0 B` `skiko.wasm` and `0` modifications outside `core/compose/ui/{ui,ui-graphics,ui-skiko}/src/webMain/`.

<!-- more -->

## Rebasing Onto CMP `1.13.0`'s `ui-skiko` SPI

In Compose Multiplatform `1.13.0`, JetBrains moved Skia bindings out of `compose:ui:ui-text` into a dedicated `compose:ui:ui-skiko` module backed by `PlatformTextRegistry`. Luta `0.1.0` follows that split:

- `luta-plugin` substitutes `ui`, `ui-graphics`, and `ui-skiko` (`io.github.aryapreetam.luta:*:0.1.0`) on web configurations.
- Upstream `org.jetbrains.compose.ui:ui-text:1.13.0`, `foundation`, and `material3` are left unmodified (`0` files changed).
- Core web KLibs stay on Kotlin `2.4.20` so published artifacts work for both Kotlin `2.4.20` and Kotlin `2.5.0` consumers without dropping `macos_x64` compatibility for `2.4.20` projects.

Because `0.1.0` targets Compose Multiplatform `1.13.*` only, `luta-plugin` fails fast with a `GradleException` when a web configuration resolves another Compose minor version (`1.10.x`, `1.11.x`, `1.12.x`, or `1.14.x`). Pass `-Pluta.allowComposeVersionMismatch=true` to downgrade that error to a warning while testing pre-release patches. Projects staying on Compose Multiplatform `1.10.1` can continue using Luta `0.0.3`.

---

## Measured Canvas vs. DOM (`CMP 1.13.0`, `Optimization.Safe`)

Shipped `.wasm` + `.js` executables (`gzip` level `6`, excluding `.js.map` and shared `composeResources/`) plus fresh Lighthouse `12.6.1` Desktop and `4x`-CPU Mobile INP measurements (`Starter` and `Playground` on Kotlin `2.4.20`; external apps on Kotlin `2.5.0`; `skiko.wasm` in CMP `1.13.0` Canvas is `7.07 MiB` raw / `2.93 MiB` gz):

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Reduction & Measured Web Vitals |
| :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `7.07 MiB` -> **`0 B`** | `9.36 MiB` (`3.58 MiB` gz) | **`983.1 KiB`** (`343.4 KiB` gz) | **`-90.6%`** gz · Desktop `100/100/96/90` · FCP `265 ms` vs `1,058 ms` |
| [`luta-starter`](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `7.07 MiB` -> **`0 B`** | `10.08 MiB` (`3.81 MiB` gz) | **`1.80 MiB`** (`623.8 KiB` gz) | **`-84.0%`** gz · Desktop `99/100/100/90` · INP `481.6 ms` vs `791.5 ms` (`-39.2%`) |
| Playground *(6-Card Foundation)* | `7.07 MiB` -> **`0 B`** | `10.20 MiB` (`3.85 MiB` gz) | **`1.81 MiB`** (`628.3 KiB` gz) | **`-84.0%`** gz · Desktop `96/88/96/90` · INP `326.0 ms` vs `776.5 ms` (`-58.0%`) |
| [`compose-material-3-gallery`](https://github.com/aryapreetam/compose-material-3-gallery) | `7.07 MiB` -> **`0 B`** | `13.32 MiB` (`4.68 MiB` gz) | **`5.00 MiB`** (`1.50 MiB` gz) | **`-68.1%`** gz · Desktop `72/70/96/90` · INP `772.6 ms` vs `2,029.5 ms` (`-61.9%`) |
| [`now-in-cmp`](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `7.07 MiB` -> **`0 B`** | `15.41 MiB` (`5.49 MiB` gz) | **`7.28 MiB`** (`2.33 MiB` gz) | **`-57.5%`** gz · Desktop `82/87/96/91` · INP `552.9 ms` vs `1,230.2 ms` (`-55.1%`) |

Three findings from the `0.1.0` benchmark pass:

1. **Zero layout shift on `Playground`:** Reading `LocalWindowInfo.current.containerSize.width` before Frame 1 fixed a `1024 px` initial-width reflow under CSS Flexbox/Grid, bringing `Playground` DOM `CLS` to **`0.0000`** on both Desktop (`Perf 96`) and Mobile (`Perf 60`).
2. **Real LCP on *Now in Android CMP*:** `now-in-cmp` DOM scored Desktop **`82 / 87 / 96 / 91`** (`LCP 2,020 ms`) compared with `NO_LCP` on Canvas. On *Playground* Canvas Desktop, Lighthouse recorded `LCP 4,511 ms` (`Perf 56`) solely from the light-DOM `<input type="date">` embedded via `HtmlElementView` (`06/12/2026`).
3. **Kotlin `2.5.0` binary size overhead:** Consumer apps compiled on Kotlin `2.5.0` currently produce larger `.wasm` binaries than `2.4.20` (`Starter` primary `.wasm` is `400.3 KiB` gz on `2.5.0` vs. `335.5 KiB` gz on `2.4.20`). Bundle pruning under `Optimization.Safe` is planned post-`0.1.0`.

---

## Six Browser Runtime Fixes in `0.1.0`

1. **`LayoutDirection.Rtl`:** `DomComposeOwner` tracks `LocalLayoutDirection` and `<html dir>` changes via a `MutationObserver` while keeping `rootContainer` physically `direction: ltr` so coordinate calculations stay invariant. `DomOwnedLayer` mirrors asymmetric `RoundedCornerShape` corners, `DomTextInputService` mirrors input alignment, and `DomParagraph` sets `dir="rtl"` with `unicode-bidi: isolate`.
2. **Browser Back (`popstate`) -> `NavigationEventDispatcher`:** `WebBackNavigationEventInput` maintains one sentinel history entry per active handler stack and routes `popstate` (and `Escape` fallbacks) through Compose's `NavigationEventDispatcher`. Dialogs and popups register on top of the same dispatcher so back presses dismiss the top overlay before popping routes.
3. **`PlatformWindowInsets`:** Implements `safeDrawing`, `safeGestures`, and `safeContent` on top of CMP `1.13.0`'s `WebWindowInsetsManager` (`enableBrowserWindowInsets = true`, `excluding(...)`, CSS `env(safe-area-inset-*)`, `VirtualKeyboard` API with `visualViewport` fallback, and value-change callbacks).
4. **Keyboard Focus Traversal (`Tab` / `Shift+Tab` / `Escape`):** `DomFocusController` implements `clearOwnerFocus`, `moveFocusInChildren`, and `getEmbeddedViewFocusRect` across Compose focusables and embedded `HtmlElementView` / `WebElementView` controls.
5. **Multiline `DomParagraph` & `InlineTextContent`:** Computes wrapped `LineMetrics`, `placeholderRects` (`<span data-luta-placeholder="true">` spacers with `\uFFFC` stripped), `getLineLeft`/`getLineStart`/`getLineEnd`/`getLineForOffset`, `getOffsetForPosition`, `getPathForRange`, and `getRangeForRect`, while preserving a fast path for single-line plain text.
6. **One-Time Dev-Mode Warnings:** `DomDevDiagnostics` emits a single `console.warn` per unsupported Canvas-only API (`Canvas.drawVertices`, `RuntimeShader.asComposeShader`, `ProgressiveBlurEffect`, `DragAndDropManager`) on localhost dev hosts pointing authors to `HtmlElementView` or `Engine.CANVAS`.

---

## Hardening, SRI Manifest, and 3-Browser CI

- **Light-DOM overlays:** `Dialog` and `Popup` emit `data-luta-overlay="dialog"|"popup"`, `role="dialog"`, and `aria-modal="true"` directly in light DOM (`shadowRoot === null`), matching `Parikshan` selector expectations without Shadow DOM traversal.
- **Optional SRI manifest (`luta-manifest.json`):** Set `luta { emitAssetManifest.set(true) }` (or pass `-Pluta.emitAssetManifest=true`) to write a POSIX-sorted `luta-manifest.json` (`schemaVersion: 1`, `algorithm: "sha384"`, `sizeBytes`, `sha256`, `integrity`) during `wasmJsViteDistribution`.
- **Modularized owner & decoupled tooling:** `DomComposeOwner.web.kt` dropped from `2,501` to `1,687` lines after extracting focus, input event, owned layer, semantics, and back-navigation files. `WasmBinaryValidator`, `AssetManifestGenerator`, `ViteConfigGenerator`, `ParityScriptGenerator`, and `EntryModuleResolver` have zero `org.gradle.api.*` imports.
- **Cross-browser CI:** Automated Playwright verification runs in GitHub Actions on `ubuntu-24.04` against Chromium (`js` + `wasmJs`), WebKit (`wasmJs`), and Firefox (`wasmJs`).

---

## Current Limitations

- **Gradle-only (`KTC-5949`):** Standalone Kotlin Toolchain / Amper is unsupported until it adds per-target dependency substitution and exclusions.
- **Kotlin `2.5.0` `KotlinBrowserBundler.NONE`:** Webpack-free opt-in bundling has not yet been tested against `luta-plugin`.
- **Canvas/WebGL-only APIs:** `drawVertices`, `RuntimeShader`, `ImageShader`, `ProgressiveBlurEffect`, `WebGLRenderTarget`, `dragAndDropManager`, and `ComposeUiTest` (`rootForTest`) remain unsupported on `Engine.DOM`.
- **SSR & route-level Wasm splitting:** Not included in `0.1.0`.
- **Mobile Safari QA:** Playwright WebKit runs in CI; physical iOS Safari `visualViewport` verification is still recommended before mobile releases.

Full documentation and version constraints live in [Known Limitations](../../reference/known-limitations.md) and [Benchmarks](../../reference/benchmarks.md). If you hit regressions on CMP `1.13.0` or Kotlin `2.5.0`, open an issue on [GitHub](https://github.com/aryapreetam/luta/issues).
