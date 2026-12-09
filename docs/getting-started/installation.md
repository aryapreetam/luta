# Installation

## Requirements

| Dependency | Supported Version |
| :--- | :--- |
| Compose Multiplatform | `1.10.1` |
| Kotlin | `2.3.21` |
| JDK | `17+` |
| Gradle | `8.x` / `9.x` (verified on `9.3.1`) |

!!! warning "Compose Multiplatform Version Coupling"
    Luta `0.0.3` targets **Compose Multiplatform `1.10.1`** and **Kotlin `2.3.21`**. Most standard UI and Material 3 projects on this configuration run with `Engine.DOM` (and can switch back via `-Pluta.engine=CANVAS` with zero `.kt` changes). Applying `0.0.3` to another Compose Multiplatform version logs a warning during resolution and can fail to link against upstream `runtime` / `foundation` KLibs. See [Known Limitations](../reference/known-limitations.md) for audited runtime scope; CMP `1.13` / Kotlin `2.5` support is tracked separately.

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
    `io.github.aryapreetam.luta` is published on the [Gradle Plugin Portal](https://plugins.gradle.org/plugin/io.github.aryapreetam.luta), and `mavenCentral()` resolves the substituted Luta Compose UI web modules (`ui`, `ui-graphics`, `ui-text`). Keep `mavenCentral()` enabled in `dependencyResolutionManagement`.

---

## 2. Apply the Plugin

Choose the setup matching your project layout:

=== "Single Module (composeApp)"

    Apply `io.github.aryapreetam.luta` directly in your Compose Multiplatform module's `build.gradle.kts` (as in [`luta-starter`](https://github.com/aryapreetam/luta-starter)):

    ```kotlin
    import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

    plugins {
      kotlin("multiplatform") version "2.3.21"
      id("org.jetbrains.compose") version "1.10.1"
      id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
      id("io.github.aryapreetam.luta") version "0.0.3"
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
          implementation(compose.runtime)
          implementation(compose.foundation)
          implementation(compose.ui)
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
      id("io.github.aryapreetam.luta") version "0.0.3" apply false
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

- **Web targets (`wasmJs`, `js`):** Excludes `org.jetbrains.skiko`, substitutes `org.jetbrains.compose.ui:{ui,ui-graphics,ui-text}` with `io.github.aryapreetam.luta:*:0.0.3`, configures Binaryen `Optimization.Safe` (default), runs `validateWasmBinary`, and disables `unpackSkikoWasmRuntime`.
- **Android, iOS, Desktop (`jvm`), common metadata:** Completely untouched and resolved from upstream JetBrains Compose Multiplatform.
