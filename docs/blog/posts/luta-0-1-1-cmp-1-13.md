---
date: 2027-01-01
description: Luta 0.1.1 targets Compose Multiplatform 1.13.0 and Kotlin 2.4.20/2.5.0 with 0 B skiko.wasm, cuts shipped gzip payloads by 57.5% to 90.6% vs. Canvas, and adds mobile touch/PWA support, live GraphicsLayer animations, rich text spans, RTL, back navigation, and 3-browser CI.
categories:
  - Releases
  - Architecture
---

# Luta `0.1.1`: Compose Multiplatform `1.13.0` and Kotlin `2.5.0`

Luta `0.1.1` moves the zero-Skiko DOM web engine to Compose Multiplatform `1.13.0` and fixes mobile browser touch scrolling, dynamic viewports, and animation rendering across desktop and mobile browsers. Core web artifacts compile on Kotlin `2.4.20` and run with both Kotlin `2.4.20` and Kotlin `2.5.0` apps, with `0 B` `skiko.wasm` and zero changes to your `commonMain` code.

<!-- more -->

## Compose Multiplatform `1.13.0` Alignment

In Compose Multiplatform `1.13.0`, JetBrains split Skia bindings out of `compose:ui:ui-text` into a separate `compose:ui:ui-skiko` module backed by `PlatformTextRegistry`. Luta `0.1.1` follows that boundary:

- Applying `id("io.github.aryapreetam.luta") version "0.1.1"` substitutes `ui`, `ui-graphics`, and `ui-skiko` on web configurations (`wasmJs` and `js`) while leaving upstream `compose:ui:ui-text:1.13.0`, `foundation`, and `material3` untouched.
- Android, iOS, and Desktop targets stay on standard upstream Compose Multiplatform.
- Because `0.1.x` targets Compose Multiplatform `1.13.*` only, Gradle fails fast if a web configuration resolves another Compose minor version (`1.10.x`–`1.12.x` or `1.14.x`). Pass `-Pluta.allowComposeVersionMismatch=true` to downgrade that check to a warning during testing, or stay on Luta `0.0.3` for CMP `1.10.1`.

---

## Measured Canvas vs. DOM (`CMP 1.13.0`, `Optimization.Safe`)

Shipped `.wasm` + `.js` executables (`gzip` level `6`, excluding `.js.map` and shared `composeResources/`) plus Lighthouse `12.6.1` Desktop and `4x`-CPU Mobile INP numbers captured on the `0.1.0` CMP `1.13.0` baseline (`Starter` and `Playground` on Kotlin `2.4.20`, external apps on Kotlin `2.5.0`; `skiko.wasm` in CMP `1.13.0` Canvas is `7.07 MiB` raw / `2.93 MiB` gz; `0.1.1` keeps the same baseline with `Starter` prod `.wasm` at `349.1 KiB` gz vs. `343.4 KiB` gz in `0.1.0`):

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Reduction & Measured Web Vitals |
| :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `7.07 MiB` -> **`0 B`** | `9.36 MiB` (`3.58 MiB` gz) | **`983.1 KiB`** (`343.4 KiB` gz) | **`-90.6%`** gz · Desktop `100/100/96/90` · FCP `265 ms` vs `1,058 ms` |
| [`luta-starter`](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `7.07 MiB` -> **`0 B`** | `10.08 MiB` (`3.81 MiB` gz) | **`1.80 MiB`** (`623.8 KiB` gz) | **`-84.0%`** gz · Desktop `99/100/100/90` · INP `481.6 ms` vs `791.5 ms` (`-39.2%`) |
| Playground *(6-Card Foundation)* | `7.07 MiB` -> **`0 B`** | `10.20 MiB` (`3.85 MiB` gz) | **`1.81 MiB`** (`628.3 KiB` gz) | **`-84.0%`** gz · Desktop `96/88/96/90` · INP `326.0 ms` vs `776.5 ms` (`-58.0%`) |
| [`compose-material-3-gallery`](https://github.com/aryapreetam/compose-material-3-gallery) | `7.07 MiB` -> **`0 B`** | `13.32 MiB` (`4.68 MiB` gz) | **`5.00 MiB`** (`1.50 MiB` gz) | **`-68.1%`** gz · Desktop `72/70/96/90` · INP `772.6 ms` vs `2,029.5 ms` (`-61.9%`) |
| [`now-in-cmp`](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `7.07 MiB` -> **`0 B`** | `15.41 MiB` (`5.49 MiB` gz) | **`7.28 MiB`** (`2.33 MiB` gz) | **`-57.5%`** gz · Desktop `82/87/96/91` · INP `552.9 ms` vs `1,230.2 ms` (`-55.1%`) |

Three notes from the benchmark pass:

1. **Zero layout shift on `Playground`:** Reading viewport width before Frame 1 fixed an initial-width reflow under CSS Flexbox/Grid, bringing `Playground` DOM `CLS` to **`0.0000`** on both Desktop and Mobile.
2. **Real LCP on *Now in Android CMP*:** `now-in-cmp` DOM recorded Desktop **`82 / 87 / 96 / 91`** (`LCP 2,020 ms`) compared with `NO_LCP` on Canvas.
3. **Kotlin `2.5.0` binary size overhead:** Consumer apps compiled on Kotlin `2.5.0` currently produce larger `.wasm` binaries than `2.4.20` (`Starter` primary `.wasm` is `400.3 KiB` gz on `2.5.0` vs. `335.5 KiB` gz on `2.4.20`). Bundle pruning under `Optimization.Safe` is planned post-`0.1.1`.

---

## Mobile Web, PWA, and Browser Runtime Updates

- **Mobile touch, scroll, and IME:** Multi-touch pointer tracking (`Touch`, `Stylus`, `Mouse`), reliable touch scrolling without sticky hover or accidental text selection on touchscreens, iOS Safari `< 16px` input auto-zoom prevention, and improved Android virtual keyboard deletion/replacement.
- **Dynamic mobile viewports & PWAs:** Full-viewport clamping keeps bottom navigation bars visible during Chrome Android and iOS Safari toolbar/keyboard transitions, automatically activates safe-area insets for `viewport-fit=cover` and standalone PWAs, and removes `[data-luta-splash]` screens after the first layout pass. See the [Mobile Web & PWA guide](../../guides/pwa.md).
- **Live `GraphicsLayer` animations & frame rate:** `Modifier.animateItem()`, `rememberGraphicsLayer()`, and `DrawScope.drawLayer()` stay synchronized live across frames, and dirty-subtree redrawing avoids repainting unchanged nodes on animated indicators such as loading spinners (measured `17 FPS` -> `60 FPS` on `now-in-cmp` on Android Chrome).
- **Rich text, clipping & layout:** `AnnotatedString` `SpanStyle` / `LinkAnnotation` runs, gradient `Brush` text, `InlineTextContent`, general `ClipOp.Difference` clipping, and `ContentScale.Crop` image clipping.
- **Browser integration & accessibility:** Dynamic `LayoutDirection.Rtl`, browser back (`popstate`) wired to `NavigationEventDispatcher`, `PlatformWindowInsets`, `LocalLifecycleOwner`, floating text toolbar (`LocalTextToolbar`), `Tab` / `Shift+Tab` / `Escape` focus traversal across Compose and `HtmlElementView`, light-DOM modal dialogs (`role="dialog"`, `aria-modal="true"`), strict-CSP `Uint8Array` webfont loading, and one-time dev-mode warnings when an app calls an unsupported Canvas-only API.
- **Security & verification:** Optional `luta-manifest.json` SHA-256 / SHA-384 Subresource Integrity digests on `wasmJsViteDistribution` (`emitAssetManifest = true`), plus automated Playwright verification across Desktop and Mobile Chromium, WebKit, and Firefox.

---

## Known Limitations & Remaining Gaps

- **Gradle-only (`KTC-5949`):** Standalone Kotlin Toolchain / Amper is unsupported until it adds per-target dependency substitution and exclusions.
- **Kotlin `2.5.0` `KotlinBrowserBundler.NONE`:** Webpack-free opt-in bundling has not yet been tested against `luta-plugin`.
- **Unsupported Canvas/WebGL APIs:** `drawVertices`, `RuntimeShader`, `ImageShader`, `CompositeShader`, `ProgressiveBlurEffect`, `WebGLRenderTarget`, `dragAndDropManager`, and `ComposeUiTest` (`rootForTest`) are unavailable on `Engine.DOM`. Use `HtmlElementView` (`<canvas>`) or switch to `engine.set(Engine.CANVAS)` when an app depends on them.
- **Queued post-`0.1.1` parity work:** `CompositingStrategy.Offscreen` / `saveLayer` alpha-mask fades (`BlendMode.DstIn`/`SrcIn`), `Paint` blur mask filters, interleaved multi-layer `Modifier.drawWithContent` over child nodes, dynamic browser `fontScale`, automatic iOS standalone PWA state restore across background kills, SSR/hydration, and side-by-side DOM vs. Canvas parity audits for additional Material 3 / Foundation widgets (`HorizontalPager`, `ModalBottomSheet`, `PullToRefreshBox`, `TopAppBar` scroll behaviors, `DropdownMenu` in scrolling lists).

Full capability coverage lives in [Known Limitations](../../reference/known-limitations.md) and [Benchmarks](../../reference/benchmarks.md). Report regressions on CMP `1.13.0` or Kotlin `2.5.0` via [GitHub Issues](https://github.com/aryapreetam/luta/issues).
