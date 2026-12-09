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
  <a href="demo-canvas/">Playground (Canvas 1.10)</a> |
  <a href="playground-canvas-latest/">Playground (Canvas 1.13 / Kotlin 2.5)</a> |
  <a href="https://github.com/aryapreetam/luta-starter">Starter Template</a> |
  <a href="getting-started/quickstart/">Quickstart</a> |
  <a href="configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="reference/benchmarks/">Benchmarks</a> |
  <a href="reference/known-limitations/">Known Limitations</a> |
  <a href="blog/">Blog</a>
</p>

JetBrains' standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` is `8.24 MiB` raw / `3.13 MiB` gz in CMP `1.10.1`, or `7.07 MiB` raw / `2.89 MiB` gz in CMP `1.13.0`) for pixel-uniform canvas rendering. Luta offers an opt-in web rendering mode (`Engine.DOM`, reversible via `Engine.CANVAS`) that maps Compose UI to native HTML DOM nodes (`<div>`, `<span>`, `<button>`, `<form>`, `<input>`, `<svg>`), while leaving Android, iOS, and Desktop targets on upstream Compose.

- Maps `commonMain` Compose container geometry (`DomLayoutClassifier`) to native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `translate3d` fallback, using CSS fast paths for shapes/blurs/opacity and `<svg>` for paths, gradients, and filters.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`), verifies production outputs with `validateWasmBinary`, and defaults Binaryen to `Optimization.Safe` (preserving IEEE 754 semantics and traps).
- Mounts foreground `<input>` (`singleLine` / `type="password"` inside `<form data-luta-form="true" novalidate>` with 36 `ContentType` `autocomplete` tokens) and `<textarea>` controls inside `innerTextField` bounds for OS/browser IMEs, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z`, and drag-selection; enables `user-select: text` on static copy, mounts `WebElementView` inside its `LayoutNode` DOM subtree, and dispatches clicks synchronously inside native browser events.
- Includes Vite 8 dev tasks (`hotRunJs` with transitive multi-module watching and two-tier in-place `remember` + `rememberSaveable` preservation, `hotRunWasm`, `wasmJsViteRun`), `verifyWebParity`, and `wasmJsViteDistribution`.

---

## Live Zero-Skiko Playground

The embedded app below is compiled from [`samples/playground`](https://github.com/aryapreetam/luta/tree/main/samples/playground) (`commonMain` Compose Foundation -> `wasmJs`). Right-click any element inside it and open browser DevTools to inspect real HTML `<form>`, `<input>`, `<button>`, and `<svg>` nodes (`0` `<canvas>` elements, `0 B` `skiko.wasm`), test drag-selection, or compare directly against [Canvas 1.10.1 (`-Pluta.engine=CANVAS`)](https://aryapreetam.github.io/luta/demo-canvas/) and [Canvas 1.13.0 + Kotlin 2.5 (`-PcmpProfile=1.13`)](https://aryapreetam.github.io/luta/playground-canvas-latest/) compiled from the same code.

<div class="demo-embed-shell">
  <div class="demo-embed-bar">
    <span><strong>Live Kotlin/Wasm DOM Playground</strong> — <code>Engine.DOM</code></span>
    <span><a href="demo-canvas/" target="_blank" rel="noopener">Canvas 1.10</a> · <a href="playground-canvas-latest/" target="_blank" rel="noopener">Canvas 1.13 (Kotlin 2.5)</a> · <a href="demo/" target="_blank" rel="noopener">Open full page &rarr;</a></span>
  </div>
  <iframe class="demo-embed-frame" src="demo/" title="Luta Live Zero-Skiko Wasm Playground"></iframe>
</div>

---

## Measured Benchmarks (Canvas vs. DOM)

Measured on Compose Multiplatform `1.10.1` and Kotlin `2.3.21` (DOM via `wasmJsViteDistribution`, Canvas via `wasmJsBrowserDistribution -Pluta.engine=CANVAS`, shipped `.wasm` + `.js` code payloads):

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Measured Web Vitals & Live Demos |
| :--- | :--- | :--- | :--- | :--- |
| [Starter](https://github.com/aryapreetam/luta/tree/main/samples/starter) *(Hello World floor)* | `8.24 MiB` -> **`0 B`** | `9.86 MiB` (`3.61 MiB` gz) | **`937.7 KiB`** (`313.9 KiB` gz) | **`-91.5%`** gz · Desktop `100/100/96/90` · FCP `261 ms` vs `1,043 ms` · [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3 template)* | `8.24 MiB` -> **`0 B`** | `10.59 MiB` (`3.81 MiB` gz) | **`1.74 MiB`** (`554.2 KiB` gz) | **`-85.8%`** gz · Desktop `99/100/100/90` · INP `17.5 ms` vs `90.0 ms` (`-80.6%`) · [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| [Playground](https://github.com/aryapreetam/luta/tree/main/samples/playground) *(6-Card Foundation)* | `8.24 MiB` -> **`0 B`** | `10.87 MiB` (`3.90 MiB` gz) | **`1.84 MiB`** (`591.5 KiB` gz) | **`-85.2%`** gz · Desktop FCP `958 ms` vs `2,306 ms` · INP `16.7 ms` · [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Parikshan Showcase](https://github.com/aryapreetam/parikshan) | `8.24 MiB` -> **`0 B`** | `13.64 MiB` (`4.60 MiB` gz) | **`4.77 MiB`** (`1.34 MiB` gz) | **`-71.0%`** gz · Mobile INP `63.0 ms` vs `197.1 ms` (`-68.0%`) · [DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `8.24 MiB` -> **`0 B`** | `14.17 MiB` (`4.67 MiB` gz) | **`5.26 MiB`** (`1.44 MiB` gz) | **`-69.2%`** gz · Desktop FCP `338 ms` vs `838 ms` · Mobile INP `124.2 ms` · [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `8.24 MiB` -> **`0 B`** | `16.43 MiB` (`5.52 MiB` gz) | **`7.57 MiB`** (`2.27 MiB` gz) | **`-58.8%`** gz · Mobile INP `210.2 ms` vs `770.2 ms` (`-72.7%`) · [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

See [Benchmarks](reference/benchmarks.md) for Desktop/Mobile Lighthouse + INP Web Vitals, [Webpack vs. Vite](configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap), and reproduction commands.

---

## Quick Start

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts`:

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.0.3"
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
