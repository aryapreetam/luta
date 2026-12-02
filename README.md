<h1 align="center">
  <img src="docs/assets/logo.svg" width="42" height="42" alt="Luta Logo" align="absmiddle"/>&nbsp;Luta
</h1>

<p align="center">Zero-Skiko native HTML DOM and SVG rendering engine for JetBrains Compose Multiplatform on the Web (<code>wasmJs</code> and <code>js</code>).</p>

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

<p align="center">
  <a href="https://aryapreetam.github.io/luta/demo/">Live Wasm Demo</a> |
  <a href="https://aryapreetam.github.io/luta/getting-started/quickstart/">Quickstart</a> |
  <a href="https://aryapreetam.github.io/luta/configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="https://aryapreetam.github.io/luta/reference/architecture/">Architecture</a> |
  <a href="https://aryapreetam.github.io/luta/reference/benchmarks/">Benchmarks</a>
</p>

Standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` + `skiko.mjs`, ~8.8 MiB uncompressed / ~3.2 MiB gzipped before app code) and draws into a single `<canvas>` element. Luta replaces Skia on web targets with native HTML elements (`<div>`, `<span>`, `<button>`, `<input>`, `<svg>`), while keeping your Android, iOS, and Desktop targets untouched.

- Compiles standard `commonMain` Compose UI (`Box`, `Row`, `Column`, `BasicText`, `Material 3`) directly to HTML DOM and inline SVG.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`); Android, iOS, and Desktop builds remain on upstream Compose.
- Mounts native `<input>` elements for text editing (browser autofill, spellcheck, Indic/CJK IMEs) and dispatches clicks synchronously inside native browser events.
- Includes a Vite 8 dev server (`hotRunJs`, `hotRunWasm`) with state-preserved in-place JS updates (`rememberSaveable`) and production bundling (`wasmJsViteDistribution`).

---

## Measured Baseline (`samples/starter`)

Measured directly on [`samples/starter`](samples/starter) (Compose Multiplatform `1.10.1`, Kotlin `2.3.21`):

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

---

## Quick Start

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts`:

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.0.1"
}
```

Ensure `mavenCentral()` is enabled in `settings.gradle.kts` (`dependencyResolutionManagement` and `pluginManagement`).

Configure `wasmJs` (for production) and optionally `js` (for faster local hot reload):

```kotlin
kotlin {
  @OptIn(ExperimentalWasmDsl::class)
  wasmJs {
    browser()
    binaries.executable()
  }

  js {
    browser()
    binaries.executable()
  }

  sourceSets {
    commonMain.dependencies {
      implementation(compose.runtime)
      implementation(compose.foundation)
      implementation(compose.ui)
    }
  }
}
```

### 2. Run in Development

```bash
# Fast dev loop via Kotlin/JS + Vite 8 (in-place state-preserved swap)
./gradlew hotRunJs

# Kotlin/Wasm dev loop via Vite 8 (full page reload)
./gradlew hotRunWasm

# Direct static Vite serve for Kotlin/Wasm without file watching
./gradlew wasmJsViteRun
```

### 3. Build for Production

```bash
# Standard Compose Multiplatform Wasm distribution (0 KB skiko.wasm)
./gradlew wasmJsBrowserDistribution

# Or bundle with Vite 8 + Rolldown
./gradlew wasmJsViteDistribution
```

---

## Configuration

No configuration block is required for default behavior (`Engine.DOM`, `ReloadMode.HMR`, port `5173`).

```kotlin
import io.github.aryapreetam.luta.gradle.Engine
import io.github.aryapreetam.luta.gradle.ReloadMode

luta {
  // Engine.DOM (default) or Engine.CANVAS (disables Luta and keeps Skiko)
  engine.set(Engine.DOM)

  // Optional — only valid when engine is Engine.DOM
  devServer {
    // HMR (default), FULL_RELOAD, or DISABLED (pure DOM engine mode)
    reloadMode.set(ReloadMode.HMR)
    port.set(5173)
    viteVersion.set("8.3.4")
  }
}
```

| `ReloadMode` | Behavior |
| :--- | :--- |
| `HMR` *(default)* | Watches `.kt` files, recompiles incrementally, and swaps JS modules in-place preserving `rememberSaveable` state. Falls back to full reload on Wasm or swap failure. |
| `FULL_RELOAD` | Watches `.kt` files, recompiles incrementally, and triggers a full browser page reload (no HMR client script injected). |
| `DISABLED` | Disables `hotRunJs`/`hotRunWasm` and skips `-Xir-build-cache` injection. Keeps pure zero-Skiko DOM compilation, `wasmJsViteRun`, and production builds active. |

---

## Current Scope & Limitations (`0.0.1`)

- **Compose Multiplatform version:** `0.0.1` targets **Compose Multiplatform `1.10.1` only** (built against `compose-multiplatform-core` `1.10.1`; verified on Kotlin `2.3.21`, Gradle `9.3.1`, JDK 17+). Other Compose Multiplatform versions are not supported in `0.0.1`.
- **Layout model:** `0.0.1` emits coordinate-positioned DOM nodes (`translate3d`). Native CSS Flexbox mapping for `Row`/`Column`/`Box` is scheduled next.
- **State preservation on HMR:** `rememberSaveable` state persists across in-place JS swaps; plain `remember` state resets on remount.
- **Dev server requirement:** Vite tasks (`hotRunJs`, `hotRunWasm`, `wasmJsViteRun`, `wasmJsViteDistribution`) require Node.js (`npx`) on `PATH`. Standard Gradle tasks (`wasmJsBrowserDistribution`, `jsBrowserDistribution`) do not.
- **SSR:** Server-Side Rendering and hydration are not included in `0.0.1`.

---

## License

Apache License 2.0 © 2026 Preetam Bhosle. See [LICENSE](./LICENSE) for details.
