# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.0.1] - 2026-11-28

Initial release of Luta's native HTML DOM / SVG rendering engine and Gradle plugin for JetBrains Compose Multiplatform on Web (`wasmJs` and `js`).

### Added
- **Core Web Engine (`io.github.aryapreetam.luta:{ui,ui-graphics,ui-text}` + `-wasm-js` / `-js`):**
  - Renders `commonMain` Compose UI (`Box`, `Row`, `Column`, `BasicText`, Material 3) to native HTML DOM elements and inline SVG instead of Skia `<canvas>`.
  - Supports CSS background/border-radius fast-path drawing, inline SVG vector paths, SVG `<clipPath>` rounded/custom clipping, and decoupled `<div data-luta-shadow>` elevation layers.
  - Mounts real HTML `<input>` elements on text focus with Indic/CJK IME composition tracking and dispatches pointer clicks synchronously inside native browser events.
  - Emits `data-testid` attributes from `Modifier.testTag(...)` and persists `SaveableStateRegistry` state across in-place hot reloads.
- **Gradle Plugin (`io.github.aryapreetam.luta:luta-gradle-plugin:0.0.1` + `.gradle.plugin` marker):**
  - Switches between `Engine.DOM` (default) and `Engine.CANVAS` via `luta { engine.set(...) }`.
  - Scopes `org.jetbrains.skiko` exclusion and `ui` / `ui-graphics` / `ui-text` dependency substitution strictly to web configurations (`wasmJs*`, `js*`, and custom JS/Wasm targets), leaving Android, iOS, Desktop, and metadata targets untouched.
  - Adds `devServer { reloadMode; port; viteVersion }` DSL supporting `ReloadMode.HMR` (default), `ReloadMode.FULL_RELOAD`, and `ReloadMode.DISABLED`.
  - Registers Vite 8 tasks: `hotRunJs` (state-preserved in-place JS swap), `hotRunWasm`, `wasmJsViteRun`, and `wasmJsViteDistribution` (Binaryen-optimized production bundle), compatible with Gradle Configuration Cache.

### Measured Baseline (`samples/starter`)
Measured on `samples/starter` (Compose Multiplatform `1.10.1`, Kotlin `2.3.21`):
- `skiko.wasm` / `skiko.mjs`: `0 KB` (vs `8,440 KiB` raw / `3,208 KiB` gzipped `skiko.wasm` + `618 KiB` raw / `68 KiB` gzipped `skiko.mjs` in CMP `1.10.1` Canvas runtime).
- Total shipped `.wasm` + `.js`: `878 KiB` raw (`293 KiB` gzipped).
- Headless Chromium Lighthouse: Performance `98`, Accessibility `98`, Best Practices `96`, SEO `90`; FCP `299 ms`, TBT `20 ms`, CLS `0`.

### Scope & Limitations
- Targets Compose Multiplatform `1.10.1` (Kotlin `2.3.21`, JDK 17+). Other Compose Multiplatform versions emit a warning and may fail to link against `0.0.1` core artifacts.
- `ReloadMode.HMR` in-place state-preserved swap applies to `hotRunJs`; `hotRunWasm` performs a full browser reload on recompile.
- Custom `Canvas` / `Shader` / `RenderEffect` pipelines are outside `Engine.DOM` scope; set `engine.set(Engine.CANVAS)` to use Skiko.
- Gradle Plugin Portal approval for the new plugin ID is pending; include `mavenCentral()` in `pluginManagement` until approved.
