# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.1] - 2027-01-01

### Fixed
- **Mobile touch & scrolling:** Fixed unresponsive touch scrolling, tap accuracy, sticky touch hover, full-viewport tap highlights, and accidental text selection on touchscreens.
- **Mobile viewport & PWA insets:** Fixed bottom navigation bars being clipped during mobile browser toolbar/keyboard transitions and automatically activated safe-area insets for `viewport-fit=cover` and standalone PWAs.
- **Animations & frame rate:** Fixed `Modifier.animateItem()` and explicit `GraphicsLayer` animations freezing at `opacity: 0`, and eliminated full-tree redraws that slowed animated indicators (e.g., loading spinners) on mobile.
- **Hit-testing, dialogs & images:** Prevented scrolled-off clipped items from stealing taps behind app bars, fixed modal `Dialog` backdrop ghost taps and keyboard/wheel leaks, and fixed `ContentScale.Crop` image clipping.
- **Mobile IME & strict CSP fonts:** Prevented iOS Safari `< 16px` input auto-zoom, improved Android virtual keyboard deletion/replacement, and switched webfont loading to strict-CSP-safe `Uint8Array` buffers.

### Added
- **Rich text & clipping:** Support for `AnnotatedString` `SpanStyle` / `LinkAnnotation` runs, gradient `Brush` text, and general `ClipOp.Difference` clipping.
- **Platform runtime & PWA docs:** Added `LocalLifecycleOwner`, floating text toolbar (`LocalTextToolbar`), haptic feedback, `prefers-reduced-motion`, `Modifier.keepScreenOn`, and the [Mobile Web & PWA guide](docs/guides/pwa.md).

## [0.1.0] - 2026-12-28

### Changed
- **Compose Multiplatform `1.13.0` baseline (breaking):** Upgraded web engine target from CMP `1.10.1` to **`1.13.0`**. Core web KLibs compile on Kotlin `2.4.20` and run with both Kotlin `2.4.20` and Kotlin `2.5.0` apps (`1.10.x`–`1.12.x` are unsupported in `0.1.0`; stay on `0.0.3` for `1.10.1`).
- **SPI module split:** Substituted web modules changed from `{ui, ui-graphics, ui-text}` to **`{ui, ui-graphics, ui-skiko}`**; upstream `compose:ui:ui-text:1.13.0` is now used unmodified via `PlatformTextRegistry`.

### Added
- **Browser runtime completeness:**
  - Dynamic `LayoutDirection.Rtl` support (`LocalLayoutDirection`, `<html dir>` observer, mirrored `RoundedCornerShape`, `dir="rtl"` text spans).
  - Browser `popstate` back navigation wired to `NavigationEventDispatcher` (with `Dialog`/`Popup` LIFO dismissal and `Escape` fallback).
  - `PlatformWindowInsets` (`safeDrawing`, `safeGestures`, `safeContent`, `ime`) over CMP `1.13.0`'s `WebWindowInsetsManager`.
  - Keyboard `Tab` / `Shift+Tab` / `Escape` focus traversal across Compose nodes and `HtmlElementView` / `WebElementView`.
  - Multiline `Paragraph` layout queries and `InlineTextContent` (`placeholderRects`) support.
  - Light-DOM overlay attributes on `Dialog` and `Popup` (`data-luta-overlay`, `role="dialog"`, `aria-modal="true"`) and one-time dev-mode warnings for unsupported Canvas-only APIs (`drawVertices`, `RuntimeShader`, `ProgressiveBlurEffect`, `DragAndDropManager`).
- **Gradle plugin (`luta-plugin`):**
  - Fail-fast CMP `1.13.*` minor-version mismatch check (overrideable via `-Pluta.allowComposeVersionMismatch=true`).
  - Optional `luta-manifest.json` SHA-256 + SHA-384 SRI output on `wasmJsViteDistribution` (`luta { emitAssetManifest.set(true) }` or `-Pluta.emitAssetManifest=true`).

## [0.0.3] - 2026-12-09

### Added
- **Core Web Engine:**
  - `DomLayoutClassifier` mapping placed Compose child geometry (`<= 0.1px` tolerance) to native CSS Flexbox (`display: flex`) and Grid (`display: grid`) containers, with `translate3d` fallback for overlapping or transformed layers.
  - Native `<form data-luta-form="true" novalidate>` wrapper for focused single-line inputs, HTML `autocomplete` attribute mapping across 36 `ContentType` flags (plus `KeyboardType` fallbacks), and `DomAutofillManager` (`commit()` / `cancel()`).
- **Gradle Plugin:**
  - `luta.optimization` policy (`Optimization.Safe` default, stripping `--fast-math`, `-ffm`, `--traps-never-happen`, and `-tnh` from Binaryen; `Optimization.Aggressive` opt-in), overrideable via `-Pluta.optimization=Safe|Aggressive`.
  - `validateWasmBinary` Node V8 verification gate checking `WebAssembly.validate`, `memory`/`_start` exports, `*.import-object.mjs` closure, and zero Skiko artifacts/imports before `wasmJsBrowserDistribution` / `wasmJsViteDistribution`.
  - `verifyWebParity` headless Chromium gate comparing `js` vs. `wasmJs` DOM trees, bounding rects, computed CSS styles, ARIA attributes, and rendered pixels.
  - Multi-module `hotRunJs` / `hotRunWasm` watching across transitive Gradle `ProjectDependency` `src/` trees, plus automatic `KotlinJsIrLink` incremental cache invalidation across engine/version changes.
- **Verification & Docs:**
  - Added `:tests:web-e2e` and `scripts/verify-web-e2e.mjs` covering Playground interactions, Input Matrix checks, strict CSP verification (`:samples:starter`), and Binaryen `Optimization.Safe` IEEE 754 + Web Crypto compliance (`--phase2 --prod-wasm`).
  - Published architectural comparison, Core Web Vitals benchmarks, CSP guide, `0.0.3` Capability Matrix, and `llms.txt`.

### Changed
- Removed `Cross-Origin-Opener-Policy` and `Cross-Origin-Embedder-Policy: require-corp` headers from generated Vite dev server configs (`hotRunJs`, `hotRunWasm`, `wasmJsViteRun`) while keeping `Cache-Control: no-cache`, aligning dev servers with production Vite builds and avoiding cross-origin asset/embed blocks.

### Fixed
- Scoped local init scripts to root Gradle builds (`gradle.parent == null`), fixed `luta-font-*` normalization in `ParityScriptGenerator`, and replaced experimental Kotlin string literals so `luta-plugin` remains compatible with Gradle `8.14+` consumers.

## [0.0.2] - 2026-12-07

### Added
- **Core Web Engine:**
  - `WebElementView` native `HTMLElement` interop inside Compose layout bounds (preserving clip and z-order stacking under Compose dialogs).
  - W3C CSS `FontFace` webfont loading (`Font(Res.font.*)` / `preloadFont`), including Devanagari and other non-Latin scripts.
  - Pure-Kotlin compatibility layer (`hostOs`, `BreakIterator`, `CharProperties`, `Bitmap`/`Image`/`Codec`/`SVGDOM`, PNG/JPEG/WebP/GIF decoding) so upstream `foundation`, `material3`, and Coil 3 run without Skiko.
  - Gradient fills (`linearGradient` / `radialGradient`), sRGB color matrix filters, CSS blur, dashed strokes, `DefaultOwners` (`Lifecycle`, `ViewModelStore`, `NavigationEventDispatcher`), and W3C ARIA projection (`role`, `aria-label`, `aria-checked`, `aria-selected`, `aria-disabled`, `aria-invalid`, `aria-live`).
- **Gradle Plugin:**
  - `-Pluta.engine=DOM|CANVAS` CLI override to switch engines without modifying `build.gradle.kts`, with automatic stale Skiko file cleanup on engine switch.
  - Vite KGP `node_modules` alias resolution, `composeResources` syncing into Vite `publicDir`, and `webMain` `index.html` fallback.
- **Samples:**
  - Replaced `samples/demo` with `:samples:playground` (6-card responsive demo covering IME/Google Input Tools, `Cmd/Ctrl+F` search, inline vector gradients, ARIA controls, and `WebElementView` + `Dialog` stacking).

### Changed
- Upgraded `hotRunJs` in-place HMR to preserve plain `remember` state in addition to `rememberSaveable` across value, styling, and layout edits (falling back automatically to `SaveableStateRegistry` remount on structural slot shifts).
- Extended Vite dev IPC `/recompile` timeout to `180 s` for larger Material 3 `hotRunWasm` rebuilds.

### Fixed
- Fixed frame drops during Compose layout and `GraphicsLayer` transitions by isolating layer redraws from full-subtree repaints, translating decoupled shadow elements directly, and creating clip/transform SVG containers lazily.
- Fixed Google Input Tools and OS IME sync in Material 3 `TextField` / `OutlinedTextField` (visible foreground `<input>`/`<textarea>` inside `innerTextField` bounds, native `.value` observer, typing race guard during floating-label animations, and native `Cmd/Ctrl+A/C/X/V/Z` clipboard/undo handling).
- Fixed `Shadow.None` static text-weight shift, static text selection collapse on outside click, sub-`1.33dp` elevation shadow clamping, `WindowInfoImpl` resize sync, nested `Popup` / `Dialog` positioning, and `DomUriHandler` scheme filtering (`noopener,noreferrer`).

## [0.0.1] - 2026-11-28

Initial release of Luta's native HTML DOM rendering engine and Gradle plugin for JetBrains Compose Multiplatform on Web (`wasmJs` and `js`).

### Added
- **Core Web Engine (`io.github.aryapreetam.luta:{ui,ui-graphics,ui-text}`):**
  - Renders `commonMain` Compose UI to native HTML DOM elements instead of Skia `<canvas>` (`0 B` `skiko.wasm`).
  - Supports CSS background/border-radius rendering, SVG vector paths and clipping, decoupled elevation shadows, synchronous click dispatch, basic `<input>` focus with IME tracking, `data-testid` from `Modifier.testTag`, and `SaveableStateRegistry` persistence across hot reloads.
- **Gradle Plugin (`io.github.aryapreetam.luta`):**
  - Web-only dependency substitution and Skiko exclusion with `luta { engine.set(Engine.DOM | Engine.CANVAS) }`, leaving Android, iOS, and Desktop targets untouched.
  - `devServer { reloadMode; port; viteVersion }` DSL and Vite 8 tasks (`hotRunJs` in-place JS swap, `hotRunWasm`, `wasmJsViteRun`, `wasmJsViteDistribution`) with Gradle Configuration Cache support.

### Scope & Limitations
- Targets Compose Multiplatform `1.10.1` (Kotlin `2.3.21`, JDK 17+).
- `ReloadMode.HMR` in-place swap applies to `hotRunJs`; `hotRunWasm` performs a full browser reload on recompile.
- Custom `Canvas` / `Shader` / `RenderEffect` pipelines are outside `Engine.DOM` scope; set `engine.set(Engine.CANVAS)` to use Skiko.
