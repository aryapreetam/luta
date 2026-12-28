# Architecture

## Architectural Trade-Offs: Canvas vs. DOM on the Web

JetBrains' standard Compose Multiplatform for Web runtime compiles Skia to WebAssembly (`skiko.wasm` + `skiko.mjs`) and renders UI into a `<canvas>` element. That architecture provides pixel-identical rendering and custom shader parity across targets, while introducing trade-offs for standard web pages and form-driven applications:

1. **Bundle size & startup:** Even after Compose Multiplatform `1.13.0` trimmed `skiko.wasm` from `8.24 MiB` to `7.07 MiB` (`2.93 MiB` gz), the combined Playground Canvas executable + glue measures **`10.20 MiB` raw / `3.85 MiB` gzipped** (`3,938.9 KiB` gz vs. `3,970.3 KiB` gz on `1.10.1`, a `-0.8%` net wire change).
2. **Text selection, `<form>`, & IMEs:** On CMP `1.13.0`, Skiko renders into a Shadow DOM `<canvas>` where `:host` enforces `user-select: none`, `contextmenu` is suppressed (`defaultPrevented: true`), and `BasicTextField` activates a `1px` `<span contenteditable="true" autocomplete="off">` outside `<form>` — blocking native `<form>` password managers, `autocomplete` attributes, drag-selection copy, and right-click browser menus.
3. **HTML interop z-order punch-through:** Both CMP `1.10.1` (`WebElementView`) and CMP `1.13.0` (`HtmlElementView` + `FocusGroupNode`) place `<interopContainer>` in light DOM *after* `<canvas>`, so embedded HTML widgets (`<input type="date">`, `<iframe>`, `<video>`) paint above Compose `Dialog` overlays and ignore rounded corners.
4. **Search indexing and Core Web Vitals:** Browser Paint Timing APIs exclude `<canvas>` from `LCP` eligibility (`NO_LCP` in Lighthouse), and online font fallback (`fonts.gstatic.com` in CMP `1.12+`) conflicts with offline or strict `default-src 'self'` CSP policies.
5. **Transient user activation & compositor overhead:** Popups, clipboard writes, and `PaymentRequest` require synchronous dispatch inside native event callbacks, while WebGL compositors beside cross-origin `<iframe>` embeds can discard the WebGL buffer on idle unless workaround frames run.

---

## Why a Core `webMain` Replacement Is Required

Excluding `org.jetbrains.skiko` downstream in a consumer Gradle build fails at three compiler/linker boundaries:

1. **Pre-compiled KLib linkage:** Upstream `ui-wasm-js.klib` and `ui-skiko-wasm-js.klib` reference `org.jetbrains.skiko.*` symbols in their IR; excluding Skiko causes linker errors.
2. **Compiler plugin scope:** K2 `IrGenerationExtension` plugins only transform the current compilation unit, not pre-compiled upstream KLibs.
3. **`expect`/`actual` uniqueness:** Kotlin Multiplatform enforces a 1:1 binding between `expect` and `actual` declarations inside the defining module.

In Compose Multiplatform `1.13.0`, upstream split Skia backends into `compose:ui:ui-skiko` and kept `compose:ui:ui-text` Skia-free behind the `PlatformTextRegistry` SPI. Luta maintains a quarantined fork of `compose-multiplatform-core` (`core/`, branch `luta-dom-web-1.13`) touching **only `src/webMain/`** inside three modules:

- `compose:ui:ui` (`DomComposeOwner`, `DomFocusController`, `DomInputEventBridge`, `DomOwnedLayer`, `DomSemanticsBridge`, `DomTextInputService`, `WebBackNavigationEventInput`, `PlatformWindowInsets`, `WebWindowInsetsManager`, `Popup`, `Dialog`)
- `compose:ui:ui-graphics` (`DomDevDiagnostics`, `ProgressiveBlur` web stub, Skiko-free graphics backend)
- `compose:ui:ui-skiko` (`DomCanvas`, `DomParagraph`, `DomText`, `SkiaInteropCompat`)

Upstream `compose:ui:ui-text`, `compose:foundation`, `compose:material`, and `compose:material3` have **0 files** modified.

---

## Rendering Pipeline

```mermaid
flowchart LR
  A["Your Compose UI<br/>(untouched commonMain, ui-text, foundation, material3)"] --> B["LayoutNode &<br/>NodeCoordinator"]
  B --> C["DomComposeOwner<br/>(webMain · 1:1 nodeDomMap)"]
  C --> D["Semantic HTML & ARIA<br/>(DomSemanticsBridge · light DOM)"]
  C --> E["DomCanvas & DomOwnedLayer<br/>(CSS Fast Path + SVG)"]
  C --> F["DomParagraph & DomText<br/>(PlatformTextRegistry SPI -> span)"]
  C --> G["DomFocusController, DomInputEventBridge,<br/>WebBackNavigationEventInput & DomTextInputService"]
```

### Engine Subsystems

- **Scene Graph & CSS Layout (`DomComposeOwner`, `DomLayoutClassifier`, `DomOwnedLayer`):** Maintains a persistent 1:1 `nodeDomMap` between Compose `LayoutNode` instances and `HTMLElement` nodes. Classifies container bounds numerically into native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `transform: translate3d(x, y, 0px)` fallback. Keeps `rootContainer` physically `direction: ltr` while propagating dynamic `LayoutDirection.Rtl` to Compose layout, mirrored `RoundedCornerShape` outlines, and `dir="rtl"` text spans.
- **Semantics & Light-DOM Overlays (`DomSemanticsBridge`, `Popup`, `Dialog`):** Projects HTML elements and ARIA attributes strictly from `SemanticsConfiguration` (`Role.Button` -> `<button type="button">`, `EditableText` -> `<div role="textbox">`, `Role.Checkbox` -> `role="checkbox"`, `Modifier.testTag` -> `data-testid`) with zero hardcoded component name checks. Dialogs and popups render directly in light DOM (`data-luta-overlay="dialog"|"popup"`, `role="dialog"`, `aria-modal="true"`, `shadowRoot === null`).
- **Dual-Path Drawing (`DomCanvas`, `DomDevDiagnostics`):** Translates solid `drawRect`, `drawRoundRect`, blurs, and opacity to CSS properties (`backgroundColor`, `borderRadius`, `filter: blur()`, `opacity`), and compiles arbitrary `Path` drawing and gradients to inline `<svg data-luta-svg="true">` (`<path>`, `<linearGradient>`, `<radialGradient>`, `<feColorMatrix>`). Rounded and custom layer clips inject SVG `<clipPath>` definitions; decoupled elevation layers render via independent `<div data-luta-shadow>` elements. Unsupported Canvas-only APIs (`drawVertices`, `RuntimeShader.asComposeShader`, `ProgressiveBlurEffect`, `DragAndDropManager`) emit a one-time dev-mode `console.warn` via `DomDevDiagnostics`.
- **Typography (`DomParagraph`, `DomText`, `DomFontRegistry`):** Plugs into upstream `ui-text` via `PlatformTextRegistry`. Measures single-line and multi-line wrapped text through a single cached offscreen DOM probe (`div[data-luta-text-probe]`, 4,096-entry cache) using `getBoundingClientRect()` so measured line widths, custom webfonts, and Indic/Devanagari glyph shaping match rendered `<span data-luta-text>` elements. Computes wrapped `LineMetrics`, `placeholderRects` (`<span data-luta-placeholder="true">` with `\uFFFC` stripped), `getLine*` / `getOffsetForPosition` / `getPathForRange` / `getRangeForRect`, and Bidi direction (`dir="rtl"`, `unicode-bidi: isolate`), with a single-line non-placeholder fast path. Loads Compose `Font(...)` / `preloadFont(...)` resources via the W3C CSS `FontFace` API.
- **Forms, Autofill, Text Input, Back Navigation, Window Insets & Focus (`DomTextInputService`, `DomAutofillManager`, `DomInputEventBridge`, `DomFocusController`, `WebBackNavigationEventInput`, `WebWindowInsetsManager`):** Mounts a visible foreground `<input>` (`singleLine` / `type="password"` wrapped in `<form data-luta-form="true" novalidate>`) or `<textarea>` (`!singleLine`) with `spellcheck="false"` inside the active `innerTextField` DOM host while keeping outer Material 3 `decorationBox` elements intact. Maps 36 `ContentType` flags to HTML `autocomplete` tokens, intercepts form `submit` into `ImeAction`, tracks OS/browser IME composition (`compositionstart`, `compositionupdate`, `compositionend`, `input`), intercepts direct JS `.value` mutations from Google Input Tools via a native prototype property-descriptor hook, and preserves `copy`/`cut`/`paste`/`Cmd/Ctrl+Z`/right-click menus. Bridges `Tab`/`Shift+Tab`/`Escape` across Compose nodes and `HtmlElementView`/`WebElementView`; routes `popstate` (single sentinel history entry per active stack) into `NavigationEventDispatcher` with dialog/popup LIFO dismissal; exposes `safeDrawing`/`safeGestures`/`safeContent`/`ime` insets over CMP `1.13.0`'s `WebWindowInsetsManager`; and dispatches clicks synchronously inside native browser events.
- **Production Binary Safety & Tooling (`Optimization.Safe`, `WasmBinaryValidator`, `AssetManifestGenerator`):** Strips `--fast-math` and `--traps-never-happen` from Binaryen by default, validates Wasm bytecode/exports/`*.import-object.mjs` closure/`0 B` Skiko artifacts via Node V8, and optionally emits POSIX-sorted `luta-manifest.json` (`sha256` + `sha384-...` SRI). Tooling generators have zero `org.gradle.api.*` imports.
