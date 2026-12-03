# Known Limitations

This page documents current constraints in Luta `0.0.1`.

## 1. Compose Multiplatform Version Coupling (`1.10.1`)

Luta `0.0.1` compiles its `ui`, `ui-graphics`, and `ui-text` web artifacts against **Compose Multiplatform `1.10.1`** and **Kotlin `2.3.21`**.

- Applying Luta `0.0.1` to a project using a different Compose Multiplatform version logs a warning during dependency resolution and may fail to link against upstream `runtime` / `foundation` KLibs.
- Future Luta releases will track newer Compose Multiplatform minor versions.

## 2. `BasicTextField` & `SelectionContainer` (`compose:foundation:1.10.1` `hostOs` Linkage)

Luta substitutes `compose:ui:{ui,ui-graphics,ui-text}` while keeping upstream `compose:foundation:1.10.1` untouched. Upstream `KeyMapping.web.kt` and `SelectionManager.web.kt` reference `org.jetbrains.skiko.OS` and `org.jetbrains.skiko.hostOs` for macOS (`Cmd`) vs Windows/Linux (`Ctrl`) keyboard shortcuts.

- **In `0.0.1` (released):** Excluding `org.jetbrains.skiko` causes `BasicTextField` and `SelectionContainer` to throw `IrLinkageError` at runtime.
- **Resolved on `main` (pending `0.0.2`):** `compose:ui` (`webMain`) includes a pure-Kotlin `org.jetbrains.skiko.{OS, hostOs}` compatibility shim backed by browser `navigator` metadata (`0 KB` `skiko.wasm` in production `wasmJs`). Both `BasicTextField` (legacy `value` and `TextFieldState`) and `SelectionContainer` run on `wasmJs` and `js` with native `<input>` mounting and zero `IrLinkageError`.

## 3. Complex Canvas, Shaders, and Render Effects

`Engine.DOM` is built for standard UI layouts, text, inputs, clipped rounded surfaces, elevation shadows, and vector paths. Custom pixel shaders, Skia `RenderEffect` filters, and heavy immediate-mode 2D/3D `Canvas` rendering are outside its scope.

For screens or apps that depend on full Skia Canvas rendering, switch back at any time with zero code changes:

```kotlin
luta {
  engine.set(Engine.CANVAS)
}
```

Run `./gradlew clean` after switching engines (`Engine.DOM` ↔ `Engine.CANVAS`), and the first time you apply Luta to a project that was already built for web. This clears cached Skiko runtime files and Kotlin/JS IR caches left over from the previous engine.

## 4. Coordinate-Based DOM Positioning (Pre-Phase 2)

In `0.0.1`, `DomComposeOwner` positions elements using Compose `NodeCoordinator` bounds translated to `transform: translate3d(x, y, 0px)`.

- Browser zoom scales layout via Compose constraints rather than native CSS Flexbox text reflow.
- Native CSS Flexbox / Grid mapping for `Row`, `Column`, and `Box` is planned for Phase 2 (see [Roadmap](../roadmap.md)).

## 5. Wasm Hot Reload vs JS In-Place Swap

- `hotRunJs` performs in-place ES module swaps preserving `rememberSaveable` state with `0` browser reloads.
- `hotRunWasm` performs a full browser reload after Wasm recompilation because WebAssembly modules cannot be hot-swapped in place without resetting linear memory.

## 6. Gradle Plugin Portal Approval (Temporary)

Initial approval of the new plugin ID `io.github.aryapreetam.luta` on the Gradle Plugin Portal is currently in Gradle's manual review queue. Until approval completes, include `mavenCentral()` in `pluginManagement { repositories { ... } }` inside `settings.gradle.kts`.
