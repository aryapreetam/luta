---
date: 2026-12-08
description: Why Luta compiles shared commonMain Compose Multiplatform UI to native HTML DOM with 0 B skiko.wasm, measured payloads across 6 apps (including CMP 1.13.0 Canvas comparison), and native browser behavior in 0.0.3.
categories:
  - Releases
  - Architecture
---

# Rendering Compose Multiplatform to Native HTML DOM

Luta is an opt-in native HTML DOM rendering engine for JetBrains Compose Multiplatform on Web (`wasmJs` and `js`). You add one Gradle plugin to compile shared `commonMain` Compose UI directly to real browser DOM elements with `0 B` `skiko.wasm`, while Android, iOS, and Desktop stay untouched.

<!-- more -->

<video autoplay loop muted playsinline controls style="width: 100%; display: block; border: 0; outline: none; margin: 1.25rem 0;">
  <source src="../../../../../assets/luta-demo-1080p.mp4" type="video/mp4" />
</video>

I started working on Luta after trying to ship my own web apps with Compose Multiplatform. Standard Compose for Web compiles Skia to WebAssembly and paints the whole screen onto an HTML `<canvas>`. That works well when you need pixel-identical graphics or custom shaders across platforms, but for normal forms, dashboards, and content pages it runs into practical browser limits:

- Shipping the Skia runtime (`skiko.wasm` + `skiko.mjs`) adds `9,058 KiB` raw (`3,276 KiB` gzipped) before any app code loads.
- Opening DevTools and inspecting a button or label selects only `<canvas>`. You cannot inspect layout bounds, computed CSS, box shadows, or ARIA attributes.
- Browser Find-in-Page (`Cmd/Ctrl+F`), native text selection, right-click copy, and built-in page translation cannot read pixels painted onto a canvas.
- Browser extensions such as Google Input Tools anchor candidate popups to real DOM inputs and write directly to `HTMLInputElement.value`, leaving canvas text fields out of sync.
- Under the W3C Paint Timing spec, `<canvas>` is excluded from Largest Contentful Paint (`LCP`), so Lighthouse reports `NO_LCP` (`Perf: N/A`) and crawlers see an empty canvas.
- Without real DOM elements there is no path to server-rendered HTML or lazy hydration, Wasm Webpack dev rebuilds routinely take 20–35 seconds and wipe client state, and `WebElementView` HTML overlays float above `<canvas>` where Compose dialogs cannot stack over them.

Compose HTML and Kobweb emit clean DOM and small bundles, but they ask you to rewrite web screens in a separate HTML/CSS DSL instead of reusing `commonMain` Compose UI and Material 3. React or TypeScript solves the browser side, at the cost of splitting the web frontend out of Kotlin. I wanted to see if we could keep existing `commonMain` Compose UI and still emit real DOM nodes in the browser.

---

## One Plugin, Same `commonMain` Code

Luta replaces only the `webMain` implementation of three Compose UI modules (`ui`, `ui-graphics`, `ui-text`) via a single Gradle plugin. Upstream `foundation`, `material3`, `components-resources`, and all non-web targets stay as they are, and you can switch back to Skia Canvas at any time with `-Pluta.engine=CANVAS` and zero `.kt` changes.

=== "Single Module (composeApp)"

    ```kotlin
    // composeApp/build.gradle.kts
    plugins {
      kotlin("multiplatform") version "2.3.21"
      id("org.jetbrains.compose") version "1.10.1"
      id("org.jetbrains.kotlin.plugin.compose") version "2.3.21"
      id("io.github.aryapreetam.luta") version "0.0.3"
    }
    ```

=== "Multi-Module (e.g. Now in Android)"

    ```kotlin
    // root build.gradle.kts
    plugins {
      id("io.github.aryapreetam.luta") version "0.0.3" apply false
    }

    subprojects {
      pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        apply(plugin = "io.github.aryapreetam.luta")
      }
    }
    ```

You can run locally with Vite 8 or build both DOM and Canvas outputs from the same source to compare them side by side:

```bash
# Fast web dev loop (Kotlin/JS + Vite 8, preserves remember state, 0 full reloads)
./gradlew :composeApp:hotRunJs

# Production Zero-Skiko DOM bundle (Vite 8 + Rolldown, 0 B skiko.wasm)
./gradlew clean :composeApp:wasmJsViteDistribution

# Upstream Skia Canvas baseline from the exact same code
./gradlew clean :composeApp:wasmJsBrowserDistribution -Pluta.engine=CANVAS
```

---

## Real Apps Running on HTML DOM

To test Luta beyond toy counters, I ran it against five real Compose Multiplatform applications without rewriting their `commonMain` UI. Switch tabs below to inspect each one rendered directly to DOM nodes (`0` `<canvas>`, `0 B` `skiko.wasm`):

=== "Luta Starter (DevTools)"

    Generated with [Compose Multiplatform Wizard](https://terrakok.github.io/Compose-Multiplatform-Wizard/) and configured with Luta ([repo](https://github.com/aryapreetam/luta-starter) · [live DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/)). Chrome DevTools inspects the real `<button>`, custom `IndieFlower` `FontFace` text, rotating vector drawable, and decoupled `<div data-luta-shadow-for>` element directly in the Elements panel.

    <figure class="luta-figure" markdown="1">
    ![Chrome DevTools inspecting native HTML button and decoupled shadow element in luta-starter rendered with Luta DOM](../../assets/luta-starter-devtools-dom.webp)
    <figcaption>Chrome DevTools Elements panel on <code>luta-starter</code> showing computed CSS <code>border-radius</code>, <code>box-shadow</code>, and native HTML controls.</figcaption>
    </figure>

=== "Playground (6-Card)"

    A Foundation-only 6-card testbed ([live DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas 1.10](https://aryapreetam.github.io/luta/demo-canvas/) · [Canvas 1.13](https://aryapreetam.github.io/luta/playground-canvas-latest/)) exercising counter clicks, Devanagari / Google Input Tools text input, selectable text with right-click copy and `Cmd/Ctrl+F`, native `<input type="date">` `WebElementView` stacking, `<form>` with `ContentType` autocomplete tokens triggering Chrome Password Manager, and an inline `<svg>` gradient wave.

    <figure class="luta-figure" markdown="1">
    ![Luta 6-card Playground in wide 3-column layout with Chrome Password Manager anchored to Card 05 NewPassword input](../../assets/playground-dom-wide.webp)
    <figcaption>Luta 6-card Playground on <code>Engine.DOM</code>: Chrome's native Password Manager popup anchors directly to Card 05's <code>&lt;form&gt;</code> + <code>ContentType.NewPassword</code> input.</figcaption>
    </figure>

=== "Material 3 Gallery"

    Unmodified [`compose-material-3-gallery`](https://github.com/aryapreetam/compose-material-3-gallery) ([live DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/)) rendering Material 3 buttons, FABs, filled/outlined text fields, icons, theme pickers, and rounded dropdown menus with decoupled shadows.

    <figure class="luta-figure" markdown="1">
    ![Unmodified Compose Material 3 Gallery rendered to HTML DOM with elevated buttons, icons, and rounded dropdown menu](../../assets/m3-gallery-dom.webp)
    <figcaption>Material 3 Gallery compiled from unchanged <code>commonMain</code> source on <code>Engine.DOM</code>.</figcaption>
    </figure>

=== "Parikshan Showcase"

    Multi-screen form, overlay, navigation, scroll, and accessibility showcase from [Parikshan](https://github.com/aryapreetam/parikshan) ([live DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/)), running Material 3 outlined text fields, password fields, filter chips, sliders, and navigation drawers on DOM.

    <figure class="luta-figure" markdown="1">
    ![Parikshan Showcase Form and State Playground rendered to HTML DOM](../../assets/parikshan-showcase-dom.webp)
    <figcaption>Parikshan Showcase Form &amp; State Playground running on <code>Engine.DOM</code>.</figcaption>
    </figure>

=== "Now in Android CMP"

    Multi-module [`now-in-cmp`](https://github.com/aryapreetam/now-in-cmp) ([live DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/)) running with async SQLite Wasm, Coil 3 image decoding, adaptive navigation rail, and topic feeds on native HTML DOM.

    <figure class="luta-figure" markdown="1">
    ![Now in Android CMP feed rendered to HTML DOM with Coil images and topic tags](../../assets/now-in-cmp-dom.webp)
    <figcaption>Now in Android CMP For You feed running on <code>Engine.DOM</code> with SQLite Wasm and Coil 3.</figcaption>
    </figure>

---

## Measured Across 6 Apps

All measurements below were captured on Compose Multiplatform `1.10.1` and Kotlin `2.3.21` from identical `commonMain` codebases (`Engine.DOM` via `wasmJsViteDistribution` vs. `Engine.CANVAS` via `wasmJsBrowserDistribution -Pluta.engine=CANVAS`, shipped `.wasm` + `.js` compressed with `gzip -c`).

<figure class="luta-figure luta-figure--chart">
  <svg viewBox="0 0 820 355" role="img" aria-label="Gzipped wasm plus js bundle size comparison between Canvas and Luta DOM across 6 applications">
    <text x="16" y="28" font-size="17" class="luta-chart-title">Shipped .wasm + .js payload across 6 Compose Web apps</text>
    <text x="16" y="47" font-size="12" class="luta-chart-sub">GZIPPED SIZE (MiB) · LOWER IS BETTER · 0 B SKIKO.WASM IN ALL LUTA DOM BUILDS</text>

    <!-- Legend -->
    <rect x="16" y="62" width="12" height="10" rx="2" fill="#4F46E5"/>
    <text x="34" y="71" font-size="12" class="luta-chart-label">Luta (Engine.DOM, Vite)</text>
    <rect x="200" y="62" width="12" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="218" y="71" font-size="12" class="luta-chart-sub">Upstream Skia (Engine.CANVAS, Webpack)</text>

    <!-- Callout box on right -->
    <rect x="612" y="90" width="194" height="118" rx="8" fill="#4F46E5" opacity="0.09" stroke="#4F46E5" stroke-opacity="0.35"/>
    <text x="628" y="122" font-size="23" font-weight="700" fill="#4F46E5">Up to 91.5%</text>
    <text x="628" y="144" font-size="15" font-weight="600" class="luta-chart-title">smaller gzipped</text>
    <text x="628" y="168" font-size="11.5" class="luta-chart-sub">85.8% smaller on Wizard M3</text>
    <text x="628" y="185" font-size="11.5" class="luta-chart-sub">58.8% smaller on Now in CMP</text>
    <text x="628" y="201" font-size="11.5" class="luta-chart-sub">(even incl. SQLite Wasm)</text>

    <!-- Scale: max 5.6 MiB -> 390px (x=175 to x=565, 69.64 px/MiB) -->
    <line x1="175" y1="86" x2="175" y2="334" class="luta-chart-grid" stroke-width="1"/>
    <line x1="314" y1="86" x2="314" y2="334" class="luta-chart-grid" stroke-dasharray="3,3" stroke-width="1"/>
    <line x1="454" y1="86" x2="454" y2="334" class="luta-chart-grid" stroke-dasharray="3,3" stroke-width="1"/>
    <text x="175" y="348" font-size="10.5" text-anchor="middle" class="luta-chart-sub">0 MiB</text>
    <text x="314" y="348" font-size="10.5" text-anchor="middle" class="luta-chart-sub">2 MiB</text>
    <text x="454" y="348" font-size="10.5" text-anchor="middle" class="luta-chart-sub">4 MiB</text>

    <!-- Row 1: Starter (0.31 vs 3.61 MiB) -->
    <text x="165" y="106" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Starter (floor)</text>
    <rect x="175" y="92" width="21.4" height="12" rx="3" fill="#4F46E5"/>
    <text x="202" y="102" font-size="11.5" font-weight="700" fill="#4F46E5">314 KiB (-91.5%)</text>
    <rect x="175" y="106" width="251.4" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="432" y="115" font-size="11" class="luta-chart-sub">3.61 MiB</text>

    <!-- Row 2: Luta Starter (0.54 vs 3.81 MiB) -->
    <text x="165" y="148" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Luta Starter (M3)</text>
    <rect x="175" y="134" width="37.7" height="12" rx="3" fill="#4F46E5"/>
    <text x="219" y="144" font-size="11.5" font-weight="700" fill="#4F46E5">554 KiB (-85.8%)</text>
    <rect x="175" y="148" width="265.3" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="446" y="157" font-size="11" class="luta-chart-sub">3.81 MiB</text>

    <!-- Row 3: Playground 6-Card (0.58 vs 3.90 MiB) -->
    <text x="165" y="190" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Playground (6-card)</text>
    <rect x="175" y="176" width="40.2" height="12" rx="3" fill="#4F46E5"/>
    <text x="221" y="186" font-size="11.5" font-weight="700" fill="#4F46E5">592 KiB (-85.2%)</text>
    <rect x="175" y="190" width="271.6" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="453" y="199" font-size="11" class="luta-chart-sub">3.90 MiB</text>

    <!-- Row 4: Parikshan Showcase (1.34 vs 4.60 MiB) -->
    <text x="165" y="232" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Parikshan Showcase</text>
    <rect x="175" y="218" width="93.3" height="12" rx="3" fill="#4F46E5"/>
    <text x="274" y="228" font-size="11.5" font-weight="700" fill="#4F46E5">1.34 MiB (-71.0%)</text>
    <rect x="175" y="232" width="320.3" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="501" y="241" font-size="11" class="luta-chart-sub">4.60 MiB</text>

    <!-- Row 5: Material 3 Gallery (1.44 vs 4.67 MiB) -->
    <text x="165" y="274" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Material 3 Gallery</text>
    <rect x="175" y="260" width="100.3" height="12" rx="3" fill="#4F46E5"/>
    <text x="281" y="270" font-size="11.5" font-weight="700" fill="#4F46E5">1.44 MiB (-69.2%)</text>
    <rect x="175" y="274" width="325.2" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="506" y="283" font-size="11" class="luta-chart-sub">4.67 MiB</text>

    <!-- Row 6: Now in Android CMP (2.27 vs 5.52 MiB) -->
    <text x="165" y="316" font-size="12" font-weight="600" text-anchor="end" class="luta-chart-label">Now in Android CMP</text>
    <rect x="175" y="302" width="158.1" height="12" rx="3" fill="#4F46E5"/>
    <text x="339" y="312" font-size="11.5" font-weight="700" fill="#4F46E5">2.27 MiB (-58.8%)</text>
    <rect x="175" y="316" width="384.4" height="10" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="565" y="325" font-size="11" class="luta-chart-sub">5.52 MiB</text>
  </svg>
  <figcaption>Gzipped shipped <code>.wasm</code> + <code>.js</code> payloads across 6 Compose Multiplatform applications built from identical <code>commonMain</code> codebases.</figcaption>
</figure>

<figure class="luta-figure luta-figure--chart">
  <svg viewBox="0 0 820 260" role="img" aria-label="Interaction to Next Paint and web edit-reload latency comparing Canvas and Luta DOM">
    <!-- Left panel: Interactive INP -->
    <text x="16" y="26" font-size="15.5" class="luta-chart-title">Interactive INP (Lighthouse startTimespan)</text>
    <text x="16" y="44" font-size="11" class="luta-chart-sub">MILLISECONDS · LOWER IS BETTER</text>

    <!-- Scale left: 800 ms -> 240px (x=140 to x=380, 0.3 px/ms) -->
    <line x1="140" y1="60" x2="140" y2="236" class="luta-chart-grid" stroke-width="1"/>
    <!-- Luta Starter: 17.5 vs 90.0 -->
    <text x="132" y="80" font-size="11.5" font-weight="600" text-anchor="end" class="luta-chart-label">Luta Starter</text>
    <rect x="140" y="66" width="8" height="11" rx="2" fill="#059669"/>
    <text x="154" y="75" font-size="11" font-weight="700" fill="#059669">17.5 ms (-80.6%)</text>
    <rect x="140" y="79" width="27" height="9" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="173" y="87" font-size="10.5" class="luta-chart-sub">90.0 ms Canvas</text>

    <!-- Parikshan: 63.0 vs 197.1 -->
    <text x="132" y="128" font-size="11.5" font-weight="600" text-anchor="end" class="luta-chart-label">Parikshan</text>
    <rect x="140" y="114" width="19" height="11" rx="2" fill="#059669"/>
    <text x="165" y="123" font-size="11" font-weight="700" fill="#059669">63.0 ms (-68.0%)</text>
    <rect x="140" y="127" width="59" height="9" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="205" y="135" font-size="10.5" class="luta-chart-sub">197.1 ms Canvas</text>

    <!-- M3 Gallery: 124.2 vs 134.9 -->
    <text x="132" y="176" font-size="11.5" font-weight="600" text-anchor="end" class="luta-chart-label">M3 Gallery</text>
    <rect x="140" y="162" width="37" height="11" rx="2" fill="#059669"/>
    <text x="183" y="171" font-size="11" font-weight="700" fill="#059669">124.2 ms (-7.9%)</text>
    <rect x="140" y="175" width="40.5" height="9" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="186" y="183" font-size="10.5" class="luta-chart-sub">134.9 ms Canvas</text>

    <!-- Now in CMP: 210.2 vs 770.2 -->
    <text x="132" y="222" font-size="11.5" font-weight="600" text-anchor="end" class="luta-chart-label">Now in CMP</text>
    <rect x="140" y="208" width="63" height="11" rx="2" fill="#059669"/>
    <text x="209" y="217" font-size="11" font-weight="700" fill="#059669">210.2 ms (-72.7%)</text>
    <rect x="140" y="221" width="231" height="9" rx="2" fill="#94A3B8" opacity="0.55"/>
    <text x="377" y="229" font-size="10.5" class="luta-chart-sub">770 ms</text>

    <!-- Divider -->
    <line x1="430" y1="18" x2="430" y2="244" class="luta-chart-grid" stroke-width="1"/>

    <!-- Right panel: Web Dev Edit Loop on luta-starter -->
    <text x="450" y="26" font-size="15.5" class="luta-chart-title">Web Edit-to-Browser Loop (luta-starter)</text>
    <text x="450" y="44" font-size="11" class="luta-chart-sub">1-LINE APP.KT EDIT · WARM SECONDS · LOWER IS BETTER</text>

    <!-- Scale right: 36s -> 260px (x=450 to x=710, 7.22 px/s) -->
    <text x="450" y="80" font-size="11.5" font-weight="600" class="luta-chart-label">hotRunJs (Kotlin/JS + Vite 8 HMR · 0 reloads)</text>
    <rect x="450" y="87" width="40.9" height="16" rx="3" fill="#4F46E5"/>
    <text x="498" y="99" font-size="12" font-weight="700" fill="#4F46E5">5.66 s (6.1× faster)</text>

    <text x="450" y="135" font-size="11.5" font-weight="600" class="luta-chart-label">DOM Wasm dev recompile (0 B Skiko)</text>
    <rect x="450" y="142" width="161" height="16" rx="3" fill="#6366F1" opacity="0.72"/>
    <text x="618" y="154" font-size="11.5" class="luta-chart-label">22.29 s (-35.3%)</text>

    <text x="450" y="190" font-size="11.5" font-weight="600" class="luta-chart-label">Canvas Wasm Webpack dev rebuild (full reload)</text>
    <rect x="450" y="197" width="248.8" height="16" rx="3" fill="#94A3B8" opacity="0.6"/>
    <text x="706" y="209" font-size="11.5" class="luta-chart-sub">34.46 s</text>

    <text x="450" y="238" font-size="10.5" class="luta-chart-sub">wasmJsViteRun startup: 423 ms · minimal starter HMR: 1.82 s</text>
  </svg>
  <figcaption>Left: click Interaction to Next Paint (<code>startTimespan</code>) across Canvas vs. Luta DOM. Right: warm 1-line edit latency on the multiplatform <code>luta-starter</code> template (of the <code>5.66 s</code> total, the Vite-to-DOM browser swap itself takes <code>~120–185 ms</code>).</figcaption>
</figure>

| Application | Canvas `.wasm` + `.js` | Luta DOM `.wasm` + `.js` | Desktop Lighthouse (`DOM`) | Live Side-by-Side |
| :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `9.86 MiB` (`3.61 MiB` gz) | **`937.7 KiB`** (`313.9 KiB` gz) | **`100 / 100 / 96 / 90`** (`261 ms` FCP) | [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `10.59 MiB` (`3.81 MiB` gz) | **`1.74 MiB`** (`554.2 KiB` gz) | **`99 / 100 / 100 / 90`** (`317 ms` FCP) | [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| Playground *(6-Card Foundation)* | `10.87 MiB` (`3.90 MiB` gz) | **`1.84 MiB`** (`591.5 KiB` gz) | **`97 / 89 / 96 / 90`** (`958 ms` FCP) | [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Parikshan Showcase](https://github.com/aryapreetam/parikshan) | `13.64 MiB` (`4.60 MiB` gz) | **`4.77 MiB`** (`1.34 MiB` gz) | **`89 / 100 / 96 / 91`** (`297 ms` FCP) | [DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `14.17 MiB` (`4.67 MiB` gz) | **`5.26 MiB`** (`1.44 MiB` gz) | **`69 / 70 / 96 / 90`** (`338 ms` FCP) | [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `16.43 MiB` (`5.52 MiB` gz) | **`7.57 MiB`** (`2.27 MiB` gz) | *Async SQLite worker* (`289 ms` FCP) | [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

!!! info "`0.0.3` (`Optimization.Safe`) vs. Latest Compose Multiplatform `1.13.0` Canvas"
    On `0.0.3` (adding Phase 2 CSS Flexbox/Grid, `<form>`/`autocomplete`, and Binaryen `Optimization.Safe`), the updated 6-card Playground ships **`620.1 KiB` gzipped** (`1.93 MiB` raw). Compiled from the same Kotlin sources against upstream **CMP `1.13.0` + Kotlin `2.5.0`** ([live preview](https://aryapreetam.github.io/luta/playground-canvas-latest/)), the Canvas bundle ships **`3,959.8 KiB` (`3.87 MiB`) gzipped** (`10.32 MiB` raw, including `7.07 MiB` raw / `2.89 MiB` gz `skiko.wasm`) — `0.26%` below CMP `1.10.1` Canvas and **`6.39×`** larger than `Engine.DOM` (`-84.3%`).

Full Desktop/Mobile Lighthouse tables, TBT/CLS notes, and `0.0.3` multi-app payload metrics live in [Benchmarks](../../reference/benchmarks.md).

---

## How the DOM Bridge Works

Simply excluding `org.jetbrains.skiko` in a consumer Gradle build does not work. Upstream `ui-wasm-js.klib` links directly against Skiko IR symbols, K2 compiler plugins cannot rewrite pre-compiled upstream KLibs, and KMP enforces a 1:1 `expect`/`actual` match inside the defining module.

Instead, Luta maintains a small quarantined branch of `compose-multiplatform-core` that modifies only the web source sets of `compose:ui:ui`, `compose:ui:ui-graphics`, and `compose:ui:ui-text`. Zero files are touched in `commonMain`, `foundation`, `material`, or `material3` (Material 3 and Foundation sit untouched on top as normal UI libraries).

```mermaid
flowchart LR
  A["Your Compose UI<br/>(untouched commonMain & UI libraries)"] --> B["LayoutNode &<br/>NodeCoordinator"]
  B --> C["DomComposeOwner<br/>(webMain · 1:1 nodeDomMap)"]
  C --> D["Semantic HTML & ARIA<br/>(div, button, checkbox, switch)"]
  C --> E["DomCanvas<br/>(CSS Fast Path + SVG)"]
  C --> F["DomTextMeasurer & DomParagraph<br/>(Cached DOM Probe -> span)"]
  C --> G["DomTextInputService &<br/>WebElementView"]
```

---

## Native Browser Behavior in Practice

Rendering directly to HTML nodes changes concrete browser behaviors compared to painting pixels onto a `<canvas>`:

<div class="luta-figure-grid" markdown="1">
  <figure class="luta-figure" markdown="1">
  ![Engine.CANVAS WebElementView <input type="date"> punching above Compose Dialog and modal scrim, with tofu Devanagari glyphs](../../assets/playground-dialog-interop-canvas.webp)
  <figcaption><code>Engine.CANVAS</code> (<code>CMP 1.10.1</code>): <code>WebElementView</code> floats above <code>&lt;canvas&gt;</code>, so the native <code>&lt;input type="date"&gt;</code> punches through the Compose <code>Dialog</code> and scrim (and offline Skia lacks Devanagari glyph fallback).</figcaption>
  </figure>

  <figure class="luta-figure" markdown="1">
  ![Engine.DOM Compose Dialog stacking cleanly above native HTML <input type="date"> inside WebElementView](../../assets/playground-dialog-interop-dom.webp)
  <figcaption><code>Engine.DOM</code>: <code>WebElementView</code> mounts inside its <code>LayoutNode</code> DOM host, so normal HTML z-order keeps the Compose <code>Dialog</code> and scrim above <code>&lt;input type="date"&gt;</code> and renders system Devanagari fonts.</figcaption>
  </figure>
</div>

- **Foreground `<form>` inputs & browser extensions:** Focused single-line text fields mount visible `<input>` controls inside `<form data-luta-form="true">` with 36 `ContentType` `autocomplete` tokens — enabling Google Password Manager (visible in Playground Card 05), browser autofill, Google Input Tools, drag-selection, and native right-click Paste/Spellcheck instead of Canvas's offscreen `autocomplete="off"` backing node.
- **CSS Flexbox/Grid, decoupled shadows, and `<svg>` vectors:** `DomLayoutClassifier` maps Compose `Row`/`Column`/`Box` geometry to native CSS `flex` / `grid`, elevation shadows render on sibling `<div data-luta-shadow-for>` nodes so `overflow: clip` / `clip-path` never clips shadows, and paths/gradients translate to inline `<svg>` (`<= 33.3 ms` frame time on layout transitions).
- **In-place HMR (`hotRunJs`):** Code edits swap Kotlin/JS ES modules via an internal `staticCompositionLocalOf` generation token (`4.88–6.89 s` warm edits on `luta-starter`, `0` browser reloads), preserving `remember` + `rememberSaveable` state with automatic `SaveableStateRegistry` fallback on structural edits.

---

## Current State and Honest Expectations

Luta `0.0.3` targets Compose Multiplatform `1.10.1` and Kotlin `2.3.21`. While `luta-starter`, Material 3 Gallery, Parikshan Showcase, Now in Android CMP, and production multi-module apps run with `0 B` `skiko.wasm` and `0` `IrLinkageError`s, several gaps remain (see [Known Limitations](../../reference/known-limitations.md) and [Roadmap](../../roadmap.md)):

- **Tracked `0.0.4` / `0.1.0` work:** Right-to-left layout (`LayoutDirection.Rtl`), dynamic `WindowInsets` / `imePadding`, browser history `popstate` integration, custom `Tab` / `Shift+Tab` focus traversal, multi-browser WebKit/Firefox E2E CI, and rebasing onto Compose Multiplatform `1.13.0` + Kotlin `2.5.0`.
- **When to keep `-Pluta.engine=CANVAS`:** Custom SkSL/AGSL `RuntimeShader`s, `ImageShader` tiling, games, and pixel-identical cross-browser canvas art still belong on Skia Canvas — toggle per build without altering `.kt` code.
- **Cold-load SSR:** Initial loads still fetch and instantiate the Kotlin/Wasm binary; server-rendered HTML and progressive hydration are planned for Phase 3.

If you are building Compose Multiplatform web apps, try [Quickstart](../../getting-started/quickstart.md) or the [live Playground](https://aryapreetam.github.io/luta/demo/), and report issues or version requests on [GitHub](https://github.com/aryapreetam/luta/issues).
