# Installation

## Requirements

| Dependency | Supported Version |
| :--- | :--- |
| Compose Multiplatform | `1.13.0` (`1.13.*` patches) |
| Kotlin | `2.4.20` or `2.5.0` (core KLibs compiled on `2.4.20`) |
| JDK | `17+` |
| Gradle | `8.14+` / `9.x` (Gradle-only; standalone Kotlin Toolchain / Amper blocked by [`KTC-5949`](https://youtrack.jetbrains.com/issue/KTC-5949)) |

!!! warning "Compose Multiplatform Version Coupling"
    Luta `0.1.0` targets **Compose Multiplatform `1.13.0`** only (`1.10.x`, `1.11.x`, and `1.12.x` are not supported; `0.0.3` remains on Maven Central for CMP `1.10.1`). `luta-plugin` fails fast with a `GradleException` when a web configuration resolves another Compose Multiplatform minor version. Pass `-Pluta.allowComposeVersionMismatch=true` only to bypass the check with a warning during testing. See [Known Limitations](../reference/known-limitations.md) for audited runtime and toolchain scope.

---

## 1. Configure Repositories

In `settings.gradle.kts`, enable `mavenCentral()` in both `pluginManagement` and `dependencyResolutionManagement`:

```kotlin
pluginManagement {
  repositories {
    gradlePluginPortal()
    mavenCentral()
    google()
  }
}

dependencyResolutionManagement {
  repositories {
    mavenCentral()
    google()
  }
}
```

!!! note "Repositories"
    `io.github.aryapreetam.luta` is published on the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.aryapreetam.luta), and `mavenCentral()` resolves the substituted Luta Compose UI web modules (`ui`, `ui-graphics`, `ui-skiko`). Upstream `compose:ui:ui-text:1.13.0` is used unmodified. Keep `mavenCentral()` enabled in `dependencyResolutionManagement`.

---

## 2. Apply the Plugin

Choose the setup matching your project layout:

=== "Single Module (composeApp)"

    Apply `io.github.aryapreetam.luta` directly in your Compose Multiplatform module's `build.gradle.kts` (as in [`luta-starter`](https://github.com/aryapreetam/luta-starter)):

    ```kotlin
    import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

    plugins {
      kotlin("multiplatform") version "2.5.0" // or "2.4.20"
      id("org.jetbrains.compose") version "1.13.0"
      id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" // match kotlin version
      id("io.github.aryapreetam.luta") version "0.1.0"
    }

    kotlin {
      @OptIn(ExperimentalWasmDsl::class)
      wasmJs {
        browser {
          commonWebpackConfig {
            outputFileName = "app.js"
          }
        }
        binaries.executable()
      }

      // Optional: enables fast in-place hot reload via ./gradlew hotRunJs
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

=== "Multi-Module (e.g. Now in Android)"

    In multi-module projects where feature or design-system modules (`:core:designsystem`, `:feature:*`) also declare `wasmJs` / `js` Compose targets, apply Luta to **every** Kotlin Multiplatform subproject (not only the web entry module) so intermediate libraries do not resolve upstream Skiko KLibs.

    In your root `build.gradle.kts` (the exact pattern used in [`now-in-cmp`](https://github.com/aryapreetam/now-in-cmp)):

    ```kotlin
    plugins {
      // Declare once at root without applying to the root project itself
      id("io.github.aryapreetam.luta") version "0.1.0" apply false
    }

    subprojects {
      pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        apply(plugin = "io.github.aryapreetam.luta")
      }
    }
    ```

    If your project uses Gradle convention plugins (`build-logic`), you can apply `id("io.github.aryapreetam.luta")` inside your shared KMP convention plugin instead of using `subprojects { ... }`. Non-web targets (`android*`, `ios*`, `jvm*`) remain untouched across every module.

---

## Multi-Target Isolation

When your KMP module also declares `androidTarget()`, `jvm()`, or `ios*()` targets, Luta scopes its dependency rules strictly to web configurations (`wasmJs*`, `js*`, custom JS/Wasm target names, and `*skiko*wasm*`):

- **Web targets (`wasmJs`, `js`):** Excludes `org.jetbrains.skiko`, substitutes `org.jetbrains.compose.ui:{ui,ui-graphics,ui-skiko}` with `io.github.aryapreetam.luta:*:0.1.0` (leaving `ui-text` upstream), enforces CMP `1.13.*` compatibility, configures Binaryen `Optimization.Safe` (default), runs `validateWasmBinary`, and disables `unpackSkikoRuntimeFor*`.
- **Android, iOS, Desktop (`jvm`), common metadata:** Completely untouched and resolved from upstream JetBrains Compose Multiplatform.
