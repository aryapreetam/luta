# Roadmap

## Shipped (`v0.0.1` – `v0.0.2`)

- Zero-Skiko `webMain` Compose UI engine (`ui`, `ui-graphics`, `ui-text`) published to Maven Central for `wasmJs` and `js` (Compose Multiplatform `1.10.1`).
- Native HTML elements (`<div>`, `<span>`, `<button type="button">`, `role="textbox"` + foreground `<input>`/`<textarea>` inside `innerTextField` bounds with `type="password"` masking), inline SVG vector paths, `<linearGradient>` / `<radialGradient>` fills, sRGB `<feColorMatrix>` filters, `<clipPath>` clipping, decoupled elevation shadows, `WebElementView` HTML interop, W3C `FontFace` webfonts, synchronous click dispatch, OS IME & Google Input Tools composition, `Cmd/Ctrl+A/C/X/V/Z` clipboard & drag-selection, scoped native text selection (`user-select: text`), W3C ARIA projection, `DomUriHandler` (`noopener,noreferrer` + scheme filtering), and `data-testid` emission.
- Gradle plugin (`io.github.aryapreetam.luta:0.0.2`, published on [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.aryapreetam.luta) and Maven Central) with strict web-only scoping, `Engine.DOM` / `Engine.CANVAS` toggle (`luta { engine.set(...) }` and `-Pluta.engine=DOM|CANVAS`), `devServer` DSL (`HMR`, `FULL_RELOAD`, `DISABLED`), Vite 8 tasks, and Gradle Configuration Cache support.

---

## Validation Status

### Real-World Application Verification (`0.0.2`)
- Validated unmodified multi-module Compose Multiplatform apps including [`compose-material-3-gallery`](https://github.com/aryapreetam/compose-material-3-gallery), [`now-in-cmp`](https://github.com/aryapreetam/now-in-cmp), and [`parikshan` (`multiplatform-showcase`)](https://github.com/aryapreetam/parikshan) with `0 B` `skiko.wasm` and `0` `<canvas>` elements.

### Phase 2: Native CSS Flexbox, Autofill & Hardening
- Map standard `Row`, `Column`, and `Box` `MeasurePolicy` trees to native CSS Flexbox (`display: flex`, `flex-direction`, `gap`, `flex: 1 1 0%`) while retaining coordinate placement for custom algorithmic layouts, reducing layout-time DOM reads and enabling fluid browser zoom text reflow.
- Support native HTML `<form>` submission hooks, explicit `autocomplete` attribute mapping, and Content Security Policy (CSP) verification guides (SRI, strict `script-src` without `unsafe-eval`).

### Phase 3: SSR, Hydration & Sub-100 KiB Initial Shell
- Render `@Composable` trees to static HTML/CSS strings on JVM/Ktor (`ServerDomComposeOwner`) for sub-100 KiB initial-load payloads with progressive/lazy Wasm hydration (rather than attempting to shrink the monolithic Kotlin stdlib + Compose runtime `.wasm` binary below `100 KiB`), keeping first paint independent of full Wasm initialization.
- Hydrate existing `[data-luta-node]` DOM trees in the browser by attaching listeners without rebuilding nodes.
