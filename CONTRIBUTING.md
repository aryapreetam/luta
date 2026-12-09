# Contributing to Luta

This guide covers repository layout, core engine invariants, local Maven publishing for both `core/` and `luta-plugin/`, how `scripts/package-core-web.py` works, testing, and the release workflow.

---

## 1. Prerequisites & Checkout

| Tool | Required Version / Notes |
| :--- | :--- |
| **JDK** | `17+` (CI uses JDK `21`) |
| **Android SDK** | Platform `android-33` (required by `core/` Compose Multiplatform Gradle build when `$ANDROID_HOME` is configured) |
| **Node.js & `npx`** | Node `20+` on `PATH` (Vite `8.3.4` dev/prod tasks) |
| **Python** | Python `3` (runs `scripts/package-core-web.py`, and `mkdocs` for docs) |
| **MkDocs Material** *(docs only)* | `pip install mkdocs-material` |

Clone with the `core/` submodule (`compose-multiplatform-core` on branch `luta-dom-web`):

```bash
git clone --recursive https://github.com/aryapreetam/luta.git
cd luta
```

If already cloned without `--recursive`:

```bash
git submodule update --init --recursive
```

---

## 2. Repository Structure & Engine Invariants

```text
luta/
├── core/                  # Git submodule: compose-multiplatform-core (branch: luta-dom-web)
├── luta-plugin/           # Standalone Gradle plugin (io.github.aryapreetam.luta)
├── samples/
│   ├── starter/           # Minimal BasicText verification app
│   └── playground/        # Foundation showcase (counter, IME/clipboard, selection, SVG)
├── scripts/
│   ├── package-core-web.py    # Web engine Maven artifact packager & Central uploader
│   └── verify-docs-local.sh   # Local MkDocs + Canvas/DOM preview builder & HTTP server
├── docs/                  # Public MkDocs Material documentation
├── gradle.properties      # Release coordinates (libGroup, libArtifactId, libVersion)
└── gradle/libs.versions.toml # Pinned Kotlin (2.3.21) and Compose Multiplatform (1.10.1) versions
```

All contributions must preserve four engine invariants:

1. **Zero-Skiko:** `Engine.DOM` production distributions (`wasmJsViteDistribution`, `wasmJsBrowserDistribution`) must contain `0 B` of `skiko.wasm` / `skiko.mjs` and `0` `<canvas>` elements.
2. **Zero-Upstream-Pollution:** Engine edits inside `core/` belong strictly under `core/compose/ui/*/src/webMain/` (`ui`, `ui-graphics`, `ui-text`). Do **not** modify `commonMain`, `core/compose/foundation/`, `core/compose/material*`, or `core/buildSrc/`.
3. **Zero-Component-Knowledge:** `DomComposeOwner` and `DomTextInputService` operate purely on Compose `SemanticsConfiguration`, `LayoutNode`, `NodeCoordinator`, and `PlatformTextInputMethodRequest` primitives—never string-match component names.
4. **Coordinate Frame Invariance:** DOM positions, transforms, clips (`overflow: clip`), and `innerTextField` overlays derive directly from Compose layout/root coordinates without manual heuristics.

---

## 3. Why `scripts/package-core-web.py` Exists

Upstream `core/buildSrc` hardcodes `org.jetbrains.compose.ui`, includes `org.jetbrains.skiko` dependencies in generated `.pom` and `.module` metadata, and embeds JetBrains internal publishing assumptions. Editing `core/buildSrc` directly creates rebase conflicts on every Compose Multiplatform upgrade.

`scripts/package-core-web.py` keeps `core/buildSrc` untouched by transforming the raw publications produced by `core/gradlew`:

1. **Reads raw `core/` outputs:** Collects the `js` and `wasmJs` publications (`-Pjetbrains.publication.version.COMPOSE=1.10.1-luta-SNAPSHOT`) from `--source-repo`.
2. **Packages 9 web-only artifacts under `io.github.aryapreetam.luta`:**
   - 3 KMP umbrella modules (`ui`, `ui-graphics`, `ui-text`) with `.module` `available-at` redirects for `js` and `wasmJs`.
   - 6 leaf target KLib modules (`ui-js`, `ui-wasm-js`, `ui-graphics-js`, `ui-graphics-wasm-js`, `ui-text-js`, `ui-text-wasm-js`), plus `-sources.jar`, empty `-javadoc.jar`, `.pom`, `.module`, and `md5`/`sha1`/`sha256`/`sha512` checksums.
3. **Rewrites `.pom` and `.module` dependencies cleanly:**
   - Strips every `org.jetbrains.skiko` dependency.
   - Rewrites cross-dependencies among `{ui, ui-graphics, ui-text}` to `io.github.aryapreetam.luta:<version>`.
   - Rewrites untouched `-SNAPSHOT` Compose dependencies (`runtime`, `ui-unit`, `ui-geometry`, etc.) back to the pinned upstream `--compose-version` (`1.10.1`).
   - Preserves Gradle's `<!-- do_not_remove: published-with-gradle-metadata -->` marker in `.pom` files.
4. **Validates before output:** Fails immediately (`validate_staging_repo`) if any `org.jetbrains.skiko` dependency or leaked `-SNAPSHOT` reference appears in a non-snapshot release, or if any `.module` SHA-256 hash or `available-at` path is broken.
5. **Supports local install & Central Portal release:** `--install-local`, `--sign` (GPG `.asc`), `--bundle <zip>`, and `--upload` / `--upload-only` (Sonatype Central Portal API v1).

---

## 4. Publishing to Maven Local (`~/.m2/repository`)

### A. Publish Modified `core/` Web Modules

Read the current target version from [gradle.properties](gradle.properties) (`libVersion=0.0.3`) and Compose version from [gradle/libs.versions.toml](gradle/libs.versions.toml) (`compose = "1.10.1"`).

> **Tip for rapid local iteration:** Pass a `-SNAPSHOT` version (for example `0.0.3-SNAPSHOT`) with `--version` below. When `luta.coreVersion` ends with `-SNAPSHOT`, `luta-plugin` disables Gradle dependency caching (`cacheChangingModulesFor(0, "seconds")`), so rebuilt core artifacts are picked up immediately without `--refresh-dependencies`.

```bash
RAW_M2="/tmp/luta-core-raw-m2"
STAGING="/tmp/luta-core-staging"
rm -rf "$RAW_M2" "$STAGING"
mkdir -p "$RAW_M2"

# 1. Build & publish the 3 modified modules (js + wasmJs) into a temporary raw repo
(
  cd core
  ./gradlew \
    :compose:ui:ui:publishJsPublicationToMavenLocal \
    :compose:ui:ui:publishWasmJsPublicationToMavenLocal \
    :compose:ui:ui-graphics:publishJsPublicationToMavenLocal \
    :compose:ui:ui-graphics:publishWasmJsPublicationToMavenLocal \
    :compose:ui:ui-text:publishJsPublicationToMavenLocal \
    :compose:ui:ui-text:publishWasmJsPublicationToMavenLocal \
    --max-workers=2 \
    -Dmaven.repo.local="$RAW_M2" \
    -Pjetbrains.publication.version.COMPOSE=1.10.1-luta-SNAPSHOT
)

# 2. Repackage & install 9 validated artifacts into ~/.m2/repository
python3 scripts/package-core-web.py \
  --source-repo "$RAW_M2" \
  --source-version "1.10.1-luta-SNAPSHOT" \
  --compose-version "1.10.1" \
  --group "io.github.aryapreetam.luta" \
  --version "0.0.3-SNAPSHOT" \
  --output-dir "$STAGING" \
  --install-local
```

This installs all 9 artifacts under `~/.m2/repository/io/github/aryapreetam/luta/*/<version>/`.

### B. Publish `luta-plugin/` to Maven Local

[luta-plugin/build.gradle.kts](luta-plugin/build.gradle.kts) applies `com.vanniktech.maven.publish` only when invoked as a standalone build (`if (gradle.parent == null)`), so pass `-p luta-plugin`:

```bash
./gradlew -p luta-plugin publishToMavenLocal --no-configuration-cache
```

This publishes:
- `io.github.aryapreetam.luta:luta-gradle-plugin:<libVersion>`
- `io.github.aryapreetam.luta:io.github.aryapreetam.luta.gradle.plugin:<libVersion>` (Gradle plugin marker)

---

## 5. Consuming Local Builds

### Inside This Repository (`samples/starter` & `samples/playground`)

[settings.gradle.kts](settings.gradle.kts) already includes `includeBuild("luta-plugin")` (picking up local plugin edits immediately) and `mavenLocal()` for `core/` artifacts:

```bash
# Consume local core snapshot (no cache stale issues)
./gradlew :samples:playground:wasmJsViteDistribution -Pluta.coreVersion=0.0.3-SNAPSHOT

# Or re-resolve an overwritten non-SNAPSHOT local version
./gradlew :samples:starter:wasmJsViteDistribution :samples:playground:wasmJsViteDistribution --refresh-dependencies

# Fast hot-reload dev loop (Kotlin/JS + Vite 8)
./gradlew :samples:playground:hotRunJs -Pluta.coreVersion=0.0.3-SNAPSHOT
```

### In External Compose Multiplatform Projects

Choose either option in your consumer project's `settings.gradle.kts`:

1. **Composite build for `luta-plugin/` + `mavenLocal()` for `core/`** (ideal while editing plugin source):

   ```kotlin
   pluginManagement {
     includeBuild("/absolute/path/to/luta/luta-plugin")
     repositories {
       gradlePluginPortal()
       mavenCentral()
       google()
     }
   }

   dependencyResolutionManagement {
     repositories {
       mavenLocal()
       mavenCentral()
       google()
     }
   }
   ```

2. **Both `luta-plugin/` and `core/` resolved from `mavenLocal()`** (after running `publishToMavenLocal` and `package-core-web.py --install-local`):

   ```kotlin
   pluginManagement {
     repositories {
       mavenLocal()
       gradlePluginPortal()
       mavenCentral()
       google()
     }
   }

   dependencyResolutionManagement {
     repositories {
       mavenLocal()
       mavenCentral()
       google()
     }
   }
   ```

Then build with optional CLI overrides (no `build.gradle.kts` edits needed):

```bash
# Test local core snapshot
./gradlew wasmJsViteDistribution -Pluta.coreVersion=0.0.3-SNAPSHOT

# Compare against upstream Skia Canvas from the same codebase
./gradlew wasmJsBrowserDistribution -Pluta.engine=CANVAS
```

Run `./gradlew clean` whenever switching a previously built module between `Engine.DOM` and `Engine.CANVAS`.

---

## 6. Verification & Local Docs Preview

Run these checks before opening a PR:

```bash
# 1. Gradle plugin unit + TestKit integration suite
./gradlew -p luta-plugin check --no-configuration-cache

# 2. Sample production builds + strict 0 B Skiko verification
./gradlew :samples:starter:wasmJsViteDistribution :samples:playground:wasmJsViteDistribution --no-configuration-cache
find samples/starter/build/dist samples/playground/build/dist -name "*skiko*" # must print nothing

# 3. Strict MkDocs build (verifies navigation, links, and markdown extensions)
mkdocs build --strict --clean

# 4. Build docs + live Starter (DOM/Canvas) + Playground (DOM/Canvas) and serve at http://localhost:8000/luta/
./scripts/verify-docs-local.sh --ecosystem --serve 8000
```

For UI/DOM changes inside `core/`, also verify in headless Chromium or Playwright: bounding rects (`getBoundingClientRect`), computed CSS (`box-shadow`, `border-radius`, `clip-path`, `pointer-events`, `user-select`), focus/keyboard/IME/clipboard round-trips, and `0` console/page errors.

---

## 7. Release & Publishing Workflow

Releases are automated via [.github/workflows/release.yml](.github/workflows/release.yml) and docs deployments via [.github/workflows/deploy-docs.yml](.github/workflows/deploy-docs.yml).

### Version Bump Checklist

1. Ensure `core/` changes are committed and pushed on `core`'s `luta-dom-web` branch (`git submodule status` clean, zero dirty files).
2. Update `libVersion` in [gradle.properties](gradle.properties).
3. Update [CHANGELOG.md](CHANGELOG.md), `docs/`, and [README.md](README.md) with the target version and measured verification results.
4. Commit main repo changes and push a matching `v*` tag (e.g. `git tag v0.0.3 && git push origin main v0.0.3`).

### What `.github/workflows/release.yml` Runs

Triggered automatically on `push: tags: ['v*']` (or manually via `workflow_dispatch`):

1. Runs `./gradlew -p luta-plugin check --no-configuration-cache`.
2. Installs `android-33` if missing, builds `core/` `js` and `wasmJs` publications, runs `scripts/package-core-web.py --sign --install-local --bundle ...`, and verifies `0 KB skiko.wasm` on `:samples:starter:wasmJsBrowserDistribution`.
3. Uploads the signed core bundle `.zip` to Sonatype Maven Central Portal via `scripts/package-core-web.py --upload-only`.
4. Publishes `luta-gradle-plugin` to Maven Central (`./gradlew -p luta-plugin publishAndReleaseToMavenCentral`).
5. Publishes `io.github.aryapreetam.luta` to the Gradle Plugin Portal (`./gradlew -p luta-plugin publishPlugins`).

**Required GitHub Actions Secrets:** `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `GPG_KEY_CONTENTS`, `SIGNING_KEY_ID`, `SIGNING_PASSWORD`, `GRADLE_PUBLISH_KEY`, `GRADLE_PUBLISH_SECRET`.

### What `.github/workflows/deploy-docs.yml` Runs

Triggered on pushes/PRs touching `docs/**`, `mkdocs.yml`, `samples/**`, `luta-plugin/src/main/kotlin/**`, `README.md`, or `CHANGELOG.md`:

1. Runs `mkdocs build --strict --clean` into `site/`.
2. Builds Canvas Webpack baselines (`-Pluta.engine=CANVAS`) into `site/starter-canvas/` and `site/demo-canvas/`.
3. Builds Zero-Skiko Vite DOM apps (`wasmJsViteDistribution`), asserts zero `*skiko*` files, and copies them into `site/starter/` and `site/demo/`.
4. Deploys `site/` to GitHub Pages on `main` pushes.
