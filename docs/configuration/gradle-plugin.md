# Gradle Plugin DSL

Applying `id("io.github.aryapreetam.luta") version "0.1.1"` requires no configuration block for default behavior (`Engine.DOM`, `Optimization.Safe`, `emitAssetManifest = false`, `ReloadMode.HMR`, port `5173`, Vite `8.3.4`).

## Full Configuration Example

```kotlin
import io.github.aryapreetam.luta.gradle.Engine
import io.github.aryapreetam.luta.gradle.Optimization
import io.github.aryapreetam.luta.gradle.ReloadMode

luta {
  // Engine.DOM (default) or Engine.CANVAS (disables Luta and retains Skiko)
  engine.set(Engine.DOM)

  // Production Wasm optimization policy: Optimization.Safe (default) or Optimization.Aggressive
  optimization.set(Optimization.Safe)

  // Optional — emit luta-manifest.json with SHA-256 and SHA-384 SRI digests on wasmJsViteDistribution
  emitAssetManifest.set(false)

  // Optional — valid only when engine is Engine.DOM
  devServer {
    reloadMode.set(ReloadMode.HMR)
    port.set(5173)
    viteVersion.set("8.3.4")
  }
}
```

## Extension Properties

### `luta.engine` (`Engine`)

| Value | Behavior |
| :--- | :--- |
| `Engine.DOM` *(default)* | Excludes `org.jetbrains.skiko` on web configurations, substitutes `ui`, `ui-graphics`, and `ui-skiko` with Luta's DOM engine artifacts (leaving upstream `ui-text` unmodified), enforces CMP `1.13.*` compatibility, disables `unpackSkikoRuntimeFor*`, enables ES modules on JS targets, and registers Vite tasks. |
| `Engine.CANVAS` | Disables Luta substitution and task registration, retaining upstream Compose Multiplatform Skia Canvas rendering. |

!!! warning "Invalid Combination"
    Configuring `luta.devServer` when `engine` is `Engine.CANVAS` fails Gradle configuration with an explicit error because Luta's dev server only applies to `Engine.DOM`.

### `luta.devServer.reloadMode` (`ReloadMode`)

| Value | Behavior |
| :--- | :--- |
| `ReloadMode.HMR` *(default)* | Watches `.kt` files, recompiles incrementally, and swaps JS modules in-place preserving both plain `remember` and `rememberSaveable` state (with automatic `SaveableStateRegistry` fallback on structural slot shifts, or full reload on Wasm / swap error). |
| `ReloadMode.FULL_RELOAD` | Watches `.kt` files, recompiles incrementally, and triggers a full page reload. |
| `ReloadMode.DISABLED` | Skips registering `hotRunJs` and `hotRunWasm` and skips dev IR build-cache injection. Keeps pure DOM engine substitution plus `wasmJsViteRun` / `wasmJsViteDistribution`. |

### `luta.optimization` (`Optimization`)

Valid only when `engine` is `Engine.DOM` (overrideable on CLI via `-Pluta.optimization=Safe|Aggressive`).

| Value | Behavior |
| :--- | :--- |
| `Optimization.Safe` *(default)* | Strips `--fast-math`, `-ffm`, `--traps-never-happen`, and `-tnh` from `compileProductionExecutableKotlinWasmJsOptimize` so strict IEEE 754 floating-point semantics and runtime traps are preserved alongside WasmGC dead-code elimination. |
| `Optimization.Aggressive` | Retains all upstream Kotlin/Wasm Binaryen passes and appends `--strip-producers` and `--converge` for minimum `.wasm` payload size. |

### `luta.emitAssetManifest` (`Property<Boolean>`)

Valid only when `engine` is `Engine.DOM` (default `false`; overrideable on CLI via `-Pluta.emitAssetManifest=true|false`). When enabled, `wasmJsViteDistribution` writes `luta-manifest.json` (`schemaVersion: 1`, `algorithm: "sha384"`, POSIX-sorted asset paths with `sizeBytes`, lowercase hex `sha256`, and `integrity: "sha384-..."`, excluding itself).

### `luta.devServer.port` & `luta.devServer.viteVersion`

- `port`: Preferred localhost port for Vite (default `5173`). Automatically picks a free port if occupied.
- `viteVersion`: Vite npm package version invoked via `npx` (default `"8.3.4"`).

---

## Registered Gradle Tasks (`Engine.DOM`)

| Task | Target | Purpose |
| :--- | :--- | :--- |
| `hotRunJs` | `js` | Continuous `.kt` watcher + Vite 8 server with state-preserved in-place JS swap (`ReloadMode.HMR`) or full reload (`ReloadMode.FULL_RELOAD`). |
| `hotRunWasm` | `wasmJs` | Continuous `.kt` watcher + Vite 8 server with full page reload on recompile. |
| `wasmJsViteRun` | `wasmJs` | Serves development Wasm output via Vite 8 without file watching. |
| `wasmJsViteDistribution` | `wasmJs` | Bundles Binaryen-optimized production Wasm output (`productionExecutable/optimized`) via Vite 8 + Rolldown after running `validateWasmBinary`. |
| `validateWasmBinary` | `wasmJs` | Verifies production `.wasm` bytecode, `_start` (and optional WasmGC `memory`) exports, `*.import-object.mjs` closure via Node V8, and `0 B` Skiko artifacts. |
| `verifyWebParity` | `js`, `wasmJs` | Runs JS and Wasm outputs in headless Chromium and compares DOM tree, bounding boxes, computed styles, ARIA attributes, and rendered pixels. |
| `verifyCanvasParity` | `wasmJs` | Compares the production `Engine.DOM` output against a cached `Engine.CANVAS` baseline (`build/luta-canvas-baseline`) across Desktop and Mobile viewports at `1x` and `2x` DPR, writing a side-by-side HTML report (`build/reports/luta/canvas-parity/index.html`) and JSON scorecard (`scorecard.json`). |

All registered tasks are compatible with Gradle Configuration Cache.

### `verifyCanvasParity` CLI Properties

The first run builds and caches the `Engine.CANVAS` baseline via `-Pluta.engine=CANVAS` and restores the clean `Engine.DOM` distribution afterwards. Subsequent runs reuse the cached baseline until refreshed.

| Property | Default | Purpose |
| :--- | :--- | :--- |
| `-Pluta.canvasParity.viewports` | `desktop,mobile` | Comma-separated viewport presets (`desktop` `1280×800`, `mobile` `390×844`). |
| `-Pluta.canvasParity.dprs` | `1,2` | Comma-separated device pixel ratios to capture. |
| `-Pluta.canvasParity.query` | `""` | Query string appended to both URLs (for example `?scene=home`). |
| `-Pluta.canvasParity.refresh` | `false` | Forces a rebuild of the cached `Engine.CANVAS` baseline. |
| `-Pluta.canvasParity.baselineDir` | `build/luta-canvas-baseline` | Points to a prebuilt `Engine.CANVAS` distribution directory. |
| `-Pluta.canvasParity.maxDiffPercent` | *(unset)* | Optional upper bound on pixel diff percentage (above anti-alias tolerance `24`) that fails the task when exceeded. |

---

## `wasmJsBrowserDistribution` vs. `wasmJsViteDistribution` (and `.js.map`)

Both tasks package the **exact same** Binaryen-optimized `.wasm` binary from `compileProductionExecutableKotlinWasmJsOptimize`. Their differences live in the JavaScript bundler step:

| Aspect | `wasmJsBrowserDistribution` (Webpack 5) | `wasmJsViteDistribution` (Vite 8 + Rolldown) |
| :--- | :--- | :--- |
| **Supported engines** | `Engine.DOM` and `Engine.CANVAS` | `Engine.DOM` only |
| **Emitted `.wasm` size** | Identical (runs after Binaryen) | Identical (runs after Binaryen) |
| **JS entry & preloading** | Classic `<script src="...">` Webpack bundle | Native ESM `<script type="module">` + `<link rel="modulepreload">` |
| **Source maps (`.js.map`)** | Emitted by default (`50 KiB–1.67 MiB`) via `//# sourceMappingURL=...` | Omitted (`0 B`) because `build.sourcemap` defaults to `false` |
| **Bundling speed (measured)** | `889–3,907 ms` across repository samples | `176–369 ms` (`4.5x–10.6x` faster bundler step) |
| **Tooling requirement** | Bundled Kotlin/Wasm Yarn setup | Invokes `npx --yes vite@8.3.4 build` on Node.js |

### What `.js.map` Does
`.js.map` is a **JavaScript Source Map** JSON file mapping minified JS bundle lines back to Kotlin-generated `.mjs` glue modules:

- Browsers **do not** download `.js.map` during normal page loads (`FCP`), only when DevTools opens or crash reporters fetch maps.
- Keeping `.js.map` enables readable stack traces in browser DevTools for the JS bootstrap layer, at the cost of larger deploy folders/zips and exposed module names. Vite omits it by default to keep deploy outputs minimal.

### When to Choose Which
- Use **`wasmJsViteDistribution`** for `Engine.DOM` production deploys when you want fast bundler execution, ES module preloading, and lean `dist/` folders with no `.js.map` files.
- Use **`wasmJsBrowserDistribution`** when building `Engine.CANVAS` baselines (`-Pluta.engine=CANVAS`), when comparing DOM vs. Canvas under the identical bundler, when you want default `.js.map` DevTools stack traces, or in offline CI runners that avoid `npx`.

---

## Engine & Coordinate Overrides (CI & Maintainers)

Override the active engine without modifying `build.gradle.kts` via `-Pluta.engine=DOM|CANVAS` (useful for side-by-side CI comparison builds against upstream Skia Canvas):

```bash
# Build Canvas baseline from the same codebase (retains Skiko, skips DOM substitution)
./gradlew wasmJsBrowserDistribution -Pluta.engine=CANVAS
```

For local core engine development, override the substituted core group or version via Gradle properties:

```bash
./gradlew wasmJsBrowserDistribution \
  -Pluta.coreGroup=io.github.aryapreetam.luta \
  -Pluta.coreVersion=0.1.1
```

When `luta.coreVersion` ends with `-SNAPSHOT`, Luta sets `cacheChangingModulesFor(0, "seconds")` on web configurations.

To bypass the fail-fast Compose Multiplatform `1.13.*` mismatch check (downgrading the `GradleException` to a warning) when testing pre-release or patched CMP artifacts:

```bash
./gradlew wasmJsBrowserDistribution -Pluta.allowComposeVersionMismatch=true
```
