# Known Limitations & Capability Matrix (`0.1.0`)

This page documents Compose Multiplatform version coupling, Gradle/toolchain requirements, supported web capabilities, and audited runtime gaps in Luta `0.1.0`.

## 1. Compose Multiplatform Version Coupling (`1.13.0`)

Luta `0.1.0` compiles its `ui`, `ui-graphics`, and `ui-skiko` web artifacts against **Compose Multiplatform `1.13.0`** and **Kotlin `2.4.20`**, and is verified with both **Kotlin `2.4.20`** and **Kotlin `2.5.0`** consumer applications. Upstream `compose:ui:ui-text:1.13.0` is used unmodified via Compose's `PlatformTextRegistry` SPI.

- **Unsupported Compose Multiplatform versions:** `0.1.0` supports **`1.13.*` patch releases only**. Compose Multiplatform `1.10.x`, `1.11.x`, and `1.12.x` (as well as future minors such as `1.14.x`) are not supported in `0.1.0`. Projects staying on Compose Multiplatform `1.10.1` can continue using Luta `0.0.3` from Maven Central.
- **Fail-fast version guard:** `luta-plugin` inspects resolved `org.jetbrains.compose.{runtime,ui,foundation}` versions on web configurations and throws a `GradleException` on major.minor mismatch. Pass `-Pluta.allowComposeVersionMismatch=true` to downgrade the failure to a one-time warning when testing pre-release or patched builds.
- Standard UI, Foundation, and Material 3 applications on CMP `1.13.0` run with `Engine.DOM` without modifying `commonMain` code and can switch back to `Engine.CANVAS` at any time.

---

## 2. Toolchain & Bundler Limitations

| Area | Status | Details |
| :--- | :--- | :--- |
| **Standalone Kotlin Toolchain / Amper (`KTC-5949`)** | **Unsupported** | Luta `0.1.0` is **Gradle-only**. Standalone Kotlin Toolchain / Amper cannot host Luta until it supports per-target dependency substitution and granular exclusions ([`KTC-5949`](https://youtrack.jetbrains.com/issue/KTC-5949)). Core tooling generators (`ViteConfigGenerator`, `ParityScriptGenerator`, `WasmBinaryValidator`, `AssetManifestGenerator`, `EntryModuleResolver`) have zero `org.gradle.api.*` imports to ease future integration. |
| **Kotlin `2.5.0` `KotlinBrowserBundler.NONE`** | **Untested** | Verified on standard webpack (`wasmJsBrowserDistribution`) and Vite (`wasmJsViteDistribution`) builds. Kotlin `2.5.0`'s webpack-free `KotlinBrowserBundler.NONE` mode has not yet been tested against `luta-plugin`. |
| **Kotlin `2.5.0` parallel linkers** | **Memory caveat** | Large multi-module or parallel Kotlin `2.5.0` Wasm link tasks inside a `4G` JVM heap can stall; bound Gradle workers (`--max-workers=1 --no-parallel`) or raise `org.gradle.jvmargs` if needed. |
| **Incremental `wasmJs` dev rebuilds** | **Full reload** | `hotRunWasm` triggers a full page reload because WebAssembly modules cannot be hot-swapped without resetting linear memory. Use `hotRunJs` for in-place state-preserving edits during development. |

---

## 3. Capability Matrix (`0.1.0`)

Luta substitutes `compose:ui:{ui,ui-graphics,ui-skiko}` on `wasmJs` and `js` configurations while leaving upstream `compose:ui:ui-text`, `compose:foundation`, `compose:material3`, `components-resources`, Coil 3, Navigation 3, and lifecycle/viewmodel KLibs untouched (`0 B` `skiko.wasm`, `0` `<canvas>`).

### Layout, Containers & Window Environment

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Flexbox & Grid Mapping (`DomLayoutClassifier`)** | **Supported** | Classifies container children purely from numeric `LayoutNode` bounds and border insets into CSS `display: flex` (`row` / `column`), `display: grid` (`minmax(0, 1fr)` + `place-items`), or `position: absolute` (`translate3d`) fallback within `<= 0.1px` invariance and zero component-name sniffing. |
| **Nested Clips, Decoupled Shadows, `Dialog` & `Popup`** | **Supported** | Rounded and arbitrary SVG `<clipPath>` scopes, decoupled `<div data-luta-shadow>` layers, modal `Dialog`, and `Popup` overlays align with Compose `NodeCoordinator` bounds and render directly in light DOM (`data-luta-overlay="dialog"|"popup"`, `role="dialog"`, `aria-modal="true"`, `shadowRoot === null`). |
| **`WindowInsets` / `visualViewport` (`PlatformWindowInsets`)** | **Supported** | Implements `safeDrawing`, `safeGestures`, and `safeContent` on top of CMP `1.13.0`'s `WebWindowInsetsManager` (`enableBrowserWindowInsets = true`, `excluding(...)`, CSS `env(safe-area-inset-*)`, `VirtualKeyboard` API with `visualViewport` fallback, and value-change updates). `WindowInsetsRulers` animation remains unsupported; perform physical iOS Safari `visualViewport` checks before mobile releases. |
| **RTL Layout Direction (`LayoutDirection.Rtl`)** | **Supported** | Propagates dynamic `layoutDirection` via `LocalLayoutDirection` and a `MutationObserver` on `<html dir>` across `DomComposeOwner`, `DomOwnedLayer` (mirrored asymmetric `RoundedCornerShape`), `DomTextInputService`, and `DomParagraph` (`dir="rtl"`, `unicode-bidi: isolate`), while keeping physical `rootContainer` CSS coordinates `direction: ltr`. |

### Text, Fonts, Selection & Forms

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Custom Webfonts (`FontFace` API)** | **Supported** | `LoadedFont` and `Font(...)` overloads register font byte arrays via `document.fonts` (`preloadFont(Res.font.*)` and `Font(Res.font.*)`), including Indic/Devanagari glyph shaping. |
| **Text Selection, IME & Clipboard** | **Supported** | Static text enables native `user-select: text` while buttons/clickable surfaces keep `user-select: none`. Focused fields mount foreground `<input>` (`singleLine` / `type="password"`) or `<textarea>` controls with `spellcheck="false"` inside `innerTextField` bounds for OS/browser IMEs, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z`, and drag selection. |
| **`<form>`, `autocomplete` & `DomAutofillManager`** | **Supported** | Single-line inputs mount inside `<form data-luta-form="true" novalidate>`, intercept `submit` into `ImeAction` without page navigation, map all 36 `ContentType` flags plus `KeyboardType` fallbacks to HTML `autocomplete` tokens, and implement `AutofillManager.commit()` / `cancel()`. |
| **Multiline `Paragraph` Offsets & `InlineTextContent`** | **Supported** | `DomParagraph` computes wrapped `LineMetrics`, `placeholderRects` (`<span data-luta-placeholder="true">` spacers with `\uFFFC` stripped), `getLineLeft` / `getLineStart` / `getLineEnd` / `getLineForOffset`, `getOffsetForPosition`, `getPathForRange`, and `getRangeForRect` (preserving a fast path for single-line plain text). |

### Graphics, Canvas & Native DOM Interop

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Shapes, SVG Paths, Gradients & Filters** | **Supported** | `drawRect`/`drawRoundRect`/blur/opacity map to CSS; arbitrary `Path` drawing, `drawPoints`, `Path.iterator()`, `dashPathEffect`, `<linearGradient>`/`<radialGradient>`, and `ColorFilter` (`<feColorMatrix>`) map to inline `<svg>`. |
| **Images & Coil 3 / Skia Compat** | **Supported** | Browser-native PNG/JPEG/WebP/GIF/SVG rendering (`PurePngDecoder`, `org.jetbrains.skia.{Bitmap, Image, Canvas, Data, Codec, Surface, svg.SVGDOM}`), `Bitmap.asComposeImageBitmap()`, and `Canvas.nativeCanvas`. |
| **Native DOM Interop (`HtmlElementView` / `WebElementView`)** | **Supported** | Mounts real `HTMLElement` instances directly inside their Compose `LayoutNode` DOM host with coordinate, clip, z-order, and Compose lifecycle (`onReset`/`onRelease`) parity. |
| **`drawVertices`, `RuntimeShader`, `ImageShader`, `ProgressiveBlurEffect` & `WebGLRenderTarget`** | **Unsupported** | `Canvas.drawVertices`, `RuntimeShader.asComposeShader`, and `ProgressiveBlurEffect` emit a one-time dev-mode `console.warn` via `DomDevDiagnostics` (`Engine.DOM` has no WebGL framebuffer or Skia shader pipeline). `WebGLRenderTarget` (introduced in CMP `1.13.0`) is unavailable. Embed a native `<canvas>` via `HtmlElementView` / `WebElementView` or switch to `Engine.CANVAS`. |

### Input, Navigation, Accessibility & Testing

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Pointer Events, Synchronous Clicks & ARIA** | **Supported** | Dispatches `OnClick` semantics synchronously inside native browser click events (preserving transient user activation for popups/clipboard), and projects `role`, `aria-label`, `aria-checked`, `aria-selected`, `aria-disabled`, `aria-invalid`, `aria-live`, `aria-modal`, `data-luta-overlay`, and `data-testid` in light DOM. |
| **Keyboard `Tab` / `Shift+Tab` Focus Traversal** | **Supported** | `DomFocusController` implements `clearOwnerFocus`, `moveFocusInChildren`, `getEmbeddedViewFocusRect`, and `Tab` / `Shift+Tab` / `Escape` traversal across Compose focusables and embedded `HtmlElementView` / `WebElementView` controls. |
| **Browser History (`popstate`) / `BackHandler`** | **Supported** | `WebBackNavigationEventInput` bridges browser `popstate` events (using a single sentinel history entry per active handler stack) and `Escape` fallbacks into `NavigationEventDispatcher`, dismissing top dialogs/popups before route handlers without double-popping. |
| **Drag and Drop (`dragAndDropManager`)** | **Unsupported** | `DomComposeOwner.dragAndDropManager` emits a one-time dev-mode warning (`DomDevDiagnostics`) and does not initiate HTML5 Drag and Drop. Use `HtmlElementView` HTML5 drag-and-drop APIs or `Engine.CANVAS`. |
| **Compose UI Tests (`rootForTest` / `ComposeUiTest`)** | **Unsupported** | `DomComposeOwner.rootForTest` throws `IllegalStateException("RootForTest is not supported in DomComposeOwner")`, and `ComposeUiTest` (`runComposeUiTest`) has no `webMain` DOM implementation. Use `./gradlew verifyWebParity` and browser E2E tools (Playwright) for web UI verification. |

### Build, Optimization, Security & Verification

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Production Binary Safety (`Optimization.Safe` & `validateWasmBinary`)** | **Supported** | `Optimization.Safe` (default) strips `--fast-math` and `--traps-never-happen` to preserve IEEE 754 `Float`/`Double` semantics and runtime traps; `validateWasmBinary` checks Wasm bytecode, exports (`_start` and optional WasmGC `memory`), `*.import-object.mjs` symbol closure, and `0 B` Skiko artifacts before packaging. |
| **Subresource Integrity Manifest (`luta-manifest.json`)** | **Supported** | Opt-in via `luta { emitAssetManifest.set(true) }` or `-Pluta.emitAssetManifest=true` on `wasmJsViteDistribution`. Emits POSIX-sorted `luta-manifest.json` (`schemaVersion: 1`, `sizeBytes`, `sha256`, `integrity: "sha384-..."`). |
| **Cross-Browser Verification Matrix** | **Supported** | Automated Playwright checks run against **Chromium**, **WebKit**, and **Firefox** in CI (`scripts/verify-web-e2e.mjs --browsers chromium,webkit,firefox`). |
| **Strict Content Security Policy & Link Hardening** | **Supported** | Verified with `0` violations under `default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; object-src 'none';` (see [Security & CSP](security-csp.md)). `DomUriHandler` restricts `openUri(...)` to safe web schemes (`https:`, `http:`, `mailto:`, `tel:`, relative paths) with `noopener,noreferrer`. |
| **Automatic Cache Isolation (`KotlinJsIrLink`)** | **Supported** | Tracks the active `Engine` and core artifact version on `KotlinJsIrLink` tasks and automatically clears stale JS IR incremental cache directories when upgrading versions or toggling `Engine.DOM` ↔ `Engine.CANVAS`. |
| **Multi-Module HMR & Dev Server (`hotRunJs` / `hotRunWasm`)** | **Partial** | `hotRunJs` watches transitive `ProjectDependency` `src/` directories and swaps ES modules in place (`0` browser reloads; Tier-1 keeps `remember` + `rememberSaveable`, Tier-2 remounts via `SaveableStateRegistry` on structural `SlotTable` shifts). `hotRunWasm` triggers a full page reload after Wasm recompilation. |
| **Server-Side Rendering (SSR) & Route-Level Wasm Splitting** | **Unsupported** | Client-side rendering only in `0.1.0`; SSR/hydration and route-level splitting are planned post-`0.1.0` (see [Roadmap](../roadmap.md)). |

---

## 4. Switching Back to `Engine.CANVAS`

If an application requires SkSL/AGSL `RuntimeShader` programs, `Canvas.drawVertices`, `WebGLRenderTarget`, `ComposeUiTest` on Skiko, or pixel-identical Canvas rendering, switch back with zero `.kt` code changes:

```kotlin
luta {
  engine.set(Engine.CANVAS)
}
```

Or override on the command line for CI comparisons:

```bash
./gradlew wasmJsBrowserDistribution -Pluta.engine=CANVAS
```

Luta invalidates web resource copy tasks and `KotlinJsIrLink` incremental caches across `Engine.DOM` ↔ `Engine.CANVAS` switches. Run `./gradlew clean` the first time you apply Luta to a pre-existing web build directory if stale Skiko artifacts were copied manually.
