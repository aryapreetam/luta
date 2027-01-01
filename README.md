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

https://github.com/user-attachments/assets/ca920bcb-78aa-4992-a4e3-116575f3e978

<p align="center">
  <a href="https://aryapreetam.github.io/luta/demo/">Live Playground (DOM)</a> |
  <a href="https://aryapreetam.github.io/luta/demo-canvas/">Playground (Canvas 1.13)</a> |
  <a href="https://github.com/aryapreetam/luta-starter">Starter Template</a> |
  <a href="https://aryapreetam.github.io/luta/getting-started/quickstart/">Quickstart</a> |
  <a href="https://aryapreetam.github.io/luta/configuration/gradle-plugin/">Gradle Plugin DSL</a> |
  <a href="https://aryapreetam.github.io/luta/reference/benchmarks/">Benchmarks</a> |
  <a href="https://aryapreetam.github.io/luta/blog/">Blog</a>
</p>

JetBrains' standard Compose Multiplatform for Web ships the Skia WebAssembly runtime (`skiko.wasm` is `7.07 MiB` raw / `2.93 MiB` gz in Compose Multiplatform `1.13.0`; `8.24 MiB` raw in `1.10.1`) for pixel-uniform canvas drawing. Luta provides an optional web rendering mode (`Engine.DOM`, switchable back to `Engine.CANVAS`) that emits native HTML elements (`<div>`, `<span>`, `<button>`, `<form>`, `<input>`, `<svg>`) instead, while keeping Android, iOS, and Desktop targets untouched.

- Compiles standard `commonMain` Compose UI directly to real HTML DOM elements: maps container geometry (`DomLayoutClassifier`) to native CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `translate3d` fallback, uses CSS fast paths for shapes/blurs/opacity, emits `<svg>` for vector paths, gradients, and color filters, and handles `LayoutDirection.Rtl`, `PlatformWindowInsets`, `popstate` back navigation, `Tab`/`Shift+Tab` focus traversal, and multiline `Paragraph` `placeholderRects`.
- Excludes `org.jetbrains.skiko` strictly on web configurations (`wasmJs*`, `js*`) and substitutes `ui`, `ui-graphics`, and `ui-skiko` while leaving upstream `ui-text`, `foundation`, and `material3` unmodified; Android, iOS, and Desktop builds remain on upstream Compose.
- Mounts foreground `<input>` (`singleLine` / `type="password"` wrapped in `<form data-luta-form="true" novalidate>`) and `<textarea>` controls inside `innerTextField` bounds on focus for OS/browser IME composition, Google Input Tools, `Cmd/Ctrl+A/C/X/V/Z` shortcuts, `ContentType` -> HTML `autocomplete` (36 tokens) + `DomAutofillManager`, and drag-selection while leaving Material 3 decorations intact; enables `user-select: text` on static copy, mounts native `HTMLElement`s via `HtmlElementView` / `WebElementView`, and dispatches clicks synchronously inside native browser events.
- Includes Vite 8 dev server tasks (`hotRunJs` watching transitive multi-module `src/` directories with two-tier in-place JS HMR preserving `remember` and `rememberSaveable` state, `hotRunWasm`, `wasmJsViteRun`), `verifyWebParity` (JS vs. Wasm DOM/rect/style/pixel gate), `Optimization.Safe` (default IEEE 754 + trap-preserving Binaryen config) / `Optimization.Aggressive`, `validateWasmBinary`, and optional `luta-manifest.json` SHA-384 SRI output on `wasmJsViteDistribution`.

---

## Measured Benchmarks (Canvas vs. DOM)

Measured on Luta `0.1.0` (Compose Multiplatform `1.13.0`, `Optimization.Safe`; `Starter` and `Playground` on Kotlin `2.4.20`, external apps on Kotlin `2.5.0`; DOM via `wasmJsViteDistribution`, Canvas via `wasmJsBrowserDistribution -Pluta.engine=CANVAS`, shipped `.wasm` + `.js` code payloads):

| Application | Skiko `.wasm` (Canvas -> DOM) | `.wasm` + `.js` Raw | `.wasm` + `.js` Gzip | Measured Web Vitals & Live Demos |
| :--- | :--- | :--- | :--- | :--- |
| [Starter](samples/starter) *(Hello World floor)* | `7.07 MiB` -> **`0 B`** | `9.36 MiB` -> **`983.1 KiB`** | `3.58 MiB` -> **`343.4 KiB`** | **`-90.6%`** gz · Desktop `100/100/96/90` · FCP `265 ms` vs `1,058 ms` · [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3 template)* | `7.07 MiB` -> **`0 B`** | `10.08 MiB` -> **`1.80 MiB`** | `3.81 MiB` -> **`623.8 KiB`** | **`-84.0%`** gz · Desktop `99/100/100/90` · INP `481.6 ms` vs `791.5 ms` (`-39.2%`) · [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| [Playground](samples/playground) *(6-Card Foundation)* | `7.07 MiB` -> **`0 B`** | `10.20 MiB` -> **`1.81 MiB`** | `3.85 MiB` -> **`628.3 KiB`** | **`-84.0%`** gz · Desktop `96/88/96/90` · INP `326.0 ms` vs `776.5 ms` (`-58.0%`) · [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `7.07 MiB` -> **`0 B`** | `13.32 MiB` -> **`5.00 MiB`** | `4.68 MiB` -> **`1.50 MiB`** | **`-68.1%`** gz · Desktop `72/70/96/90` · INP `772.6 ms` vs `2,029.5 ms` (`-61.9%`) · [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `7.07 MiB` -> **`0 B`** | `15.41 MiB` -> **`7.28 MiB`** | `5.49 MiB` -> **`2.33 MiB`** | **`-57.5%`** gz · Desktop `82/87/96/91` · INP `552.9 ms` vs `1,230.2 ms` (`-55.1%`) · [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

See [Benchmarks](docs/reference/benchmarks.md) for full Desktop/Mobile Core Web Vitals (`FCP`, `LCP`, `CLS`, `TBT`, `INP`), historical `0.0.2`/`0.0.3` baselines (including *Parikshan Showcase*), and [Webpack vs. Vite comparison](docs/configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap).

---

## Quick Start

Want a pre-configured multiplatform template (Android, iOS, Desktop, Web) pinned to Kotlin `2.5.0` + Compose Multiplatform `1.13.0`? Start from [**`aryapreetam/luta-starter`**](https://github.com/aryapreetam/luta-starter) (`Use this template`).

### 1. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts` (or across all KMP subprojects in a multi-module build — see [Installation](docs/getting-started/installation.md)):

```kotlin
plugins {
  id("io.github.aryapreetam.luta") version "0.1.1"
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
      implementation("org.jetbrains.compose.runtime:runtime:1.13.0")
      implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
      implementation("org.jetbrains.compose.ui:ui:1.13.0")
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

  // Optional — emit luta-manifest.json with SHA-256 + SHA-384 SRI digests on wasmJsViteDistribution
  emitAssetManifest.set(false)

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

## Current Scope & Limitations (`0.1.1`)

- **Compose Multiplatform version coupling:** `0.1.1` targets **Compose Multiplatform `1.13.0`** (core web KLibs compiled on Kotlin `2.4.20`, verified with both Kotlin `2.4.20` and Kotlin `2.5.0` apps on JDK `17+` and Gradle `8.14+` / `9.x`). Compose Multiplatform `1.10.x`, `1.11.x`, and `1.12.x` are not supported in `0.1.x` (`0.0.3` remains on Maven Central for CMP `1.10.1`). `luta-plugin` fails fast on minor-version mismatches unless `-Pluta.allowComposeVersionMismatch=true` is passed.
- **Engine, optimization & manifest toggles in CI:** Override without editing `build.gradle.kts` via `-Pluta.engine=CANVAS|DOM`, `-Pluta.optimization=Safe|Aggressive`, or `-Pluta.emitAssetManifest=true|false`.
- **Layout, mobile web & browser runtime:** Synthesizes CSS Flexbox (`display: flex`) and Grid (`display: grid`) with `<= 0.1px` `translate3d` fallback; supports multi-touch/hybrid input (`pointerId`, `PointerType`, `PointerButtons`, `getCoalescedEvents()`, `RootScrollObserver`), mobile dynamic viewport clamping (`inset: 0`) & PWA safe-area insets ([Mobile Web & PWA](docs/guides/pwa.md)), live explicit `GraphicsLayer` animations (`Modifier.animateItem()`, `rememberGraphicsLayer()`, `DrawScope.drawLayer()`), `AnnotatedString` `SpanStyle`/`Brush` & `InlineTextContent` (`placeholderRects`), general `ClipOp.Difference` SVG `<mask>` cutouts, `LayoutDirection.Rtl`, `popstate` -> `NavigationEventDispatcher`, bidirectional `Tab`/`Shift+Tab`/`Escape` focus traversal, light-DOM modal overlays (`data-luta-overlay="dialog"|"popup"`, `role="dialog"`, `aria-modal="true"`), and one-time dev-mode warnings (`DomDevDiagnostics`). Verified across Playwright Desktop/Mobile Chromium, WebKit, and Firefox.
- **Toolchain & bundler limits:** Gradle-only until standalone Kotlin Toolchain / Amper supports per-target dependency substitution and exclusions (`KTC-5949`). Verified on webpack and Vite bundling; Kotlin `2.5.0` `KotlinBrowserBundler.NONE` has not yet been tested against `luta-plugin`.
- **Unsupported Canvas/WebGL APIs:** `drawVertices`, `RuntimeShader`, `ImageShader`, `CompositeShader`, `saveLayer` non-`SrcOver` blend modes/color filters, `Paint` blur mask filters, `ProgressiveBlurEffect`, `WebGLRenderTarget`, `dragAndDropManager`, and `rootForTest`/`ComposeUiTest` remain unsupported in `0.1.1`. See the full [Capability Matrix & Known Limitations](docs/reference/known-limitations.md).
- **Remaining lower-priority parity gaps (queued post-`0.1.1`):** `CompositingStrategy.Offscreen` alpha-mask fades (`BlendMode.DstIn`/`SrcIn`), interleaved multi-layer `Modifier.drawWithContent` over child nodes, dynamic browser root `fontScale`, automatic iOS standalone PWA `SaveableStateRegistry` persistence across background kills, and side-by-side Canvas parity audits for additional Material 3 / Foundation widgets (`HorizontalPager`, `ModalBottomSheet`, `PullToRefreshBox`, `TopAppBar` scroll behaviors, `DropdownMenu` inside scrolling lists).
- **State preservation on HMR:** `hotRunJs` watches transitive multi-module `src/` directories and preserves plain `remember` and `rememberSaveable` state across value, styling, and layout edits with `0` browser reloads (falling back automatically to `SaveableStateRegistry` remount on structural `SlotTable` shifts). `hotRunWasm` performs a full page reload.
- **Dev server requirement:** Vite tasks (`hotRunJs`, `hotRunWasm`, `wasmJsViteRun`, `wasmJsViteDistribution`) require Node.js (`npx`) on `PATH`; `validateWasmBinary` uses KGP's managed Node runtime or `node` on `PATH`. Standard Gradle tasks (`wasmJsBrowserDistribution` without Vite) do not require `npx`.
- **SSR:** Server-Side Rendering and hydration are not included in `0.1.1`.

---

## License

Apache License 2.0 © 2026 Preetam Bhosle. See [LICENSE](./LICENSE) for details and [CONTRIBUTING.md](./CONTRIBUTING.md) for local build, packaging, and publishing workflows.
