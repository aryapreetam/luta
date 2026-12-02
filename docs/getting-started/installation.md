# Installation

## Requirements

| Dependency | Supported Version |
| :--- | :--- |
| Compose Multiplatform | `1.10.1` |
| Kotlin | `2.3.21` |
| JDK | `17+` |
| Gradle | `8.x` / `9.x` (verified on `9.3.1`) |

!!! warning "Compose Multiplatform Version Coupling"
    Luta `0.0.1` compiles against Compose Multiplatform `1.10.1`. Applying it to a project using another Compose Multiplatform version logs a warning during resolution and may fail to link against upstream `runtime` / `foundation` KLibs.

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

!!! note "Gradle Plugin Portal"
    Initial Gradle Plugin Portal approval for `io.github.aryapreetam.luta` is pending review. Including `mavenCentral()` in `pluginManagement` resolves `io.github.aryapreetam.luta:0.0.1` immediately via its published Gradle Plugin Marker artifact.

---

## 2. Apply the Plugin

In your Compose Multiplatform module's `build.gradle.kts`:

```kotlin
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
  kotlin("multiplatform") version "2.3.21"
  id("org.jetbrains.compose") version "1.10.1"
  id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
  id("io.github.aryapreetam.luta") version "0.0.1"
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

---

## Multi-Target Isolation

When your KMP module also declares `androidTarget()`, `jvm()`, or `ios*()` targets, Luta scopes its dependency rules strictly to web configurations (`wasmJs*`, `js*`, custom JS/Wasm target names, and `*skiko*wasm*`):

- **Web targets (`wasmJs`, `js`):** Excludes `org.jetbrains.skiko`, substitutes `org.jetbrains.compose.ui:{ui,ui-graphics,ui-text}` with `io.github.aryapreetam.luta:*:0.0.1`, and disables `unpackSkikoWasmRuntime`.
- **Android, iOS, Desktop (`jvm`), common metadata:** Completely untouched and resolved from upstream JetBrains Compose Multiplatform.
