# Roadmap

## Shipped (`v0.1.1`, Compose Multiplatform `1.13.0`)

- **Mobile Web, Multi-Touch & Hybrid Input:** Multi-pointer tracking (`pointerId`, `PointerType`, `PointerButtons`, `getCoalescedEvents()`), `pointercancel` and Safari `contextmenu` recovery, mouse-only hover, `RootScrollObserver` overscroll handoff, clip-aware `DomOwnedLayer.isInLayer()`, full-viewport `position: fixed; inset: 0;` clamping to live `window.innerHeight`, automatic PWA safe-area insets (`viewport-fit=cover` + standalone mode), `[data-luta-splash]` auto-removal, and mobile IME hardening (iOS `< 16px` auto-zoom guard, Android Gboard `beforeinput`, synchronous `touchend` focus handoff). See [Mobile Web & PWA](guides/pwa.md).
- **Live `GraphicsLayer`, Rich Text & Unified Frame Scheduler:** Live `DomGraphicsLayer` <-> `DomOwnedLayer` property binding & invalidation (`Modifier.animateItem()`, `rememberGraphicsLayer()`, `DrawScope.drawLayer()`, 3D `rotationX/Y`/`cameraDistance`, CSS `mix-blend-mode`), `AnnotatedString` `SpanStyle`/`LinkAnnotation` runs and gradient `Brush` text, general `ClipOp.Difference` SVG `<mask>` cutouts, unified single-RAF `DomFrameScheduler` with dirty-subtree DOM sync, `LocalLifecycleOwner`, `RectManager`, `WebTextToolbar`, `WebHapticFeedback`, `prefers-reduced-motion`, `WakeLock`, full CMP `1.13.0` `KeyEvent` map, and strict-CSP `Uint8Array` `FontFace` loading.
- **Verification Hardening:** Upstream `Owner`/`OwnedLayer`/`PlatformFocusOwner` contract auditor (`scripts/audit-owner-contract.py`), Desktop + Mobile Chromium/WebKit + Hybrid + offline PWA E2E matrix, interactive Desktop + Mobile downstream checks, and opt-in real-device and DOM-vs-Canvas parity runners.

## Previously Shipped (`v0.1.0`, Compose Multiplatform `1.13.0`)

- **SPI-native CMP `1.13.0` core (`ui`, `ui-graphics`, `ui-skiko`):** Rebased onto upstream Compose Multiplatform `1.13.0`, using upstream `compose:ui:ui-text:1.13.0`, `foundation`, and `material3` unmodified (`0` files touched outside `core/compose/ui/{ui,ui-graphics,ui-skiko}/src/webMain/`). Core KLibs compile on Kotlin `2.4.20` and are verified with both Kotlin `2.4.20` and Kotlin `2.5.0` consumer apps.
- **Browser Runtime Updates:**
  - Dynamic `LayoutDirection.Rtl` propagation (`<html dir>` observer, mirrored `RoundedCornerShape`, `dir="rtl"` / `unicode-bidi: isolate`) with physically invariant `direction: ltr` root coordinates.
  - Browser `popstate` -> `NavigationEventDispatcher` (`WebBackNavigationEventInput`) with dialog/popup LIFO dismissal.
  - `PlatformWindowInsets` (`safeDrawing`, `safeGestures`, `safeContent`) on top of CMP `1.13.0`'s `WebWindowInsetsManager` (`excluding`, value-change callbacks).
  - `Tab`/`Shift+Tab`/`Escape` focus traversal across Compose focusables and embedded `HtmlElementView` / `WebElementView` nodes (`DomFocusController`).
  - Multiline `DomParagraph` `LineMetrics`, `placeholderRects` (`InlineTextContent`, `\uFFFC` stripped), and `getLine*`/`getRangeForRect` queries.
  - One-time dev-mode warnings (`DomDevDiagnostics`) for unsupported Canvas-only APIs (`drawVertices`, `RuntimeShader`, `ProgressiveBlurEffect`, `DragAndDropManager`).
- **Light-DOM Testing, Security & Tooling:**
  - Light-DOM overlay contract (`data-luta-overlay="dialog"|"popup"`, `role="dialog"`, `aria-modal="true"`, `shadowRoot === null`) aligned with `Parikshan`.
  - Fail-fast CMP `1.13.*` minor-version mismatch guard in `luta-plugin` (`-Pluta.allowComposeVersionMismatch=true` escape hatch).
  - Optional `luta-manifest.json` SHA-256 + SHA-384 SRI output on `wasmJsViteDistribution` (`emitAssetManifest` / `-Pluta.emitAssetManifest=true`).
  - `DomComposeOwner.web.kt` modularized (`2,501` -> `1,687` lines) and tooling generators decoupled from `org.gradle.api.*` (ready for future standalone Kotlin Toolchain support once [`KTC-5949`](https://youtrack.jetbrains.com/issue/KTC-5949) lands).
  - Automated Playwright **Chromium + WebKit + Firefox** CI matrix.

## Previously Shipped (`v0.0.1` – `v0.0.3`, CMP `1.10.1`)

- Native CSS Flexbox/Grid synthesis (`DomLayoutClassifier`), SVG paths/gradients/filters, `<clipPath>` scopes, decoupled elevation shadows, `FontFace` loading, synchronous click dispatch, `user-select: text`, `<form>`/`autocomplete` (36 `ContentType` tokens), `Optimization.Safe` / `Aggressive`, `validateWasmBinary`, multi-module `hotRunJs` HMR, `wasmJsViteDistribution`, and `verifyWebParity`.

---

## Validation Status

### Automated Downstream Verification (`0.1.0`, CMP `1.13.0`)
- Verified `Starter` (`983.1 KiB` / `343.4 KiB` gz, `-90.6%` vs. Canvas), `Playground` (`1.81 MiB` / `628.3 KiB` gz, `-84.0%`), `luta-starter` (`1.80 MiB` / `623.8 KiB` gz, `-84.0%`), `compose-material-3-gallery` (`5.00 MiB` / `1.50 MiB` gz, `-68.1%`), and `now-in-cmp` (`7.28 MiB` / `2.33 MiB` gz, `-57.5%`) with `0 B` `skiko.wasm`, `0` `<canvas>`, and `0` `IrLinkageError`s across Chromium, WebKit, and Firefox. See [Benchmarks](reference/benchmarks.md) and [Known Limitations](reference/known-limitations.md).

---

## Planned Post-`0.1.1`

- **Side-by-Side DOM vs. Canvas Workbench, Lockstep Oracle & M3 Parity Audit (`0.1.2`):** Interactive split-screen DOM vs. Canvas harness with synchronized input & live telemetry, Playwright CDP lockstep visual/performance oracle, static deployable comparison demo, `CompositingStrategy.Offscreen` fade masks (`BlendMode.DstIn`/`SrcIn`), two-bucket `drawWithContent` layering, and Compose M3/Foundation torture coverage (`HorizontalPager`, `ModalBottomSheet`, `PullToRefreshBox`, `TopAppBar` scroll behaviors, `DropdownMenu` in scrolling lists).
- **PWA `SaveableStateRegistry` Persistence & `RootForTest`:** Opt-in `sessionStorage` state restore across iOS standalone PWA cold kills and upstream `ComposeUiTest` support.

- **Sub-Second `hotRunJs` Accelerator:** Configuration cache in Tooling API IPC, `per-file` JS IR granularity, and mtime-filtered Vite graph invalidation.
- **Engine Bundle Pruning (`Optimization.Safe`):** Profile WasmGC symbols with Binaryen `wasm-opt --func-metrics` and prune unused upstream paths (current `Starter` shipped `.wasm` + `.js` is `343.4 KiB` gz on Kotlin `2.4.20`; primary `.wasm` on Kotlin `2.5.0` is `400.3 KiB` gz).
- **SSR, Hydration & Route Splitting:** Headless `webMain` `ServerDomComposeOwner` for static SSG and Edge/CDN workers (`LutaHead`, `__LUTA_STATE__`, `ClientOnly`), in-place `[data-luta-node]` hydration (`CLS = 0.00`), and JS/route splitting.
- **Kotlin `2.5.0` `KotlinBrowserBundler.NONE`:** Audit and test webpack-free opt-in against `luta-plugin`.
- **Standalone Kotlin Toolchain / Amper Plugin:** Blocked upstream on [`KTC-5949`](https://youtrack.jetbrains.com/issue/KTC-5949) (per-target dependency substitution and exclusions).
