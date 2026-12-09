# Benchmarks & Core Web Vitals

All full Lighthouse + Vite measurements in Sections 1–5 were captured on Compose Multiplatform `1.10.1` and Kotlin `2.3.21` against Luta `0.0.2` (with upstream Kotlin/Wasm Binaryen flags). Section 6 records `0.0.3` payload sizes under the new `Optimization.Safe` default (which strips `--fast-math` and `--traps-never-happen`) alongside Phase 2 CSS Flexbox/Grid and `<form>`/`autocomplete`.

**Scope note:** Payload totals measure shipped **`.wasm` + `.js`** executables (including SQLite Wasm/JS workers where used by *Now in Android CMP*), excluding `.js.map` source maps and shared `composeResources/` assets whose sizes do not depend on `Engine.DOM` vs. `Engine.CANVAS`. Webpack columns use `wasmJsBrowserDistribution`; Vite columns use `wasmJsViteDistribution` (see [Webpack vs. Vite guide](../configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap)).

---

## 1. Bundle & Performance Summary (`Engine.CANVAS` vs. `Engine.DOM`)

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Payload Reduction & Highlights | Live Links |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `8.24 MiB` -> **`0 B`** | `9.86 MiB` (`3.61 MiB` gz) | **`937.7 KiB`** (`313.9 KiB` gz) | **`-91.5%`** gz · Desktop `100/100/96/90` · FCP `261 ms` vs `1,043 ms` | [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `8.24 MiB` -> **`0 B`** | `10.59 MiB` (`3.81 MiB` gz) | **`1.74 MiB`** (`554.2 KiB` gz) | **`-85.8%`** gz · Desktop `99/100/100/90` · INP `17.5 ms` (`-80.6%`) | [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| Playground *(6-Card Foundation)* | `8.24 MiB` -> **`0 B`** | `10.87 MiB` (`3.90 MiB` gz) | **`1.84 MiB`** (`591.5 KiB` gz) | **`-85.2%`** gz · Desktop `97/89/96/90` · FCP `958 ms` vs `2,306 ms` | [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Parikshan Showcase](https://github.com/aryapreetam/parikshan) | `8.24 MiB` -> **`0 B`** | `13.64 MiB` (`4.60 MiB` gz) | **`4.77 MiB`** (`1.34 MiB` gz) | **`-71.0%`** gz · Mobile INP `63.0 ms` (`-68.0%`) | [DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `8.24 MiB` -> **`0 B`** | `14.17 MiB` (`4.67 MiB` gz) | **`5.26 MiB`** (`1.44 MiB` gz) | **`-69.2%`** gz · Desktop FCP `338 ms` (-59.7%) | [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `8.24 MiB` -> **`0 B`** | `16.43 MiB` (`5.52 MiB` gz) | **`7.57 MiB`** (`2.27 MiB` gz) | **`-58.8%`** gz · Mobile INP `210.2 ms` (`-72.7%`) | [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

---

## 2. Core Web Vitals & Lighthouse (`Desktop` + `Mobile` + `INP`)

Measured with Lighthouse `12.6.1` in headless Chrome (`1280x800` / default presets) over a local HTTP/1.1 `gzip` server (`Accept-Encoding: gzip`, `Vary: Accept-Encoding`, `application/wasm`).

### Navigation Audits (Desktop `10 Mbps` & Mobile `Slow 4G + 4x CPU`)

| App (`Engine`) | Desktop Perf / A11y / BP / SEO | Desktop FCP / LCP / SI | Mobile Perf | Mobile FCP / LCP / SI | Main-Thread Bootup (`Desktop` / `Mobile`) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Starter (`DOM`) | **`100` / `100` / `96` / `90`** | `261 ms` / `621 ms` / `464 ms` | **`96`** | `905 ms` / `2,780 ms` / `1,387 ms` | `96 ms` / `216 ms` |
| Starter (`Canvas`) | *N/A (`NO_LCP`)* / `94` / `96` / `90` | `1,043 ms` / — / `1,661 ms` | *N/A (`NO_LCP`)* | `2,026 ms` / — / `4,477 ms` | `344 ms` / `1,353 ms` |
| Luta Starter (`DOM`) | **`99` / `100` / `100` / `90`** | `317 ms` / `993 ms` / `642 ms` | **`82`** | `1,248 ms` / `4,755 ms` / `2,181 ms` | `195 ms` / `632 ms` |
| Luta Starter (`Canvas`) | *N/A (`NO_LCP`)* / `94` / `100` / `90` | `428 ms` / — / `1,855 ms` | *N/A (`NO_LCP`)* | `5,112 ms` / — / `5,209 ms` | `1,053 ms` / `2,240 ms` |
| Playground (`DOM`) | **`97` / `89` / `96` / `90`** | `958 ms` / `1,018 ms` / `958 ms` | **`53`** | `4,775 ms` / `5,225 ms` / `4,775 ms` | `298 ms` / `1,741 ms` |
| Playground (`Canvas`) | *N/A (`NO_LCP`)* / `90` / `96` / `90` | `2,306 ms` / — / `2,306 ms` | *N/A (`NO_LCP`)* | `2,673 ms` / — / `4,198 ms` | `752 ms` / `2,891 ms` |
| M3 Gallery (`DOM`) | **`69`** / `70` / `96` / `90` | `338 ms` / `1,780 ms` / `3,168 ms` | **`41`** | `1,217 ms` / `9,644 ms` / `6,622 ms` | `827 ms` / `3,134 ms` |
| M3 Gallery (`Canvas`) | *N/A (`NO_LCP`)* / `78` / `96` / `90` | `838 ms` / — / `2,543 ms` | *N/A (`NO_LCP`)* | `2,331 ms` / — / `7,477 ms` | `1,600 ms` / `5,716 ms` |
| Parikshan (`DOM`) | **`89` / `100` / `96` / `91`** | `297 ms` / `2,041 ms` / `1,421 ms` | **`60`** | `1,215 ms` / `12,029 ms` / `5,524 ms` | `209 ms` / `907 ms` |
| Parikshan (`Canvas`) | *N/A (`NO_LCP`)* / `94` / `96` / `90` | `446 ms` / — / `1,784 ms` | *N/A (`NO_LCP`)* | `1,716 ms` / — / `6,201 ms` | `701 ms` / `2,183 ms` |
| Now in CMP (`DOM`) | *N/A (`NO_LCP`)* / `83` / `96` / `91` | `289 ms` / — / `1,966 ms` | *N/A (`NO_LCP`)* | `1,208 ms` / — / `6,636 ms` | `2,066 ms` / `8,876 ms` |
| Now in CMP (`Canvas`) | *N/A (`NO_LCP`)* / `81` / `96` / `90` | `420 ms` / — / `2,712 ms` | *N/A (`NO_LCP`)* | `1,725 ms` / — / `10,782 ms` | `3,710 ms` / `13,788 ms` |

### Interactive INP (`startTimespan`, `4x` Mobile CPU Throttling)

Measured by clicking identical `(x, y)` UI targets across DOM and Canvas builds under Lighthouse `startTimespan`:

| Application | Measured Interaction | `Engine.DOM` INP | `Engine.CANVAS` INP | Delta |
| :--- | :--- | :--- | :--- | :--- |
| Luta Starter | `Theme` button toggle | **`17.5 ms`** | `90.0 ms` | **`-80.6%`** |
| Playground (6-Card) | `+1` counter click | **`16.7 ms`** | `11.0 ms` | Both `< 20 ms` |
| Material 3 Gallery | `Color` bottom nav tab click | **`124.2 ms`** | `134.9 ms` | **`-7.9%`** (both `< 200 ms`) |
| Parikshan Showcase | `Home` tab click | **`63.0 ms`** | `197.1 ms` | **`-68.0%`** |
| Now in Android CMP | `Interests` nav tab click | **`210.2 ms`** | `770.2 ms` | **`-72.7%`** |

### Notes on Measured Web Vitals Behavior

- **`NO_LCP` on `<canvas>` apps:** Under the W3C Paint Timing specification, `<canvas>` elements are not eligible Largest Contentful Paint (`LCP`) candidates. Because Canvas-rendered Compose apps paint into a `<canvas>` without text/image DOM content, Lighthouse navigation fails LCP (`NO_LCP` -> `Perf: N/A`). `Engine.DOM` emits real `<span data-luta-text>` and `<svg>` nodes that Chrome measures directly. (*Now in Android CMP* also timed out LCP in both modes because async SQLite WebWorker initialization finishes after Lighthouse's capture window; pre-rendered SSR HTML in Phase 3 addresses this.)
- **CLS & TBT:** All 12 endpoints measured **`0` Cumulative Layout Shift (`CLS`)** during load. Desktop `TBT` was `0 ms` (Starter DOM & Luta Starter DOM), `35 ms` (Playground DOM), `37 ms` (Parikshan DOM), and `365 ms` (M3 Gallery DOM); Mobile `TBT` was `45 ms` (Starter DOM), `100 ms` (Luta Starter DOM), `602 ms` (Playground DOM), `406 ms` (Parikshan DOM), and `1,903 ms` (M3 Gallery DOM).
- **Accessibility visibility trade-off:** On *Material 3 Gallery*, exposing real DOM nodes surfaced contrast/unlabelled icon warnings already present in the sample source (`70` DOM vs `78` opaque Canvas), whereas semantic Compose screens like *Starter* (`100` vs `94`) and *Parikshan* (`100` vs `94`) benefit directly from HTML button/ARIA projection.

??? note "Metric & Core Web Vitals Glossary (`FCP`, `LCP`, `CLS`, `TBT`, `INP`, `SI`, `NO_LCP`)"
    - **FCP (First Contentful Paint):** Time from navigation until Chrome paints the first pixel of content (`<span>`, `<svg>`, or `<canvas>`). Lower is faster (`< 1,800 ms` is Good).
    - **LCP (Largest Contentful Paint):** Time until the largest visible text block or image element finishes rendering (`< 2,500 ms` is Good). Core Web Vital measuring perceived main-content readiness.
    - **`NO_LCP` on `<canvas>`:** Under the W3C Paint Timing specification, `<canvas>` elements are excluded from LCP eligibility. Canvas-only Compose apps leave Lighthouse without a qualifying text/image LCP target, causing `Perf: N/A` (`NO_LCP`) regardless of draw speed.
    - **CLS (Cumulative Layout Shift):** Sum of unexpected viewport layout shifts during load (`< 0.1` is Good; `0` means zero visual jump). Core Web Vital.
    - **TBT (Total Blocking Time):** Sum of main-thread task durations exceeding `50 ms` between FCP and Time to Interactive (`< 200 ms` on mobile/desktop is Good). Lab proxy for responsiveness during initial Wasm compilation/bootstrap.
    - **INP (Interaction to Next Paint):** Latency from a user tap/click/key event through event handlers to the next painted browser frame (`< 200 ms` is Good). Core Web Vital measuring real interaction responsiveness.
    - **SI (Speed Index):** How quickly visible pixels populate the viewport over time (weighted area above the completeness curve; lower is faster).
    - **Main-Thread Bootup (`bootup-time`):** Total JavaScript/Wasm script parse, compile, and execution time spent on Chrome's main thread during initial load.
    - **Perf / A11y / BP / SEO:** Lighthouse `0–100` category scores for Performance (weighted from FCP, LCP, TBT, CLS, SI), Accessibility (ARIA roles, labels, contrast), Best Practices, and SEO.

---

## 3. Detailed Artifact Breakdown: `samples/playground` (Webpack vs. Vite)

Built from the exact same `commonMain` source using `-Pluta.engine=CANVAS` vs. `Engine.DOM`:

| Artifact | `Engine.CANVAS` (`wasmJsBrowserDistribution`) | `Engine.DOM` (`wasmJsBrowserDistribution`) | `Engine.DOM` (`wasmJsViteDistribution`) |
| :--- | :--- | :--- | :--- |
| `skiko.wasm` | `8,440.4 KiB` (`3,208.1 KiB` gz) | **0 B (excluded)** | **0 B (excluded)** |
| App `.wasm` | `2,301.1 KiB` (`718.8 KiB` gz) | `1,858.4 KiB` (`584.3 KiB` gz) | `1,858.4 KiB` (`584.3 KiB` gz) |
| App `.js` *(incl. `skiko.mjs` in Canvas)* | `389.8 KiB` (`64.8 KiB` gz) | `26.4 KiB` (`6.8 KiB` gz) | `27.1 KiB` (`7.2 KiB` gz) |
| Source maps (`.js.map`) | `1,006.3 KiB` *(not fetched on load)* | `66.0 KiB` *(not fetched on load)* | **None (`0 B`)** |
| **Total shipped `.wasm` + `.js`** | **`11,131.3 KiB` (`3,991.7 KiB` gz)** | **`1,884.8 KiB` (`591.1 KiB` gz)** | **`1,885.5 KiB` (`591.5 KiB` gz)** |

---

## 4. Bundler Comparison: `wasmJsBrowserDistribution` vs. `wasmJsViteDistribution`

Because `Binaryen` (`compileProductionExecutableKotlinWasmJsOptimize`) optimizes `.wasm` binaries before JS bundling runs, emitted `.wasm` size is byte-for-byte identical under Webpack and Vite:

| Application (`Engine.DOM`) | `.wasm` Raw / Gzip *(identical)* | Bundler Notes (`wasmJsBrowserDistribution` vs. `wasmJsViteDistribution`) |
| :--- | :--- | :--- |
| Starter | `918.5 KiB` / `307.3 KiB` | Vite `23.8 KiB` JS (`6.8 KiB` gz, no `.js.map`) vs. Canvas Webpack `9.86 MiB` (`3.61 MiB` gz) |
| Luta Starter *(Wizard M3)* | `1,563.0 KiB` / `507.6 KiB` | Vite `217.1 KiB` JS (`46.5 KiB` gz, `247 ms` bundle vs. `3,282 ms` Webpack) vs. Canvas Webpack `10.59 MiB` (`3.81 MiB` gz) |
| Playground *(6-Card)* | `1,858.4 KiB` / `584.3 KiB` | Vite `27.1 KiB` JS (`7.2 KiB` gz, `200 ms` bundle vs. `892 ms` Webpack) vs. Canvas Webpack `10.87 MiB` (`3.90 MiB` gz) |
| Material 3 Gallery | `5,171.2 KiB` / `1,423.4 KiB` | Vite `220.5 KiB` JS (`47.0 KiB` gz, no `.js.map`) |
| Parikshan Showcase | `4,660.4 KiB` / `1,320.4 KiB` | Vite `222.5 KiB` JS (`47.6 KiB` gz, no `.js.map`) |
| Now in Android CMP *(excl. SQLite)* | `6,075.3 KiB` / `1,724.2 KiB` | Vite `229.0 KiB` app JS (`48.4 KiB` gz) + SQLite Wasm/JS (`1,448.0 KiB` / `554.9 KiB` gz) |

---

## 5. Dev Server & Edit-to-Browser Loop (`luta-starter`)

Measured on [`luta-starter`](https://github.com/aryapreetam/luta-starter) (multiplatform template with Android, iOS, JVM, Material 3, custom font, and Compose Resources) for a 1-line text edit in `App.kt` on the same machine:

| Workflow | Target & Bundler | Warm Edit -> Update | Runtime Behavior |
| :--- | :--- | :--- | :--- |
| `./gradlew :composeApp:hotRunJs` *(Luta Web HMR)* | Kotlin/JS + Vite 8 *(Browser DOM)* | **`5.66 s`** median (`4.88–6.89 s`; `1.82 s` on minimal `samples/starter`) | **`0` full reloads** (in-place swap preserves plain `remember` + `rememberSaveable`, automatic `SaveableStateRegistry` fallback on structural edits) |
| `./gradlew :composeApp:hotRunJvm --auto` *(Compose Hot Reload `1.0.0`)* | Kotlin/JVM on JBR 21 *(Desktop window only)* | `2.65 s` median (`2.52–4.61 s` uncached) | Desktop JVM bytecode swap (does not run in a browser or test DOM/CSS/JS interop) |
| `./gradlew :composeApp:wasmJsViteRun` *(Static Wasm serve)* | Kotlin/Wasm + Vite 8 *(Browser DOM)* | Vite ready in **`423 ms`** (`1.44 s` browser render) | Static dev serve (no watcher; pair with manual rebuild) |
| DOM Wasm dev recompile (`compileDevelopmentExecutableKotlinWasmJs`) | Kotlin/Wasm (`Engine.DOM`) | `22.29 s` (`-35.3%` vs. Canvas) | Full page reload (no Skiko linkage) |
| Canvas Wasm dev rebuild (`wasmJsBrowserDevelopmentWebpack -Pluta.engine=CANVAS`) | Kotlin/Wasm + Webpack 5 *(Browser Canvas)* | `34.46 s` | Full page reload (resets all state) |

---

## 6. `0.0.3` `Optimization.Safe` & CMP `1.13.0` Canvas Measurements

In `0.0.3`, `luta.optimization` defaults to `Optimization.Safe` (stripping `--fast-math` and `--traps-never-happen` from Binaryen) while adding Phase 2 CSS Flexbox/Grid layout synthesis and `<form>`/`autocomplete` DOM support. Measured `0.0.3` production outputs (`0 B` `skiko.wasm`, `0` `<canvas>`, `validateWasmBinary` `PASS`):

| Application | Task / Engine | `.wasm` Raw / Gzip | Shipped `.wasm` + `.js` (`gzip -c`) | Notes |
| :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `wasmJsViteDistribution` (`DOM`, `Safe`) | `958.3 KiB` / `321.7 KiB` | `982.2 KiB` raw / **`328.6 KiB`** gz | `+14.7 KiB` gz vs. `0.0.2` (`313.9 KiB` gz); `180` imports (`v8-full-instance`) |
| Playground *(6-Card Foundation)* | `wasmJsViteDistribution` (`DOM`, `Safe`) | `1,949.2 KiB` / `612.7 KiB` | `1.93 MiB` (`1,976.4 KiB`) raw / **`620.1 KiB`** gz | **`-84.3%`** vs. CMP `1.13` Canvas (`6.39x` smaller); `252` imports (`v8-full-instance`) |
| Playground *(CMP `1.10.1` + Kotlin `2.3.21`)* | `wasmJsBrowserDistribution` (`CANVAS`) | `8,440.4 KiB` Skiko + `2,218.2 KiB` app | `10.79 MiB` raw / **`3,970.3 KiB`** (`3.88 MiB`) gz | [Live `demo-canvas/`](https://aryapreetam.github.io/luta/demo-canvas/) |
| Playground *(CMP `1.13.0` + Kotlin `2.5.0`)* | `wasmJsBrowserDistribution` (`CANVAS`) | `7,241.1 KiB` Skiko + `2,609.9 KiB` app | `10.32 MiB` raw / **`3,959.8 KiB`** (`3.87 MiB`) gz | Only `-10.5 KiB` (`-0.26%`) gz vs. `1.10.1` Canvas ([Live `playground-canvas-latest/`](https://aryapreetam.github.io/luta/playground-canvas-latest/)) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `wasmJsBrowserDistribution` (`DOM`, `Safe`) | `1,639.4 KiB` / `540.5 KiB` | — *(Webpack `.wasm` only)* | `241` imports verified; `47` parity nodes (`0%` pixel diff) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `wasmJsBrowserDistribution` (`DOM`, `Safe`) | `5,504.0 KiB` / `1,499.3 KiB` | — *(Webpack `.wasm` only)* | `321` imports verified; `1,994` parity nodes (`0%` pixel diff) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) | `wasmJsBrowserDistribution` (`DOM`, `Safe`) | `6,450.7 KiB` / `1,846.3 KiB` | — *(Webpack `.wasm` only)* | `416` imports verified; `68` rendered DOM nodes |

---

## 7. Reproducing Locally

```bash
# DOM production distribution (Vite 8 + Rolldown, 0 B skiko.wasm, no .js.map)
./gradlew :samples:playground:wasmJsViteDistribution

# DOM vs. Canvas under identical Webpack bundler
./gradlew :samples:playground:wasmJsBrowserDistribution
./gradlew :samples:playground:wasmJsBrowserDistribution -Pluta.engine=CANVAS

# Verify 0 KB skiko.wasm (DOM)
find samples/playground/build/dist/wasmJs/vite -name "skiko.wasm"

# Measure raw and gzipped .wasm + .js sizes
for f in samples/playground/build/dist/wasmJs/vite/assets/*.{wasm,js}; do
  echo "$(basename "$f"): raw=$(wc -c < "$f")B gzip=$(gzip -c "$f" | wc -c)B"
done
```
