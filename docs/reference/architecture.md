# Architecture

## Why Skia `<canvas>` Breaks Standard Web Capabilities

Standard Compose Multiplatform for Web compiles Skia to WebAssembly (`skiko.wasm` + `skiko.mjs`) and draws the entire UI into a single `<canvas>` element. That model creates five concrete problems on the web:

1. **Bundle size:** Shipping Skia, HarfBuzz, and ICU data adds 9,058 KiB raw (3,276 KiB gzipped) before any application code.
2. **Text input and IMEs:** Canvas-drawn cursors bypass native browser `<input>` elements, breaking password managers, browser autofill, native spellcheck, and Indic/CJK Input Method Editors.
3. **Search indexing and accessibility:** Crawlers and browser extensions receive an opaque `<canvas>` rather than semantic HTML elements and ARIA attributes.
4. **Transient user activation:** Web APIs such as `PaymentRequest`, popups, and clipboard writes require synchronous execution inside a trusted DOM event handler. Queuing canvas events into coroutine channels loses user activation.
5. **GPU texture memory:** High-DPI full-window canvases allocate large GPU backing stores and rasterize bitmaps instead of reflowing browser text.

---

## Why a Core `webMain` Replacement Is Required

Excluding `org.jetbrains.skiko` downstream in a consumer Gradle build fails at three compiler/linker boundaries:

1. **Pre-compiled KLib linkage:** Upstream `ui-wasm-js.klib` references `org.jetbrains.skiko.*` symbols in its IR; excluding Skiko causes linker errors.
2. **Compiler plugin scope:** K2 `IrGenerationExtension` plugins only transform the current compilation unit, not pre-compiled upstream KLibs.
3. **`expect`/`actual` uniqueness:** Kotlin Multiplatform enforces a 1:1 binding between `expect` and `actual` declarations inside the defining module.

To remove Skiko completely without modifying `commonMain` or Material libraries, Luta builds a quarantined fork of `compose-multiplatform-core` (`core/`, branch `luta-dom-web`) touching **only `src/webMain/`** inside three modules:

- `compose:ui:ui` (`DomComposeOwner`, `DomPlatformContext`, `DomTextInputService`, `DomPointerBridge`)
- `compose:ui:ui-graphics` (`DomCanvas`, `DomPaint`, `DomPath`, `DomGraphicsLayer`)
- `compose:ui:ui-text` (`ActualParagraph`)

Exactly **0 files** are modified in `commonMain`, `foundation`, `material`, or `material3`.

---

## Rendering Pipeline

```mermaid
flowchart LR
  A["commonMain Compose UI<br/>(Box, Row, BasicText, M3)"] --> B["LayoutNode &<br/>NodeCoordinator"]
  B --> C["DomComposeOwner<br/>(1:1 nodeDomMap)"]
  C --> D["Semantic HTML Elements<br/>(div, button, input, ARIA)"]
  C --> E["DomCanvas<br/>(CSS Fast Path + Inline SVG)"]
  C --> F["ActualParagraph<br/>(Canvas2D / DOM Sandbox -> span)"]
  C --> G["DomPointerBridge &<br/>DomTextInputService"]
```

### Engine Subsystems

- **Scene Graph (`DomComposeOwner`):** Maintains a persistent 1:1 `nodeDomMap` between Compose `LayoutNode` instances and `HTMLElement` nodes. Computes coordinates relative to the parent's outer `NodeCoordinator` and emits `transform: translate3d(x, y, 0px)`.
- **Semantics-Driven Elements:** Chooses HTML elements and ARIA attributes strictly from `SemanticsConfiguration` (`Role.Button` -> `<button>`, `EditableText` -> `<input>`, `Role.Checkbox` -> `role="checkbox"`, `Modifier.testTag` -> `data-testid`) with zero hardcoded component name checks.
- **Dual-Path Drawing (`DomCanvas`):** Translates solid `drawRect`, `drawRoundRect`, and opacity to CSS properties (`backgroundColor`, `borderRadius`, `opacity`), and compiles arbitrary `Path` drawing to inline `<svg data-luta-svg="true"><path d="..."/></svg>`. Rounded and custom layer clips inject SVG `<clipPath>` definitions; decoupled elevation layers render via independent `<div data-luta-shadow>` elements so host clipping never slices drop shadows.
- **Typography (`ActualParagraph`):** Measures single-line text via offscreen `CanvasRenderingContext2D.measureText()` and multi-line wrapped text via an offscreen DOM sandbox, then mounts text as native `<span>` nodes rasterized by the host OS font engine.
- **Native Text Input & Events (`DomTextInputService`, `DomPointerBridge`):** Mounts real `<input>` elements on focus with `compositionstart` / `compositionend` tracking for Indic/CJK IMEs, and invokes Compose `OnClick` semantics synchronously inside native browser click handlers to preserve transient user activation.
