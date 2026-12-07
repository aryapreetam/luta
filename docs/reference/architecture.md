# Architecture

## Architectural Trade-Offs: Canvas vs. DOM on the Web

JetBrains' standard Compose Multiplatform for Web runtime compiles Skia to WebAssembly (`skiko.wasm` + `skiko.mjs`) and renders UI into a `<canvas>` element. That architecture provides pixel-identical rendering and custom shader parity across targets, while introducing trade-offs for standard web pages and form-driven applications:

1. **Bundle size:** Shipping the Skiko WebAssembly canvas runtime (`skiko.wasm` + `skiko.mjs`) adds `9,058 KiB` raw (`3,276 KiB` gzipped) before application code.
2. **Text input and IMEs:** Canvas-drawn cursors sit outside standard browser DOM editing events, making third-party IME extensions (such as Google Input Tools), native candidate windows, and system copy/cut/paste workflows harder to align across zoom levels.
3. **Search indexing and Core Web Vitals:** Search crawlers, accessibility tools, and browser Paint Timing APIs (`LCP`) receive an opaque `<canvas>` instead of native HTML text and semantic elements.
4. **Transient user activation:** Web APIs such as popups, clipboard writes, and `PaymentRequest` require synchronous execution inside a trusted browser event callback rather than queued channel dispatch.
5. **Raster texture memory:** High-DPI full-viewport canvases allocate GPU backing stores and rasterize pixels rather than delegating text layout and scrolling to the browser compositor.

---

## Why a Core `webMain` Replacement Is Required

Excluding `org.jetbrains.skiko` downstream in a consumer Gradle build fails at three compiler/linker boundaries:

1. **Pre-compiled KLib linkage:** Upstream `ui-wasm-js.klib` references `org.jetbrains.skiko.*` symbols in its IR; excluding Skiko causes linker errors.
2. **Compiler plugin scope:** K2 `IrGenerationExtension` plugins only transform the current compilation unit, not pre-compiled upstream KLibs.
3. **`expect`/`actual` uniqueness:** Kotlin Multiplatform enforces a 1:1 binding between `expect` and `actual` declarations inside the defining module.

To remove Skiko completely without modifying `commonMain` or Material libraries, Luta builds a quarantined fork of `compose-multiplatform-core` (`core/`, branch `luta-dom-web`) touching **only `src/webMain/`** inside three modules:

- `compose:ui:ui` (`DomComposeOwner`, `DomTextInputService`, `DomPointerBridge`, `DefaultOwners`)
- `compose:ui:ui-graphics` (`DomCanvas`, `DomPaint`, `DomPath`, `DomGraphicsLayer`)
- `compose:ui:ui-text` (`DomParagraph`, `DomTextMeasurer`, `DomFontRegistry`, `ActualParagraph`)

Exactly **0 files** are modified in `commonMain`, `foundation`, `material`, or `material3`.

---

## Rendering Pipeline

```mermaid
flowchart LR
  A["Your Compose UI<br/>(untouched commonMain & UI libraries)"] --> B["LayoutNode &<br/>NodeCoordinator"]
  B --> C["DomComposeOwner<br/>(webMain · 1:1 nodeDomMap)"]
  C --> D["Semantic HTML & ARIA<br/>(div, button, role=textbox)"]
  C --> E["DomCanvas<br/>(CSS Fast Path + SVG)"]
  C --> F["DomParagraph & DomTextMeasurer<br/>(Cached DOM Probe -> span)"]
  C --> G["DomPointerBridge &<br/>DomTextInputService"]
```

### Engine Subsystems

- **Scene Graph (`DomComposeOwner`):** Maintains a persistent 1:1 `nodeDomMap` between Compose `LayoutNode` instances and `HTMLElement` nodes. Computes coordinates relative to the parent's outer `NodeCoordinator` and emits `transform: translate3d(x, y, 0px)`.
- **Semantics-Driven Elements:** Chooses HTML elements and ARIA attributes strictly from `SemanticsConfiguration` (`Role.Button` -> `<button type="button">`, `EditableText` -> `<div role="textbox">`, `Role.Checkbox` -> `role="checkbox"`, `Modifier.testTag` -> `data-testid`) with zero hardcoded component name checks.
- **Dual-Path Drawing (`DomCanvas`):** Translates solid `drawRect`, `drawRoundRect`, blurs, and opacity to CSS properties (`backgroundColor`, `borderRadius`, `filter: blur()`, `opacity`), and compiles arbitrary `Path` drawing and gradients to inline `<svg data-luta-svg="true">` (`<path>`, `<linearGradient>`, `<radialGradient>`, `<feColorMatrix>`). Rounded and custom layer clips inject SVG `<clipPath>` definitions; decoupled elevation layers render via independent `<div data-luta-shadow>` elements so host clipping never slices drop shadows.
- **Typography (`DomParagraph`, `DomTextMeasurer`, `DomFontRegistry`):** Measures single-line and multi-line wrapped text through a single cached offscreen DOM probe (`div[data-luta-text-probe]`, 4,096-entry cache) using `getBoundingClientRect()` so measured line widths, custom webfonts, and Indic/Devanagari glyph shaping match the rendered `<span data-luta-text>` elements. Loads Compose `Font(...)` / `preloadFont(...)` resources via the W3C CSS `FontFace` API.
- **Text Input & Events (`DomTextInputService`, `DomPointerBridge`):** Mounts a visible foreground `<input>` (`singleLine` / `type="password"`) or `<textarea>` (`!singleLine`) with `spellcheck="false"` inside the active `innerTextField` DOM host while keeping outer Material 3 `decorationBox` elements intact. Tracks OS/browser IME composition (`compositionstart`, `compositionupdate`, `compositionend`, `input`), intercepts direct JS `.value` mutations from extensions such as Google Input Tools via a native prototype property-descriptor hook, isolates `copy`/`cut`/`paste` and `Cmd/Ctrl+Z` shortcuts so native clipboard/undo workflows work reliably, embeds native `HTMLElement`s via `WebElementView` inside Compose layout bounds, and invokes Compose `OnClick` semantics synchronously inside native browser click handlers to preserve transient user activation.
