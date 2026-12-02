# Roadmap

## Shipped (`v0.0.1`)

- Zero-Skiko `webMain` Compose UI engine (`ui`, `ui-graphics`, `ui-text`) published to Maven Central for `wasmJs` and `js` (Compose Multiplatform `1.10.1`).
- Native HTML elements (`<div>`, `<span>`, `<button>`, `<input>`), inline SVG vector paths & `<clipPath>` clipping, decoupled elevation shadows, synchronous click dispatch, Indic/CJK IME composition tracking, and `data-testid` emission.
- Gradle plugin (`io.github.aryapreetam.luta:0.0.1`) with strict web-only scoping, `Engine.DOM` / `Engine.CANVAS` toggle, `devServer` DSL (`HMR`, `FULL_RELOAD`, `DISABLED`), Vite 8 tasks, and Gradle Configuration Cache support.

---

## Planned Milestones

### Material 3 Component Verification Matrix
- Automated Playwright geometry, computed CSS, keyboard focus, and state-cycle verification across Material 3 Buttons, Toggles, TextFields, Surfaces, Dialogs, Navigation, Progress, Chips, and Scaffolding.

### Phase 2: Native CSS Flexbox & Grid Layout Mapping
- Map standard `Row`, `Column`, and `Box` `MeasurePolicy` trees to native CSS Flexbox (`display: flex`, `flex-direction`, `gap`, `flex: 1 1 0%`) while retaining coordinate placement for custom algorithmic layouts.
- Reduce synchronous layout-time DOM measurements and enable fluid browser zoom text reflow.

### Bundle Size Pruning (Sub-100 KiB Target)
- Strip unused Compose runtime and text-shaping paths specific to canvas backends to push minimal gzipped Wasm bundles below 100 KiB.

### Phase 3: Server-Side Rendering (SSR) & DOM Hydration
- Render `@Composable` trees to static HTML strings on JVM/Ktor (`ServerDomComposeOwner`) for instant initial paint.
- Hydrate existing `[data-luta-node]` DOM trees in the browser by attaching listeners without rebuilding nodes.
