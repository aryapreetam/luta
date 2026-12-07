# Known Limitations

This page documents current constraints and supported capabilities in Luta `0.0.2`.

## 1. Compose Multiplatform Version Coupling (`1.10.1`)

Luta `0.0.2` compiles its `ui`, `ui-graphics`, and `ui-text` web artifacts against **Compose Multiplatform `1.10.1`** and **Kotlin `2.3.21`**.

- Most standard UI and Material 3 projects on this configuration run with `Engine.DOM` without modifying `commonMain` code, and can fall back to `Engine.CANVAS` at any time.
- Applying Luta `0.0.2` to a project using a different Compose Multiplatform minor version logs a warning during dependency resolution and may fail to link against upstream `runtime` / `foundation` KLibs.
- Support for newer releases (such as Kotlin `2.5` and Compose Multiplatform `1.13`) will follow based on developer demand.

## 2. Supported Compatibility & Web Primitives (`0.0.2`)

Luta substitutes `compose:ui:{ui,ui-graphics,ui-text}` while keeping upstream `compose:foundation`, `compose:material3`, `components-resources`, Coil 3, Navigation 3, and lifecycle/viewmodel KLibs untouched (`0 B` `skiko.wasm`, `0` `<canvas>`):

- **Foundation & Text Input:** Pure-Kotlin `org.jetbrains.skiko.{OS, hostOs}`, `BreakIterator` (`Intl.Segmenter`), `CharProperties`, and `Picture`/`PictureRecorder` (`DragAndDropSource`).
- **Custom Webfonts:** `LoadedFont` + `Font(...)` overloads backed by the W3C CSS `FontFace` API (`document.fonts`), supporting `preloadFont(Res.font.*)` and `Font(Res.font.*)` (including Indic/Devanagari scripts).
- **Native DOM Interop:** `androidx.compose.ui.viewinterop.WebElementView` mounts real `HTMLElement` instances directly inside their Compose `LayoutNode` DOM host with coordinate, clip, z-order, and lifecycle parity.
- **Images, Vectors & Coil 3:** Browser-native PNG/JPEG/WebP/GIF/SVG rendering (`PurePngDecoder`, `org.jetbrains.skia.{Bitmap, Image, Canvas, Data, Codec, Surface, svg.SVGDOM}`), `Bitmap.asComposeImageBitmap()`, `Canvas.nativeCanvas`, and SVG `<linearGradient>` / `<radialGradient>` fills.
- **Effects & Accessibility:** `Modifier.blur` / `BlurEffect` (CSS `filter: blur()`), `ColorFilter.colorMatrix` & `LightingColorFilter` (sRGB SVG `<feColorMatrix>`), `PathEffect.dashPathEffect` (SVG `stroke-dasharray`), `Canvas.drawPoints` / `drawRawPoints`, `Path.iterator()`, and W3C ARIA projection (`role`, `aria-label`, `aria-checked`, `aria-selected`, `aria-disabled`, `aria-invalid`, `aria-live`).

## 3. Custom Pixel Shaders, AGSL/RuntimeShader, and Heavy Immediate-Mode 2D/3D Canvas

`Engine.DOM` targets standard UI layouts, Material 3, text, forms, images, vector drawables, SVG gradients/filters, and DOM interop. Custom SkSL/AGSL `RuntimeShader` programs, `ImageShader` tiling, `Canvas.drawVertices`, and heavy frame-by-frame immediate-mode 2D/3D Canvas games are outside its scope.

For screens or apps that require full Skia WebGL rendering, switch back at any time with zero `.kt` code changes:

```kotlin
luta {
  engine.set(Engine.CANVAS)
}
```

Run `./gradlew clean` after switching engines (`Engine.DOM` ↔ `Engine.CANVAS`), and the first time you apply Luta to a project that was already built for web. This clears cached Skiko runtime files and Kotlin/JS IR caches left over from the previous engine.

## 4. Coordinate-Based DOM Positioning (Pre-Phase 2)

In `0.0.2`, `DomComposeOwner` positions elements using Compose `NodeCoordinator` bounds translated to `transform: translate3d(x, y, 0px)` with incremental dirty-node reconciliation.

- Browser zoom scales layout via Compose constraints rather than native CSS Flexbox text reflow.
- Native CSS Flexbox / Grid mapping for `Row`, `Column`, and `Box` is planned for Phase 2 (see [Roadmap](../roadmap.md)).

## 5. Wasm Hot Reload vs JS In-Place Swap

- `hotRunJs` performs two-tier in-place ES module swaps with `0` browser reloads: Tier-1 keeps the `Composition` alive via a static generation `CompositionLocal` (preserving both plain `remember` and `rememberSaveable` across value, style, and layout edits), and Tier-2 falls back automatically to a `SaveableStateRegistry` remount if a structural composable edit shifts `SlotTable` slots (preserving `rememberSaveable`, still `0` reloads).
- `hotRunWasm` performs a full browser reload after Wasm recompilation because WebAssembly modules cannot be hot-swapped in place without resetting linear memory.

## 6. Web Selection, Password Autofill, and Link Hardening

- **Text Selection & Clipboard:** Non-interactive text nodes allow native browser selection (`user-select: text`) and copy (`Cmd/Ctrl+C`), while buttons and clickable surfaces keep `user-select: none`. Focused text fields mount foreground `<input>` / `<textarea>` controls with `spellcheck="false"` inside `innerTextField` bounds so `Cmd/Ctrl+A/C/X/V/Z`, OS IMEs, Google Input Tools (via a native `.value` property observer), mouse drag-selection, and context menus run natively in the browser. Single-line `BasicTextField`, Material 3 `TextField`, and `OutlinedTextField` flows are verified in automated Playwright and Chrome runs; dedicated automated test suites for multiline `<textarea>`, `type="password"`, `readOnly`, and `Dialog`-hosted inputs are scheduled for `0.0.3`.
- **Password Input & Form Submission:** Focused single-line password fields (`KeyboardType.Password`, `KeyboardType.NumberPassword`, or `SemanticsProperties.Password`) emit foreground `<input type="password">` elements. Native `<form>` submission hooks and `autocomplete` token mapping are scheduled for Phase 2.
- **External Links & Security:** `DomUriHandler` restricts `openUri(...)` to safe web schemes (`https:`, `http:`, `mailto:`, `tel:`, or relative paths) and opens external tabs with `noopener,noreferrer`. Luta requires no `unsafe-eval` JavaScript code generation (only standard browser `wasm-unsafe-eval` / WebAssembly instantiation in strict Content Security Policies).
