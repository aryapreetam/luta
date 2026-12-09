# Architecture

## Architectural Trade-Offs: Canvas vs. DOM on the Web

JetBrains' standard Compose Multiplatform for Web runtime compiles Skia to WebAssembly (`skiko.wasm` + `skiko.mjs`) and renders UI into a `<canvas>` element. That architecture provides pixel-identical rendering and custom shader parity across targets, while introducing trade-offs for standard web pages and form-driven applications:

1. **Bundle size & startup:** Even after Compose Multiplatform `1.13.0` trimmed `skiko.wasm` from `8.24 MiB` (`3.13 MiB` gz) to `7.07 MiB` (`2.89 MiB` gz), the combined Playground Canvas executable + glue (`Kotlin 2.5.0`) measures **`10.32 MiB` raw / `3.87 MiB` gzipped** (`3,959.8 KiB` gz vs. `3,970.3 KiB` gz on `1.10.1`, a `-0.26%` net wire change).
2. **Text selection, `<form>`, & IMEs:** On CMP `1.13.0`, Skiko renders into a Shadow DOM `<canvas>` where `:host` enforces `user-select: none`, `contextmenu` is suppressed (`defaultPrevented: true`), and `BasicTextField` activates a `1px` `<span contenteditable="true" autocomplete="off">` outside `<form>` — blocking native `<form>` password managers, `autocomplete` attributes, drag-selection copy, and right-click browser menus.
3. **HTML interop z-order punch-through:** Both CMP `1.10.1` (`WebElementView`) and CMP `1.13.0` (`HtmlElementView` + `FocusGroupNode`) place `<interopContainer>` in light DOM *after* `<canvas>`, so embedded HTML widgets (`<input type="date">`, `<iframe>`, `<video>`) paint above Compose `Dialog` overlays and ignore rounded corners.
4. **Search indexing and Core Web Vitals:** Browser Paint Timing APIs exclude `<canvas>` from `LCP` eligibility (`NO_LCP` in Lighthouse), and online font fallback (`fonts.gstatic.com` in CMP `1.12+`) conflicts with offline or strict `default-src 'self'` CSP policies.
5. **Transient user activation & compositor overhead:** Popups, clipboard writes, and `PaymentRequest` require synchronous dispatch inside native event callbacks, while WebGL compositors beside cross-origin `<iframe>` embeds can discard the WebGL buffer on idle unless workaround frames run.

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

- **Scene Graph & Phase 2 CSS Layout (`DomComposeOwner`, `DomLayoutClassifier`):** Maintains a persistent 1:1 `nodeDomMap` between Compose `LayoutNode` instances and `HTMLElement` nodes. Classifies container bounds numerically into native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `transform: translate3d(x, y, 0px)` fallback for overlapping or transformed subtrees.
- **Semantics-Driven Elements:** Chooses HTML elements and ARIA attributes strictly from `SemanticsConfiguration` (`Role.Button` -> `<button type="button">`, `EditableText` -> `<div role="textbox">`, `Role.Checkbox` -> `role="checkbox"`, `Modifier.testTag` -> `data-testid`) with zero hardcoded component name checks.
- **Dual-Path Drawing (`DomCanvas`):** Translates solid `drawRect`, `drawRoundRect`, blurs, and opacity to CSS properties (`backgroundColor`, `borderRadius`, `filter: blur()`, `opacity`), and compiles arbitrary `Path` drawing and gradients to inline `<svg data-luta-svg="true">` (`<path>`, `<linearGradient>`, `<radialGradient>`, `<feColorMatrix>`). Rounded and custom layer clips inject SVG `<clipPath>` definitions; decoupled elevation layers render via independent `<div data-luta-shadow>` elements so host clipping never slices drop shadows.
- **Typography (`DomParagraph`, `DomTextMeasurer`, `DomFontRegistry`):** Measures single-line and multi-line wrapped text through a single cached offscreen DOM probe (`div[data-luta-text-probe]`, 4,096-entry cache) using `getBoundingClientRect()` so measured line widths, custom webfonts, and Indic/Devanagari glyph shaping match the rendered `<span data-luta-text>` elements. Loads Compose `Font(...)` / `preloadFont(...)` resources via the W3C CSS `FontFace` API.
- **Forms, Autofill, Text Input & Events (`DomTextInputService`, `DomAutofillManager`, `DomPointerBridge`):** Mounts a visible foreground `<input>` (`singleLine` / `type="password"` wrapped in `<form data-luta-form="true" novalidate>`) or `<textarea>` (`!singleLine`) with `spellcheck="false"` inside the active `innerTextField` DOM host while keeping outer Material 3 `decorationBox` elements intact. Maps 36 `ContentType` flags to HTML `autocomplete` tokens, intercepts form `submit` into `ImeAction`, tracks OS/browser IME composition (`compositionstart`, `compositionupdate`, `compositionend`, `input`), intercepts direct JS `.value` mutations from Google Input Tools via a native prototype property-descriptor hook, preserves `copy`/`cut`/`paste`/`Cmd/Ctrl+Z`/right-click menus, embeds native `HTMLElement`s via `WebElementView` inside Compose layout bounds (stacking cleanly under Compose `Dialog`s), and invokes `OnClick` synchronously inside native browser clicks.
- **Production Binary Safety (`Optimization.Safe` & `validateWasmBinary`):** Strips `--fast-math` and `--traps-never-happen` from Binaryen by default to keep strict IEEE 754 semantics (`-0.0`, `NaN`, `Inf`, subnormals) and runtime bounds traps, and validates Wasm bytecode, exports (`memory`, `_start`), `*.import-object.mjs` closure, and `0 B` `skiko.wasm` via Node V8 before production packaging.
