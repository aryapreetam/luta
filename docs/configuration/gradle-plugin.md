# Gradle Plugin DSL

Applying `id("io.github.aryapreetam.luta") version "0.0.1"` requires no configuration block for default behavior (`Engine.DOM`, `ReloadMode.HMR`, port `5173`, Vite `8.3.4`).

## Full Configuration Example

```kotlin
import io.github.aryapreetam.luta.gradle.Engine
import io.github.aryapreetam.luta.gradle.ReloadMode

luta {
  // Engine.DOM (default) or Engine.CANVAS (disables Luta and retains Skiko)
  engine.set(Engine.DOM)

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
| `Engine.DOM` *(default)* | Excludes `org.jetbrains.skiko` on web configurations, substitutes `ui`, `ui-graphics`, and `ui-text` with Luta's DOM engine artifacts, disables `unpackSkikoWasmRuntime`, enables ES modules on JS targets, and registers Vite tasks. |
| `Engine.CANVAS` | Disables Luta substitution and task registration, retaining upstream Compose Multiplatform Skia Canvas rendering. |

!!! warning "Invalid Combination"
    Configuring `luta.devServer` when `engine` is `Engine.CANVAS` fails Gradle configuration with an explicit error because Luta's dev server only applies to `Engine.DOM`.

### `luta.devServer.reloadMode` (`ReloadMode`)

| Value | Behavior |
| :--- | :--- |
| `ReloadMode.HMR` *(default)* | Watches `.kt` files, recompiles incrementally, and swaps JS modules in-place preserving `rememberSaveable` state. Falls back to full reload on Wasm or swap error. |
| `ReloadMode.FULL_RELOAD` | Watches `.kt` files, recompiles incrementally, and triggers a full page reload. |
| `ReloadMode.DISABLED` | Skips registering `hotRunJs` and `hotRunWasm` and skips dev IR build-cache injection. Keeps pure DOM engine substitution plus `wasmJsViteRun` / `wasmJsViteDistribution`. |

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
| `wasmJsViteDistribution` | `wasmJs` | Bundles Binaryen-optimized production Wasm output (`productionExecutable/optimized`) via Vite 8 + Rolldown. |

All registered tasks are compatible with Gradle Configuration Cache.

---

## Core Artifact Coordinate Overrides (Maintainers)

For local core engine development, override the substituted core group or version via Gradle properties:

```bash
./gradlew wasmJsBrowserDistribution \
  -Pluta.coreGroup=io.github.aryapreetam.luta \
  -Pluta.coreVersion=0.0.1
```

When `luta.coreVersion` ends with `-SNAPSHOT`, Luta sets `cacheChangingModulesFor(0, "seconds")` on web configurations.
