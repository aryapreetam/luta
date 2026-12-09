# Known Limitations & Capability Matrix (`0.0.3`)

This page documents Compose Multiplatform version coupling, supported web capabilities, and audited runtime gaps in Luta `0.0.3`.

## 1. Compose Multiplatform Version Coupling (`1.10.1`)

Luta `0.0.3` compiles its `ui`, `ui-graphics`, and `ui-text` web artifacts against **Compose Multiplatform `1.10.1`** and **Kotlin `2.3.21`**.

- Standard UI, Foundation, and Material 3 applications on this configuration run with `Engine.DOM` without modifying `commonMain` code and can switch back to `Engine.CANVAS` at any time.
- Applying Luta `0.0.3` to a project using a different Compose Multiplatform version logs a warning during dependency resolution and can fail to link against upstream `runtime` or `foundation` KLibs.
- Compose Multiplatform `1.13` and Kotlin `2.5` are **not** supported in `0.0.3`; alignment is planned for [`0.1.0`](../roadmap.md#upstream-baseline-alignment-010).

---

## 2. Capability Matrix (`0.0.3`)

Luta substitutes `compose:ui:{ui,ui-graphics,ui-text}` on `wasmJs` and `js` configurations while leaving upstream `compose:foundation`, `compose:material3`, `components-resources`, Coil 3, Navigation 3, and lifecycle/viewmodel KLibs untouched (`0 B` `skiko.wasm`, `0` `<canvas>`).

### Layout, Containers & Window Environment

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Flexbox & Grid Mapping (`DomLayoutClassifier`)** | **Supported** | Classifies container children purely from numeric `LayoutNode` bounds and border insets into CSS `display: flex` (`row` / `column`), `display: grid` (`minmax(0, 1fr)` + `place-items`), or `position: absolute` (`translate3d`) fallback within `<= 0.1px` invariance and zero component-name sniffing. |
| **Nested Clips, Decoupled Shadows, `Dialog` & `Popup`** | **Supported** | Rounded and arbitrary SVG `<clipPath>` scopes, decoupled `<div data-luta-shadow>` layers, modal `Dialog`, and `Popup` overlays stay aligned with Compose `NodeCoordinator` bounds. |
| **`WindowInsets` / `visualViewport` (`PlatformWindowInsets`)** | **Unsupported** | `LocalPlatformWindowInsets` returns `EmptyPlatformWindowInsets` (`PlatformInsets.Zero`), and `WindowInsetsRulers` returns `NoWindowInsetsAnimation`. `window.visualViewport` keyboard resizing and CSS `env(safe-area-inset-*)` values are not wired yet (`imePadding()` and `safeDrawingPadding()` evaluate to `0`). |
| **RTL Layout Direction (`LayoutDirection.Rtl`)** | **Unsupported** | `DomComposeOwner.layoutDirection` and `DomGraphicsLayer` hardcode `LayoutDirection.Ltr`, and `Paragraph.web.kt` returns `ResolvedTextDirection.Ltr`. Automatic `<html dir="rtl">` detection is not implemented. |

### Text, Fonts, Selection & Forms

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Custom Webfonts (`FontFace` API)** | **Supported** | `LoadedFont` and `Font(...)` overloads register font byte arrays via `document.fonts` (`preloadFont(Res.font.*)` and `Font(Res.font.*)`), including Indic/Devanagari glyph shaping. |
| **Text Selection, IME & Clipboard** | **Supported** | Static text enables native `user-select: text` while buttons/clickable surfaces keep `user-select: none`. Focused fields mount foreground `<input>` (`singleLine` / `type="password"`) or `<textarea>` controls with `spellcheck="false"` inside `innerTextField` bounds for OS/browser IMEs, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z`, and drag selection. |
| **`<form>`, `autocomplete` & `DomAutofillManager`** | **Supported** | Single-line inputs mount inside `<form data-luta-form="true" novalidate>`, intercept `submit` into `ImeAction` without page navigation, map all 36 `ContentType` flags plus `KeyboardType` fallbacks to HTML `autocomplete` tokens, and implement `AutofillManager.commit()` / `cancel()`. |
| **Multiline `Paragraph` Offsets & `InlineTextContent`** | **Partial** | Single-line/wrapped block measurements (`width`, `height`, `lineCount`), `getCursorRect`, `getHorizontalPosition`, `getOffsetForPosition`, `getWordBoundary`, and `getLineForVerticalPosition` use the cached offscreen DOM probe (`div[data-luta-text-probe]`). `placeholderRects` returns `emptyList()` (blocking `Text(inlineContent = ...)`), and `getLineLeft`, `getLineStart`, `getLineEnd`, `getLineForOffset`, and `getRangeForRect` return single-line approximations rather than per-line wrapping offsets. |

### Graphics, Canvas & Native DOM Interop

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Shapes, SVG Paths, Gradients & Filters** | **Supported** | `drawRect`/`drawRoundRect`/blur/opacity map to CSS; arbitrary `Path` drawing, `drawPoints`, `Path.iterator()`, `dashPathEffect`, `<linearGradient>`/`<radialGradient>`, and `ColorFilter` (`<feColorMatrix>`) map to inline `<svg>`. |
| **Images & Coil 3 / Skia Compat** | **Supported** | Browser-native PNG/JPEG/WebP/GIF/SVG rendering (`PurePngDecoder`, `org.jetbrains.skia.{Bitmap, Image, Canvas, Data, Codec, Surface, svg.SVGDOM}`), `Bitmap.asComposeImageBitmap()`, and `Canvas.nativeCanvas`. |
| **Native DOM Interop (`WebElementView`)** | **Supported** | `androidx.compose.ui.viewinterop.WebElementView` mounts real `HTMLElement` instances directly inside their Compose `LayoutNode` DOM host with coordinate, clip, z-order, and Compose lifecycle (`onReset`/`onRelease`) parity. |
| **`drawVertices`, `RuntimeShader`, `ImageShader` & `WebGLRenderTarget`** | **Unsupported** | `Canvas.drawVertices` is a no-op, `ActualImageShader` / `ActualCompositeShader` are stubs, custom SkSL/AGSL `RuntimeShader` programs are out of scope for `Engine.DOM`, and Compose Multiplatform `1.13` `WebGLRenderTarget` is unavailable. Embed a native `<canvas>` via `WebElementView` or switch to `Engine.CANVAS`. |

### Input, Navigation, Accessibility & Testing

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Pointer Events, Synchronous Clicks & ARIA** | **Supported** | Dispatches `OnClick` semantics synchronously inside native browser click events (preserving transient user activation for popups/clipboard), and projects `role`, `aria-label`, `aria-checked`, `aria-selected`, `aria-disabled`, `aria-invalid`, `aria-live`, and `data-testid`. |
| **Keyboard `Tab` / `Shift+Tab` Focus Traversal** | **Partial** | `DomComposeOwner.platformFocusOwner.requestOwnerFocus` returns `true` and forwards keyboard events to focused nodes/inputs, but `moveFocusInChildren`, `clearOwnerFocus`, and `getEmbeddedViewFocusRect` are stubs. Programmatic `Tab` / `Shift+Tab` traversal across Compose focusables and embedded `WebElementView` controls is not wired yet. |
| **Browser History (`popstate`) / `BackHandler`** | **Partial** | `DomComposeOwner` provides `NavigationEventDispatcherOwner` to the composition, but browser `window` `popstate` events are not yet hooked to `NavigationEventDispatcher`. |
| **Drag and Drop (`dragAndDropManager`)** | **Unsupported** | `DomComposeOwner.dragAndDropManager` is a no-op stub (`requestDragAndDropTransfer` and `registerTargetInterest` do not initiate HTML5 Drag and Drop). |
| **Compose UI Tests (`rootForTest` / `ComposeUiTest`)** | **Unsupported** | `DomComposeOwner.rootForTest` throws `IllegalStateException("RootForTest is not supported in DomComposeOwner")`, and `ComposeUiTest` (`runComposeUiTest`) has no `webMain` DOM implementation. Use `./gradlew verifyWebParity` and browser E2E tools (Playwright) for web UI verification. |

### Build, Optimization, Security & DevEx

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Production Binary Safety (`Optimization.Safe` & `validateWasmBinary`)** | **Supported** | `Optimization.Safe` (default) strips `--fast-math` and `--traps-never-happen` to preserve IEEE 754 `Float`/`Double` semantics and runtime traps; `validateWasmBinary` checks Wasm bytecode, exports (`memory`, `_start`), `*.import-object.mjs` symbol closure, and `0 B` Skiko artifacts before packaging. |
| **Strict Content Security Policy & Link Hardening** | **Supported** | Verified with `0` violations under `default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; object-src 'none';` (see [Security & CSP](security-csp.md)). `DomUriHandler` restricts `openUri(...)` to safe web schemes (`https:`, `http:`, `mailto:`, `tel:`, relative paths) with `noopener,noreferrer`. |
| **Automatic Cache Isolation (`KotlinJsIrLink`)** | **Supported** | Luta tracks the active `Engine` and core artifact version on `KotlinJsIrLink` tasks and automatically clears stale JS IR incremental cache directories when upgrading versions or toggling `Engine.DOM` ↔ `Engine.CANVAS`. |
| **Multi-Module HMR & Dev Server (`hotRunJs` / `hotRunWasm`)** | **Partial** | `hotRunJs` watches transitive `ProjectDependency` `src/` directories and swaps ES modules in place (`0` browser reloads; Tier-1 keeps `remember` + `rememberSaveable`, Tier-2 remounts via `SaveableStateRegistry` on structural `SlotTable` shifts). `hotRunWasm` triggers a full browser reload after Wasm recompilation because WebAssembly modules cannot be hot-swapped without resetting linear memory. |

---

## 3. Switching Back to `Engine.CANVAS`

If an application requires SkSL/AGSL `RuntimeShader` programs, `Canvas.drawVertices`, `ComposeUiTest` on Skiko, or pixel-identical Canvas rendering, switch back with zero `.kt` code changes:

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
