<h1 align="center" style="border-bottom: none; margin-top: 0;">
  <img src="assets/logo.svg" width="42" height="42" alt="Luta Logo" align="absmiddle"/>
  <span style="vertical-align: middle; margin-left: 8px;">Luta</span>
</h1>

<p align="center">Native HTML DOM rendering engine for JetBrains Compose Multiplatform on Web (<code>wasmJs</code> and <code>js</code>).</p>

<p align="center">
  <a href="https://github.com/aryapreetam/luta/actions/workflows/release.yml">
    <img src="https://github.com/aryapreetam/luta/actions/workflows/release.yml/badge.svg" alt="Release status">
  </a>
  <a href="https://central.sonatype.com/artifact/io.github.aryapreetam.luta/luta-gradle-plugin">
    <img src="https://img.shields.io/maven-central/v/io.github.aryapreetam.luta/luta-gradle-plugin?label=Maven%20Central&color=blue" alt="Maven Central Version">
  </a>
  <a href="https://kotlinlang.org/docs/components-stability.html">
    <img src="https://kotl.in/badges/experimental.svg" alt="Kotlin Experimental">
  </a>
</p>
<video autoplay loop muted playsinline controls style="width: 100%; display: block; border: 0; outline: none; margin: 1.25rem 0;">
  <source src="assets/luta-demo-1080p.mp4" type="video/mp4" />
</video>
<p class="hero-links">
  <a href="demo/">Live Playground (DOM)</a> |
  <a href="demo-canvas/">Playground (Canvas 1.13)</a> |
  <a href="https://github.com/aryapreetam/luta-starter">Starter Template</a> |
  <a href="getting-started/quickstart/">Quickstart</a> |
  <a href="configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="reference/benchmarks/">Benchmarks</a> |
  <a href="reference/known-limitations/">Known Limitations</a> |
  <a href="blog/">Blog</a>
</p>

JetBrains' standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` is `7.07 MiB` raw / `2.93 MiB` gz in CMP `1.13.0`; `8.24 MiB` raw in CMP `1.10.1`) for pixel-uniform canvas rendering. Luta offers an opt-in web rendering mode (`Engine.DOM`, reversible via `Engine.CANVAS`) that maps Compose UI to native HTML DOM nodes (`<div>`, `<span>`, `<button>`, `<form>`, `<input>`, `<svg>`), while leaving Android, iOS, and Desktop targets on upstream Compose.

- Maps `commonMain` Compose container geometry (`DomLayoutClassifier`) to native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `translate3d` fallback, using CSS fast paths for shapes/blurs/opacity and `<svg>` for paths, gradients, and filters.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`), substitutes `ui`, `ui-graphics`, and `ui-skiko` while keeping upstream `ui-text` unmodified, validates production outputs with `validateWasmBinary`, defaults Binaryen to `Optimization.Safe`, and optionally emits `luta-manifest.json` SHA-384 SRI digests.
- Supports `LayoutDirection.Rtl`, `PlatformWindowInsets` (`safeDrawing`, `safeGestures`, `safeContent`, `ime`), `popstate` -> `NavigationEventDispatcher`, `Tab`/`Shift+Tab`/`Escape` focus traversal, multiline `Paragraph` `placeholderRects` / `InlineTextContent`, foreground `<input>`/`<textarea>` inside `<form data-luta-form="true" novalidate>` with 36 `ContentType` `autocomplete` tokens, `HtmlElementView` / `WebElementView`, and one-time dev-mode warnings (`DomDevDiagnostics`).
- Verified across Playwright Chromium, WebKit, and Firefox; includes Vite 8 dev tasks (`hotRunJs` with transitive multi-module watching and two-tier in-place `remember` + `rememberSaveable` preservation, `hotRunWasm`, `wasmJsViteRun`), `verifyWebParity`, and `wasmJsViteDistribution`.

---

## Live Zero-Skiko Playground

The embedded app below is compiled from [`samples/playground`](https://github.com/aryapreetam/luta/tree/main/samples/playground) (`commonMain` Compose Foundation -> `wasmJs`). Right-click any element inside it and open browser DevTools to inspect real HTML `<form>`, `<input>`, `<button>`, and `<svg>` nodes (`0` `<canvas>` elements, `0 B` `skiko.wasm`), test drag-selection, or compare directly against [Canvas 1.13.0 (`-Pluta.engine=CANVAS`)](https://aryapreetam.github.io/luta/demo-canvas/) compiled from the same code.

<div class="demo-embed-shell">
  <div class="demo-embed-bar">
    <span><strong>Live Kotlin/Wasm DOM Playground</strong> — <code>Engine.DOM</code></span>
    <span><a href="demo-canvas/" target="_blank" rel="noopener">Canvas 1.13</a> · <a href="demo/" target="_blank" rel="noopener">Open full page &rarr;</a></span>
  </div>
  <iframe class="demo-embed-frame" src="demo/" title="Luta Live Zero-Skiko Wasm Playground"></iframe>
</div>

---

## Measured Benchmarks (Canvas vs. DOM)

Measured on Luta `0.1.0` (Compose Multiplatform `1.13.0`, `Optimization.Safe`; `Starter` and `Playground` on Kotlin `2.4.20`, external apps on Kotlin `2.5.0`; DOM via `wasmJsViteDistribution`, Canvas via `wasmJsBrowserDistribution -Pluta.engine=CANVAS`, shipped `.wasm` + `.js` code payloads):

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Measured Web Vitals & Live Demos |
| :--- | :--- | :--- | :--- | :--- |
| [Starter](https://github.com/aryapreetam/luta/tree/main/samples/starter) *(Hello World floor)* | `7.07 MiB` -> **`0 B`** | `9.36 MiB` (`3.58 MiB` gz) | **`983.1 KiB`** (`343.4 KiB` gz) | **`-90.6%`** gz · Desktop `100/100/96/90` · FCP `265 ms` vs `1,058 ms` · [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3 template)* | `7.07 MiB` -> **`0 B`** | `10.08 MiB` (`3.81 MiB` gz) | **`1.80 MiB`** (`623.8 KiB` gz) | **`-84.0%`** gz · Desktop `99/100/100/90` · INP `481.6 ms` vs `791.5 ms` (`-39.2%`) · [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| [Playground](https://github.com/aryapreetam/luta/tree/main/samples/playground) *(6-Card Foundation)* | `7.07 MiB` -> **`0 B`** | `10.20 MiB` (`3.85 MiB` gz) | **`1.81 MiB`** (`628.3 KiB` gz) | **`-84.0%`** gz · Desktop `96/88/96/90` · INP `326.0 ms` vs `776.5 ms` (`-58.0%`) · [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `7.07 MiB` -> **`0 B`** | `13.32 MiB` (`4.68 MiB` gz) | **`5.00 MiB`** (`1.50 MiB` gz) | **`-68.1%`** gz · Desktop `72/70/96/90` · INP `772.6 ms` vs `2,029.5 ms` (`-61.9%`) · [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `7.07 MiB` -> **`0 B`** | `15.41 MiB` (`5.49 MiB` gz) | **`7.28 MiB`** (`2.33 MiB` gz) | **`-57.5%`** gz · Desktop `82/87/96/91` · INP `552.9 ms` vs `1,230.2 ms` (`-55.1%`) · [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

See [Benchmarks](reference/benchmarks.md) for Desktop/Mobile Lighthouse + `4x`-CPU INP Web Vitals, [Webpack vs. Vite](configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap), historical `0.0.2`/`0.0.3` baselines (including *Parikshan Showcase*), and reproduction commands.

---

## Quick Start

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts`:

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.1.0"
}
```

Ensure `mavenCentral()` is present in `settings.gradle.kts` under both `pluginManagement` and `dependencyResolutionManagement`.

### 2. Run & Build

```bash
# Fast dev loop via Kotlin/JS + Vite 8 (state-preserved in-place swap)
./gradlew hotRunJs

# Production Wasm distribution (0 KB skiko.wasm)
./gradlew wasmJsBrowserDistribution
```

Continue to [Installation](getting-started/installation.md) or [Quickstart](getting-started/quickstart.md) for complete setup instructions.
