# Known Limitations & Capability Matrix (`0.1.1`)

This page documents Compose Multiplatform version coupling, Gradle/toolchain requirements, supported web capabilities, and audited runtime gaps in Luta `0.1.1`.

## 1. Compose Multiplatform Version Coupling (`1.13.0`)

Luta `0.1.1` compiles its `ui`, `ui-graphics`, and `ui-skiko` web artifacts against **Compose Multiplatform `1.13.0`** and **Kotlin `2.4.20`**, and is verified with both **Kotlin `2.4.20`** and **Kotlin `2.5.0`** consumer applications. Upstream `compose:ui:ui-text:1.13.0` is used unmodified via Compose's `PlatformTextRegistry` SPI.

- **Unsupported Compose Multiplatform versions:** `0.1.x` supports **`1.13.*` patch releases only**. Compose Multiplatform `1.10.x`, `1.11.x`, and `1.12.x` (as well as future minors such as `1.14.x`) are not supported in `0.1.x`. Projects staying on Compose Multiplatform `1.10.1` can continue using Luta `0.0.3` from Maven Central.
- **Fail-fast version guard:** `luta-plugin` inspects resolved `org.jetbrains.compose.{runtime,ui,foundation}` versions on web configurations and throws a `GradleException` on major.minor mismatch. Pass `-Pluta.allowComposeVersionMismatch=true` to downgrade the failure to a one-time warning when testing pre-release or patched builds.
- Standard UI, Foundation, and Material 3 applications on CMP `1.13.0` run with `Engine.DOM` without modifying `commonMain` code and can switch back to `Engine.CANVAS` at any time.

---

## 2. Toolchain & Bundler Limitations

| Area | Status | Details |
| :--- | :--- | :--- |
| **Standalone Kotlin Toolchain / Amper (`KTC-5949`)** | **Unsupported** | Luta `0.1.1` is **Gradle-only**. Standalone Kotlin Toolchain / Amper cannot host Luta until it supports per-target dependency substitution and granular exclusions ([`KTC-5949`](https://youtrack.jetbrains.com/issue/KTC-5949)). Core tooling generators (`ViteConfigGenerator`, `ParityScriptGenerator`, `WasmBinaryValidator`, `AssetManifestGenerator`, `EntryModuleResolver`) have zero `org.gradle.api.*` imports to ease future integration. |
| **Kotlin `2.5.0` `KotlinBrowserBundler.NONE`** | **Untested** | Verified on standard webpack (`wasmJsBrowserDistribution`) and Vite (`wasmJsViteDistribution`) builds. Kotlin `2.5.0`'s webpack-free `KotlinBrowserBundler.NONE` mode has not yet been tested against `luta-plugin`. |
| **Kotlin `2.5.0` parallel linkers** | **Memory caveat** | Large multi-module or parallel Kotlin `2.5.0` Wasm link tasks inside a `4G` JVM heap can stall; bound Gradle workers (`--max-workers=1 --no-parallel`) or raise `org.gradle.jvmargs` if needed. |
| **Incremental `wasmJs` dev rebuilds** | **Full reload** | `hotRunWasm` triggers a full page reload because WebAssembly modules cannot be hot-swapped without resetting linear memory. Use `hotRunJs` for in-place state-preserving edits during development. |

---

## 3. Capability Matrix (`0.1.1`)

Luta substitutes `compose:ui:{ui,ui-graphics,ui-skiko}` on `wasmJs` and `js` configurations while leaving upstream `compose:ui:ui-text`, `compose:foundation`, `compose:material3`, `components-resources`, Coil 3, Navigation 3, and lifecycle/viewmodel KLibs untouched (`0 B` `skiko.wasm`, `0` `<canvas>`).

### Layout, Containers & Window Environment

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Flexbox & Grid Mapping (`DomLayoutClassifier`)** | **Supported** | Classifies container children purely from numeric `LayoutNode` bounds and border insets into CSS `display: flex` (`row` / `column`), `display: grid` (`minmax(0, 1fr)` + `place-items`), or `position: absolute` (`translate3d`) fallback within `<= 0.1px` invariance and zero component-name sniffing. |
| **Dynamic Mobile Viewport (`inset: 0`), Nested Clips, Shadows, `Dialog` & `Popup`** | **Supported** | Body-mounted viewports use `position: fixed; inset: 0; overscroll-behavior: none;` clamped to live `window.innerHeight` with `ResizeObserver` and `visualViewport` listeners so bottom navigation bars stay visible during mobile browser chrome and keyboard transitions. Clip-aware `DomOwnedLayer.isInLayer()` prevents scrolled-off clipped items from stealing hits. Modal `Dialog` and focusable `Popup` overlays isolate `Tab`/`Escape`/`wheel`/`touchmove`, dismiss on click-up (no ghost tap-through), re-center on resize/rotation, and render directly in light DOM (`data-luta-overlay="dialog"|"popup"`, `role="dialog"`, `aria-modal="true"`, `shadowRoot === null`). |
| **`WindowInsets` / Safe-Area & PWA Support** | **Supported** | Implements `safeDrawing`, `safeGestures`, and `safeContent` over CMP `1.13.0`'s `WebWindowInsetsManager` (propagating into `Dialog`/`Popup` overlays). Auto-enables `env(safe-area-inset-*)` on body mounts with `viewport-fit=cover` or standalone PWA display mode; opts into `virtualKeyboard.overlaysContent` only when `enableBrowserWindowInsets = true` is explicitly configured. Removes `[data-luta-splash]` after first layout pass and preserves non-bundle `<script>` tags in `index.html`. See [Mobile Web & PWA](../guides/pwa.md). `WindowInsetsRulers` animation remains unsupported; automatic `SaveableStateRegistry` `sessionStorage` persistence across iOS PWA cold kills is planned post-`0.1.1`. |
| **RTL Layout Direction (`LayoutDirection.Rtl`)** | **Supported** | Propagates dynamic `layoutDirection` via `LocalLayoutDirection` and a `MutationObserver` on `<html dir>` across `DomComposeOwner`, `DomOwnedLayer` (mirrored asymmetric `RoundedCornerShape`), `DomTextInputService`, and `DomParagraph` (`dir="rtl"`, `unicode-bidi: isolate`), while keeping physical `rootContainer` CSS coordinates `direction: ltr`. |
| **Lifecycle, `RectManager`, Reduced Motion & Wake Lock** | **Supported** | `LocalLifecycleOwner` transitions on `visibilitychange`, `pagehide`, `pageshow`, `focus`, and `blur`. Wires `RectManager` (`onLayoutRectChanged` / `onVisibilityChanged`), `prefers-reduced-motion` (`MotionDurationScale`), `Lazy` node recycling (`onPreLayoutNodeReused`/`onPostLayoutNodeReused`), `WebHapticFeedback`, and `Modifier.keepScreenOn` (`navigator.wakeLock`). |

### Text, Fonts, Selection & Forms

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Custom Webfonts (`FontFace` API, Strict CSP)** | **Supported** | `LoadedFont` and `Font(...)` overloads register font byte arrays via raw `Uint8Array` `BufferSource` in `new FontFace(...)` (zero `data:` URLs, strict-CSP safe), invalidating paragraph measurements automatically on `document.fonts` `loadingdone`, including Indic/Devanagari glyph shaping. |
| **Text Selection, Mobile IME, Clipboard & `WebTextToolbar`** | **Supported** | Static text enables native `user-select: text` on fine-pointer hover devices while coarse touch devices keep `user-select: none` and transparent tap highlights. Focused fields mount foreground `<input>` (`singleLine` / `type="password"`) or `<textarea>` controls with `spellcheck="false"`, `autocapitalize`/`autocorrect`, Android Gboard `beforeinput` handling, and an iOS Safari `< 16px` auto-zoom guard (`16px` + inverse CSS `scale()`). `LocalTextToolbar` renders a light-DOM floating Cut/Copy/Paste/Select All bar. |
| **`<form>`, `autocomplete` & `DomAutofillManager`** | **Supported** | Single-line inputs mount inside `<form data-luta-form="true" novalidate>`, intercept `submit` into `ImeAction` without page navigation, map all 36 `ContentType` flags plus `KeyboardType` fallbacks to HTML `autocomplete` tokens, and implement `AutofillManager.commit()` / `cancel()`. |
| **Multiline `Paragraph`, `AnnotatedString` `SpanStyle` / `Brush` & `InlineTextContent`** | **Supported** | `DomParagraph` computes wrapped `LineMetrics`, `placeholderRects` (`<span data-luta-placeholder="true">` spacers with `\uFFFC` stripped), `AnnotatedString` `SpanStyle` and `LinkAnnotation` runs (`<span data-luta-span="true">`), gradient `Brush` text (`background-clip: text`), `getLineLeft` / `getLineStart` / `getLineEnd` / `getLineForOffset`, `getOffsetForPosition`, `getPathForRange`, and `getRangeForRect` (preserving a fast path for single-line plain text). `TextStyle` `Stroke` and Porter-Duff text blend modes emit one-time dev warnings. |

### Graphics, Canvas & Native DOM Interop

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **CSS Shapes, Live `GraphicsLayer`, State-Layer Compositing, SVG Paths, Gradients & Filters** | **Supported** | `drawRect`/`drawRoundRect`/blur/opacity map to CSS (preserving solid fills under translucent `StateLayer` overlays via `linear-gradient(...)` and keeping host-enforced rounded clips out of `<svg>`); explicit `GraphicsLayer` animations (`Modifier.animateItem()`, `rememberGraphicsLayer()`, `DrawScope.drawLayer()`) synchronize live layer properties (`alpha`, transforms, 3D `rotationX/Y`/`cameraDistance`, `mix-blend-mode`, shadows, clip, `RenderEffect`) into `DomOwnedLayer` over a unified single-RAF dirty-subtree scheduler; arbitrary `Path` drawing, general `ClipOp.Difference` SVG `<mask>` cutouts, `drawPoints`, `Path.iterator()`, `dashPathEffect`, `<linearGradient>`/`<radialGradient>`, and `ColorFilter` (`<feColorMatrix>`) map to inline `<svg>`. |
| **Images, `ContentScale.Crop` & Coil 3 / Skia Compat** | **Supported** | Browser-native PNG/JPEG/WebP/GIF/SVG rendering (`PurePngDecoder`, `org.jetbrains.skia.{Bitmap, Image, Canvas, Data, Codec, Surface, svg.SVGDOM}`), `Bitmap.asComposeImageBitmap()`, `Canvas.nativeCanvas`, and clipped raster `drawImageRect` (`srcOffset`/`srcSize` cropping, SVG clip/transform/alpha compositing, `draggable = false`). |
| **Native DOM Interop (`HtmlElementView` / `WebElementView`)** | **Supported** | Mounts real `HTMLElement` instances directly inside their Compose `LayoutNode` DOM host with coordinate, clip, z-order, scroll-room-aware wheel/touch propagation, and Compose lifecycle (`onReset`/`onRelease`) parity. |
| **`drawVertices`, `RuntimeShader`, `ImageShader`, `saveLayer` BlendModes, `BlurMaskFilter`, `ProgressiveBlurEffect` & `WebGLRenderTarget`** | **Unsupported** | `Canvas.drawVertices`, `Canvas.saveLayer` with non-`SrcOver` `BlendMode` or `ColorFilter`, `Paint` blur mask filters, `ImageShader`, `CompositeShader`, `RuntimeShader.asComposeShader`, and `ProgressiveBlurEffect` emit a one-time dev-mode `console.warn` via `DomDevDiagnostics` (`Engine.DOM` has no WebGL framebuffer or Skia shader pipeline). `WebGLRenderTarget` (introduced in CMP `1.13.0`) is unavailable. Embed a native `<canvas>` via `HtmlElementView` / `WebElementView` or switch to `Engine.CANVAS`. |

### Input, Navigation, Accessibility & Testing

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Multi-Touch, Hybrid Pointer, Wheel & Synchronous ARIA** | **Supported** | Tracks concurrent pointers by `pointerId`, maps real `PointerType` (`Touch`, `Stylus`, `Mouse`) and `PointerButtons` (primary/secondary/tertiary), drains `getCoalescedEvents()`, cancels cleanly on `pointercancel` and Safari `contextmenu`, avoids sticky touch hover, normalizes Firefox `DOM_DELTA_LINE`/`DOM_DELTA_PAGE` wheel deltas, hands off embedded overscroll via `RootScrollObserver`, and projects W3C ARIA attributes (`role`, `aria-label`, `aria-checked`, `aria-selected`, `aria-disabled`, `aria-invalid`, `aria-live`, `aria-modal`, `data-luta-overlay`, `data-testid`) in light DOM. |
| **Bidirectional Focus, `InputModeManager` & Full Keyboard Map** | **Supported** | `DomFocusController` syncs Compose focus and `document.activeElement` (with `:focus-visible` outlines only in `InputMode.Keyboard`), handles `Tab`/`Shift+Tab`/arrow keys/`Escape` across Compose focusables, modal dialogs, and `HtmlElementView`, and maps the full CMP `1.13.0` key/code table (`F1`–`F12`, punctuation, numpad, modifiers, surrogate-pair `codePointAt`, and virtual keyboard fallback). |
| **Browser History (`popstate`) / `BackHandler`** | **Supported** | `WebBackNavigationEventInput` bridges browser `popstate` events (using a single sentinel history entry per active handler stack) and `Escape` fallbacks into `NavigationEventDispatcher`, dismissing top dialogs/popups before route handlers without double-popping. |
| **Drag and Drop (`dragAndDropManager`)** | **Unsupported** | `DomComposeOwner.dragAndDropManager` emits a one-time dev-mode warning (`DomDevDiagnostics`) and does not initiate HTML5 Drag and Drop. Use `HtmlElementView` HTML5 drag-and-drop APIs or `Engine.CANVAS`. |
| **Compose UI Tests (`rootForTest` / `ComposeUiTest`)** | **Unsupported** | `DomComposeOwner.rootForTest` throws `IllegalStateException("RootForTest is not supported in DomComposeOwner")`, and `ComposeUiTest` (`runComposeUiTest`) has no `webMain` DOM implementation. Use `./gradlew verifyWebParity` and Playwright E2E (`scripts/verify-web-e2e.mjs`) for web UI verification; `RootForTest` is tracked post-`0.1.1`. |

### Build, Optimization, Security & Verification

| Capability | Status | Details & Workarounds |
| :--- | :--- | :--- |
| **Production Binary Safety (`Optimization.Safe` & `validateWasmBinary`)** | **Supported** | `Optimization.Safe` (default) strips `--fast-math` and `--traps-never-happen` to preserve IEEE 754 `Float`/`Double` semantics and runtime traps; `validateWasmBinary` checks Wasm bytecode, exports (`_start` and optional WasmGC `memory`), `*.import-object.mjs` symbol closure, and `0 B` Skiko artifacts before packaging. |
| **Subresource Integrity Manifest (`luta-manifest.json`)** | **Supported** | Opt-in via `luta { emitAssetManifest.set(true) }` or `-Pluta.emitAssetManifest=true` on `wasmJsViteDistribution`. Emits POSIX-sorted `luta-manifest.json` (`schemaVersion: 1`, `sizeBytes`, `sha256`, `integrity: "sha384-..."`). |
| **Desktop, Mobile, Hybrid & PWA Verification Matrix** | **Supported** | Automated Playwright checks run against Desktop **Chromium**, **WebKit**, and **Firefox**, Mobile Chromium (**Pixel 7** CDP touch), Mobile WebKit (**iPhone 14**), Hybrid (`1440×900` touch+mouse+keyboard), and offline PWA Service Worker (`scripts/verify-web-e2e.mjs`), alongside upstream `Owner`/`OwnedLayer`/`PlatformFocusOwner` contract auditing (`scripts/audit-owner-contract.py`). |
| **Strict Content Security Policy & Link Hardening** | **Supported** | Verified with `0` violations under `default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob:; object-src 'none';` (see [Security & CSP](security-csp.md)), including bundled `FontFace` loading via `Uint8Array`. `DomUriHandler` restricts `openUri(...)` to safe web schemes (`https:`, `http:`, `mailto:`, `tel:`, relative paths) with `noopener,noreferrer`. |
| **Automatic Cache Isolation (`KotlinJsIrLink`)** | **Supported** | Tracks the active `Engine` and core artifact version on `KotlinJsIrLink` tasks and automatically clears stale JS IR incremental cache directories when upgrading versions or toggling `Engine.DOM` ↔ `Engine.CANVAS`. |
| **Multi-Module HMR & Dev Server (`hotRunJs` / `hotRunWasm`)** | **Partial** | `hotRunJs` watches transitive `ProjectDependency` `src/` directories and swaps ES modules in place (`0` browser reloads; Tier-1 keeps `remember` + `rememberSaveable`, Tier-2 remounts via `SaveableStateRegistry` on structural `SlotTable` shifts). `hotRunWasm` triggers a full page reload after Wasm recompilation. |
| **Server-Side Rendering (SSR) & Route-Level Wasm Splitting** | **Unsupported** | Client-side rendering only in `0.1.x`; SSR/hydration and route-level splitting are planned post-`0.1.1` (see [Roadmap](../roadmap.md)). |

---

## 4. Remaining Parity Gaps (Queued Post-`0.1.1`)

The items below are known remaining gaps relative to Skia `Engine.CANVAS` and are queued for `0.1.2+` (none block standard Material 3 / Foundation apps on `0.1.1`, and `DomDevDiagnostics` warns on unsupported draw ops in dev mode):

- **Offscreen alpha masking & interleaved draw order:** `CompositingStrategy.Offscreen` / `saveLayer` with `BlendMode.DstIn` or `SrcIn` (e.g., fading scroll edges), `Paint` blur mask filters, and multi-layer `Modifier.drawWithContent` interleaved both under and over child `LayoutNode`s.
- **Additional Material 3 / Foundation side-by-side parity coverage:** Automated DOM vs. Canvas visual/interactive audits for `HorizontalPager`, `ModalBottomSheet`, `PullToRefreshBox`, `TopAppBar` scroll behaviors (`enterAlways` / `exitUntilCollapsed`), and `DropdownMenu` inside scrolling containers.
- **Dynamic accessibility `fontScale` & PWA cold-kill state:** Observing browser root computed `font-size` changes into `LocalDensity.fontScale`, and opt-in `SaveableStateRegistry` `sessionStorage` restore across iOS standalone PWA background kills.

---

## 5. Switching Back to `Engine.CANVAS`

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
