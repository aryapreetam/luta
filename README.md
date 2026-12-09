<h1 align="center">
  <img src="docs/assets/logo.svg" width="42" height="42" alt="Luta Logo" align="absmiddle"/>&nbsp;Luta
</h1>

<p align="center">Native HTML DOM rendering engine for JetBrains Compose Multiplatform on the Web (<code>wasmJs</code> and <code>js</code>).</p>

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

https://github.com/user-attachments/assets/07fd554a-7e6c-457e-9e5d-0d188732bff1

<p align="center">
  <a href="https://aryapreetam.github.io/luta/demo/">Live Playground (DOM)</a> |
  <a href="https://aryapreetam.github.io/luta/demo-canvas/">Playground (Canvas 1.10)</a> |
  <a href="https://aryapreetam.github.io/luta/playground-canvas-latest/">Playground (Canvas 1.13 / Kotlin 2.5)</a> |
  <a href="https://github.com/aryapreetam/luta-starter">Starter Template</a> |
  <a href="https://aryapreetam.github.io/luta/getting-started/quickstart/">Quickstart</a> |
  <a href="https://aryapreetam.github.io/luta/configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="https://aryapreetam.github.io/luta/reference/benchmarks/">Benchmarks</a> |
  <a href="https://aryapreetam.github.io/luta/blog/">Blog</a>
</p>

JetBrains' standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` + `skiko.mjs`, `9,058 KiB` raw / `3,276 KiB` gzipped before app code) for pixel-uniform canvas drawing. Luta provides an optional web rendering mode (`Engine.DOM`, switchable back to `Engine.CANVAS`) that emits native HTML elements (`<div>`, `<span>`, `<button>`, `<svg>`) instead, while keeping Android, iOS, and Desktop targets untouched.

- Compiles standard `commonMain` Compose UI directly to real HTML DOM elements: maps container geometry (`DomLayoutClassifier`) to native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `translate3d` fallback, uses CSS fast paths for shapes/blurs/opacity, and emits `<svg>` for vector paths, gradients, and color filters.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`); Android, iOS, and Desktop builds remain on upstream Compose.
- Mounts foreground `<input>` (`singleLine` / `type="password"` wrapped in `<form data-luta-form="true" novalidate>`) and `<textarea>` controls inside `innerTextField` bounds on focus for OS/browser IME composition, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z` shortcuts, `ContentType` -> HTML `autocomplete` (36 tokens) + `DomAutofillManager`, and drag-selection while leaving Material 3 decorations intact; enables `user-select: text` on static copy, mounts native `HTMLElement`s via `WebElementView`, and dispatches clicks synchronously inside native browser events.
- Includes Vite 8 dev server tasks (`hotRunJs` watching transitive multi-module `src/` directories with two-tier in-place JS HMR preserving `remember` and `rememberSaveable` state, `hotRunWasm`, `wasmJsViteRun`), `verifyWebParity` (JS vs. Wasm DOM/rect/style/pixel gate), `Optimization.Safe` (default IEEE 754 + trap-preserving Binaryen config) / `Optimization.Aggressive`, and `validateWasmBinary` before production bundling (`wasmJsViteDistribution`, `wasmJsBrowserDistribution`).

---

## Measured Benchmarks (Canvas vs. DOM)

The table below shows full Lighthouse + Vite measurements captured on `0.0.2` (Compose Multiplatform `1.10.1`, Kotlin `2.3.21`; DOM via `wasmJsViteDistribution`, Canvas baseline from the same code via `wasmJsBrowserDistribution -Pluta.engine=CANVAS`). In `0.0.3`, `Optimization.Safe` (default) preserves IEEE 754 arithmetic and runtime traps alongside Phase 2 CSS Flexbox/Grid and `<form>`/`autocomplete`: Vite totals measure **`982.2 KiB` raw / `328.6 KiB` gz** on `Starter` and **`1.93 MiB` raw / `620.1 KiB` gz** on `Playground` (compared to **`3,959.8 KiB` gz** for Playground on CMP `1.13.0` + Kotlin `2.5.0` Canvas; see [Benchmarks](docs/reference/benchmarks.md) for all `0.0.3` and CMP `1.13` numbers).

| Application | Skiko `.wasm` (Canvas -> DOM) | `.wasm` + `.js` Raw | `.wasm` + `.js` Gzip | Measured Web Vitals & Live Demos |
| :--- | :--- | :--- | :--- | :--- |
| [Starter](samples/starter) *(Hello World floor)* | `8.24 MiB` -> **`0 B`** | `9.86 MiB` -> **`937.7 KiB`** | `3.61 MiB` -> **`313.9 KiB`** | **`-91.5%`** gz · Desktop `100/100/96/90` · FCP `261 ms` vs `1,043 ms` · [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3 template)* | `8.24 MiB` -> **`0 B`** | `10.59 MiB` -> **`1.74 MiB`** | `3.81 MiB` -> **`554.2 KiB`** | **`-85.8%`** gz · Desktop `99/100/100/90` · INP `17.5 ms` vs `90.0 ms` (`-80.6%`) · [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| [Playground](samples/playground) *(6-Card Foundation)* | `8.24 MiB` -> **`0 B`** | `10.87 MiB` -> **`1.84 MiB`** | `3.90 MiB` -> **`591.5 KiB`** | **`-85.2%`** gz · Desktop FCP `958 ms` vs `2,306 ms` · INP `16.7 ms` · [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Parikshan Showcase](https://github.com/aryapreetam/parikshan) | `8.24 MiB` -> **`0 B`** | `13.64 MiB` -> **`4.77 MiB`** | `4.60 MiB` -> **`1.34 MiB`** | **`-71.0%`** gz · Mobile INP `63.0 ms` vs `197.1 ms` (`-68.0%`) · [DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `8.24 MiB` -> **`0 B`** | `14.17 MiB` -> **`5.26 MiB`** | `4.67 MiB` -> **`1.44 MiB`** | **`-69.2%`** gz · Desktop FCP `338 ms` vs `838 ms` · [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `8.24 MiB` -> **`0 B`** | `16.43 MiB` -> **`7.57 MiB`** | `5.52 MiB` -> **`2.27 MiB`** | **`-58.8%`** gz · Mobile INP `210.2 ms` vs `770.2 ms` (`-72.7%`) · [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

See [Benchmarks](docs/reference/benchmarks.md) for full Desktop/Mobile Core Web Vitals (`FCP`, `LCP`, `CLS`, `TBT`, `INP`) and [Webpack vs. Vite comparison](docs/configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap).

---

## Quick Start

Want a pre-configured multiplatform template (Android, iOS, Desktop, Web) pinned to Kotlin `2.3.21` + Compose Multiplatform `1.10.1`? Start from [**`aryapreetam/luta-starter`**](https://github.com/aryapreetam/luta-starter) (`Use this template`).

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts` (or across all KMP subprojects in a multi-module build — see [Installation](docs/getting-started/installation.md)):

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.0.3"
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

No configuration block is required for default behavior (`Engine.DOM`, `Optimization.Safe`, `ReloadMode.HMR`, port `5173`).

```kotlin
import io.github.aryapreetam.luta.gradle.Engine
import io.github.aryapreetam.luta.gradle.Optimization
import io.github.aryapreetam.luta.gradle.ReloadMode

luta {
  // Engine.DOM (default) or Engine.CANVAS (disables Luta and keeps Skiko)
  engine.set(Engine.DOM)

  // Optimization.Safe (default, strict IEEE 754 + traps) or Optimization.Aggressive
  optimization.set(Optimization.Safe)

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
| `HMR` *(default)* | Watches `.kt` files, recompiles incrementally, and swaps JS modules in-place preserving both plain `remember` and `rememberSaveable` state via a persistent `Composition` (falling back to `SaveableStateRegistry` remount on structural slot shifts, or full reload on Wasm / swap error). |
| `FULL_RELOAD` | Watches `.kt` files, recompiles incrementally, and triggers a full browser page reload (no HMR client script injected). |
| `DISABLED` | Disables `hotRunJs`/`hotRunWasm` and skips `-Xir-build-cache` injection. Keeps pure zero-Skiko DOM compilation, `wasmJsViteRun`, and production builds active. |

---

## Current Scope & Limitations (`0.0.3`)

- **Compose Multiplatform version:** `0.0.3` targets **Compose Multiplatform `1.10.1`** and **Kotlin `2.3.21`** (verified on Gradle `9.3.1`, JDK 17+). Projects on this configuration run with `Engine.DOM` and can switch back to `Engine.CANVAS` with zero `.kt` changes; other Compose Multiplatform versions emit a warning and may fail to link. Compose Multiplatform `1.13` / Kotlin `2.5` alignment is planned for [`0.1.0`](https://aryapreetam.github.io/luta/roadmap/#upstream-baseline-alignment-010).
- **Engine & optimization toggles in CI:** Override the active engine or Binaryen policy without modifying `build.gradle.kts` via `-Pluta.engine=CANVAS|DOM` or `-Pluta.optimization=Safe|Aggressive`.
- **Layout model:** `0.0.3` synthesizes native CSS Flexbox (`display: flex`) and Grid (`display: grid`) containers directly from numeric Compose geometry with `<= 0.1px` `translate3d` fallback for overlapping or transformed nodes.
- **Audited platform gaps:** `WindowInsets` (`visualViewport` / safe-area insets), `LayoutDirection.Rtl`, `Tab`/`Shift+Tab` keyboard focus traversal, `popstate` `BackHandler`, `dragAndDropManager`, `Paragraph` `placeholderRects`/multiline offset queries, `rootForTest`/`ComposeUiTest`, `drawVertices`, and `RuntimeShader` remain partial or unsupported in `0.0.3`. See the full [Capability Matrix & Known Limitations](docs/reference/known-limitations.md).
- **State preservation on HMR:** `hotRunJs` watches transitive multi-module `src/` directories and keeps the root `Composition` alive via a static generation `CompositionLocal`, preserving both plain `remember` and `rememberSaveable` state across value, styling, and layout edits with `0` browser reloads (falling back automatically to `SaveableStateRegistry` remount on structural `SlotTable` shifts). `hotRunWasm` performs a full page reload.
- **Dev server requirement:** Vite tasks (`hotRunJs`, `hotRunWasm`, `wasmJsViteRun`, `wasmJsViteDistribution`) require Node.js (`npx`) on `PATH`; `validateWasmBinary` uses KGP's managed Node runtime or `node` on `PATH`. Standard Gradle tasks (`wasmJsBrowserDistribution` without Vite) do not require `npx`.
- **SSR:** Server-Side Rendering and hydration are not included in `0.0.3`.

---

## License

Apache License 2.0 © 2026 Preetam Bhosle. See [LICENSE](./LICENSE) for details and [CONTRIBUTING.md](./CONTRIBUTING.md) for local build, packaging, and publishing workflows.
