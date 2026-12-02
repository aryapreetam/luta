<h1 align="center" style="border-bottom: none; margin-top: 0;">
  <img src="assets/logo.svg" width="42" height="42" alt="Luta Logo" align="absmiddle"/>
  <span style="vertical-align: middle; margin-left: 8px;">Luta</span>
</h1>

<p align="center">Zero-Skiko native HTML DOM and SVG rendering engine for JetBrains Compose Multiplatform on Web (<code>wasmJs</code> and <code>js</code>).</p>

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

<p class="hero-links">
  <a href="demo/">Live Wasm Demo</a> |
  <a href="getting-started/quickstart/">Quickstart</a> |
  <a href="configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="reference/architecture/">Architecture</a> |
  <a href="reference/benchmarks/">Benchmarks</a>
</p>

Standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` + `skiko.mjs`, 9,058 KiB raw / 3,276 KiB gzipped before app code) and draws into a single `<canvas>` element. Luta replaces Skia on web targets with native HTML elements (`<div>`, `<span>`, `<button>`, `<input>`, `<svg>`), while leaving Android, iOS, and Desktop targets on upstream Compose.

- Compiles `commonMain` Compose UI (`Box`, `Row`, `Column`, `BasicText`, `Canvas`, `clickable`, `border`, `clip`) to real HTML DOM nodes and inline SVG.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`) with zero changes to mobile or desktop builds.
- Mounts native `<input>` elements on focus (browser autofill, spellcheck, Indic/CJK IMEs) and dispatches clicks synchronously inside native browser events.
- Includes Vite 8 dev tasks (`hotRunJs` with in-place `rememberSaveable` state preservation, `hotRunWasm`, `wasmJsViteRun`) and production bundling (`wasmJsViteDistribution`).

---

## Live Zero-Skiko Demo

The embedded app below is compiled from [`samples/demo`](https://github.com/aryapreetam/luta/tree/main/samples/demo) (`commonMain` Compose Multiplatform -> `wasmJs`). Right-click any element inside it and open browser DevTools to inspect real HTML and SVG nodes (`0` `<canvas>` elements, `0 KB` `skiko.wasm`).

<div class="demo-embed-shell">
  <div class="demo-embed-bar">
    <span><strong>Live Kotlin/Wasm DOM Output</strong> — <code>Engine.DOM</code></span>
    <a href="demo/" target="_blank" rel="noopener">Open full page &rarr;</a>
  </div>
  <iframe class="demo-embed-frame" src="demo/" title="Luta Live Zero-Skiko Wasm Demo"></iframe>
</div>

---

## Measured Baseline (`samples/starter`)

Measured directly on [`samples/starter`](https://github.com/aryapreetam/luta/tree/main/samples/starter) (Compose Multiplatform `1.10.1`, Kotlin `2.3.21`):

| Metric | Luta (`Engine.DOM`, `wasmJs`) | CMP `1.10.1` Skiko Runtime Alone (`Engine.CANVAS`) |
| :--- | :--- | :--- |
| `skiko.wasm` | **0 KB (excluded)** | 8,440 KiB (3,208 KiB gzipped) |
| `skiko.mjs` | **0 KB (excluded)** | 618 KiB (68 KiB gzipped) |
| App `.wasm` | 861 KiB (288 KiB gzipped) | *(plus compiled app `.wasm`)* |
| App `.js` | 16.6 KiB (5.0 KiB gzipped) | *(plus compiled app `.js`)* |
| **Total shipped `.wasm` + `.js`** | **878 KiB (293 KiB gzipped)** | **9,058 KiB+ (3,276 KiB+ gzipped)** |

Headless Chromium Lighthouse audit on `samples/starter` (`Engine.DOM`):
- **Scores:** Performance `98` · Accessibility `98` · Best Practices `96` · SEO `90`
- **Core Web Vitals:** FCP `0.3s` (`299 ms`) · TBT `20 ms` · CLS `0`

See [Benchmarks](reference/benchmarks.md) for reproduction commands.

---

## Quick Start

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts`:

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.0.1"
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
