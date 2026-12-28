# Benchmarks & Core Web Vitals

All primary measurements in Sections 1–4 were captured on **Luta `0.1.0`** (**Compose Multiplatform `1.13.0`**, Binaryen `Optimization.Safe`; `Starter` and `Playground` on **Kotlin `2.4.20`** matching the deployed demos, external applications on **Kotlin `2.5.0`**). Section 5 preserves the `luta-starter` dev-server loop comparison, and Section 6 preserves historical `0.0.2` and `0.0.3` baselines (including *Parikshan Showcase*).

**Scope note:** Payload totals measure shipped **`.wasm` + `.js`** executables (including SQLite Wasm/JS workers where used by *Now in Android CMP*), excluding `.js.map` source maps and shared `composeResources/` assets whose sizes do not depend on `Engine.DOM` vs. `Engine.CANVAS`. Compression uses `gzip` level `6` uniformly across every file. Webpack columns use `wasmJsBrowserDistribution`; Vite columns use `wasmJsViteDistribution` (see [Webpack vs. Vite guide](../configuration/gradle-plugin.md#wasmjsbrowserdistribution-vs-wasmjsvitedistribution-and-jsmap)).

---

## 1. Bundle & Performance Summary (`0.1.0`, `Engine.CANVAS` vs. `Engine.DOM`)

| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Payload Reduction & Highlights | Live Links |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `7.07 MiB` -> **`0 B`** | `9.36 MiB` (`3.58 MiB` gz) | **`983.1 KiB`** (`343.4 KiB` gz) | **`-90.6%`** gz · Desktop `100/100/96/90` · FCP `265 ms` vs `1,058 ms` | [DOM](https://aryapreetam.github.io/luta/starter/) · [Canvas](https://aryapreetam.github.io/luta/starter-canvas/) |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `7.07 MiB` -> **`0 B`** | `10.08 MiB` (`3.81 MiB` gz) | **`1.80 MiB`** (`623.8 KiB` gz) | **`-84.0%`** gz · Desktop `99/100/100/90` · INP `481.6 ms` (`-39.2%`) | [DOM](https://aryapreetam.github.io/luta-starter/) · [Canvas](https://aryapreetam.github.io/luta-starter/canvas/) |
| Playground *(6-Card Foundation)* | `7.07 MiB` -> **`0 B`** | `10.20 MiB` (`3.85 MiB` gz) | **`1.81 MiB`** (`628.3 KiB` gz) | **`-84.0%`** gz · Desktop `96/88/96/90` · INP `326.0 ms` (`-58.0%`) | [DOM](https://aryapreetam.github.io/luta/demo/) · [Canvas](https://aryapreetam.github.io/luta/demo-canvas/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `7.07 MiB` -> **`0 B`** | `13.32 MiB` (`4.68 MiB` gz) | **`5.00 MiB`** (`1.50 MiB` gz) | **`-68.1%`** gz · Desktop `72/70/96/90` · INP `772.6 ms` (`-61.9%`) | [DOM](https://aryapreetam.github.io/compose-material-3-gallery/) · [Canvas](https://aryapreetam.github.io/compose-material-3-gallery/canvas/) |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `7.07 MiB` -> **`0 B`** | `15.41 MiB` (`5.49 MiB` gz) | **`7.28 MiB`** (`2.33 MiB` gz) | **`-57.5%`** gz · Desktop `82/87/96/91` · INP `552.9 ms` (`-55.1%`) | [DOM](https://aryapreetam.github.io/now-in-cmp/) · [Canvas](https://aryapreetam.github.io/now-in-cmp/canvas/) |

*Kotlin version note:* `Starter` and `Playground` were measured on Kotlin `2.4.20` (matching the deployed demos); *Luta Starter*, *Material 3 Gallery*, and *Now in Android CMP* were measured on Kotlin `2.5.0`. Compiling consumer apps with Kotlin `2.5.0` currently emits larger `.wasm` binaries than `2.4.20` (for example, `Starter` primary `.wasm` measures `400.3 KiB` gz on Kotlin `2.5.0` vs. `335.5 KiB` gz on Kotlin `2.4.20` at `gzip` level `6`).

---

## 2. Core Web Vitals & Lighthouse (`0.1.0`, `Desktop` + `Mobile` + `INP`)

Measured with Lighthouse `12.6.1` in headless Chrome (`--headless=new`) over a local HTTP/1.1 `gzip` server (`Accept-Encoding: gzip`, `Vary: Accept-Encoding`, `application/wasm`).

### Navigation Audits (Desktop `10 Mbps` & Mobile `Slow 4G + 4x CPU`)

| App (`Engine`) | Desktop Perf / A11y / BP / SEO | Desktop FCP / LCP / SI | Mobile Perf | Mobile FCP / LCP / SI | Main-Thread Bootup (`Desktop` / `Mobile`) |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Starter (`DOM`) | **`100` / `100` / `96` / `90`** | `265 ms` / `613 ms` / `431 ms` | **`95`** | `901 ms` / `2,931 ms` / `1,417 ms` | `61 ms` / `246 ms` |
| Starter (`Canvas`) | *N/A (`NO_LCP`)* / `94` / `96` / `90` | `1,058 ms` / — / `1,666 ms` | *N/A (`NO_LCP`)* | `1,636 ms` / — / `3,557 ms` | `402 ms` / `1,555 ms` |
| Luta Starter (`DOM`) | **`99` / `100` / `100` / `90`** | `287 ms` / `985 ms` / `617 ms` | **`70`** | `4,315 ms` / `5,002 ms` / `4,315 ms` | `175 ms` / `710 ms` |
| Luta Starter (`Canvas`) | *N/A (`NO_LCP`)* / `94` / `100` / `90` | `460 ms` / — / `1,565 ms` | *N/A (`NO_LCP`)* | `1,869 ms` / — / `4,257 ms` | `555 ms` / `2,366 ms` |
| Playground (`DOM`) | **`96` / `88` / `96` / `90`** | `1,019 ms` / `1,062 ms` / `1,019 ms` | **`60`** | `4,928 ms` / `5,244 ms` / `4,928 ms` | `313 ms` / `1,190 ms` |
| Playground (`Canvas`) | `56` / `84` / `96` / `90` | `2,249 ms` / `4,511 ms` / `2,249 ms` | *N/A (`NO_LCP`)* | `6,497 ms` / — / `6,497 ms` | `905 ms` / `3,148 ms` |
| M3 Gallery (`DOM`) | **`72`** / `70` / `96` / `90` | `340 ms` / `1,866 ms` / `1,763 ms` | **`42`** | `1,202 ms` / `9,895 ms` / `5,884 ms` | `852 ms` / `3,269 ms` |
| M3 Gallery (`Canvas`) | *N/A (`NO_LCP`)* / `60` / `96` / `90` | `891 ms` / — / `3,178 ms` | *N/A (`NO_LCP`)* | `2,388 ms` / — / `11,294 ms` | `1,137 ms` / `4,472 ms` |
| Now in CMP (`DOM`) | **`82` / `87` / `96` / `91`** | `284 ms` / `2,020 ms` / `1,521 ms` | **`42`** | `1,111 ms` / `11,208 ms` / `5,523 ms` | `6,645 ms` / `24,932 ms` |
| Now in CMP (`Canvas`) | *N/A (`NO_LCP`)* / `76` / `96` / `90` | `459 ms` / — / `2,774 ms` | *N/A (`NO_LCP`)* | `1,931 ms` / — / `11,629 ms` | `7,016 ms` / `26,047 ms` |

### Interactive INP (`startTimespan`, `4x` DevTools CPU Throttling)

Measured at a `412×823` mobile viewport by clicking identical `(x, y)` UI targets across DOM and Canvas builds under Lighthouse `startTimespan` with real DevTools throttling (`throttlingMethod: "devtools"`, `cpuSlowdownMultiplier: 4`):

| Application | Measured Interaction | `Engine.DOM` INP | `Engine.CANVAS` INP | Delta |
| :--- | :--- | :--- | :--- | :--- |
| Luta Starter | `Theme` button toggle | **`481.6 ms`** | `791.5 ms` | **`-39.2%`** |
| Playground (6-Card) | `+1` counter click | **`326.0 ms`** | `776.5 ms` | **`-58.0%`** |
| Material 3 Gallery | `Color` bottom nav tab click | **`772.6 ms`** | `2,029.5 ms` | **`-61.9%`** |
| Now in Android CMP | `Interests` nav tab click | **`552.9 ms`** | `1,230.2 ms` | **`-55.1%`** |

### Notes on Measured Web Vitals Behavior

- **`NO_LCP` on `<canvas>` apps (and the Playground `<input type="date">` quirk):** Under the W3C Paint Timing specification, `<canvas>` elements are not eligible Largest Contentful Paint (`LCP`) candidates. Four of five Canvas apps recorded `NO_LCP` (`Perf: N/A`) on both Desktop and Mobile. On *Playground (`Canvas`)* Desktop, Lighthouse recorded `LCP = 4,511 ms` (`Perf: 56`) solely from the native light-DOM `<input type="date">` embedded via `HtmlElementView` (`06/12/2026`); the rest of the `<canvas>` UI remained ineligible for LCP.
- **Simulated vs. observed Mobile FCP (`Luta Starter`):** The table above reports Lighthouse Lantern's simulated `Slow 4G` metrics. On *Luta Starter*, Vite's ES module entry uses top-level `await` for `.wasm` fetching, which Lantern includes inside the simulated FCP critical path (`4,315 ms` DOM vs. `1,869 ms` Canvas), whereas Webpack Canvas fetches `.wasm` asynchronously outside that simulated gate. In the actual headless Chrome trace recorded during the same runs, observed `FCP` was faster on `Engine.DOM` for all 10 Desktop and Mobile audits (for example, `247 ms` DOM vs. `826 ms` Canvas on *Luta Starter* Mobile; `266 ms` vs. `786 ms` observed Speed Index).
- **CLS & TBT:** *Starter*, *Luta Starter*, and *Playground* measured **`0` Cumulative Layout Shift (`CLS`)** on both Desktop and Mobile. *Material 3 Gallery* DOM measured `0.0631` Desktop / `0` Mobile; *Now in Android CMP* DOM measured `0.0036` Desktop / `0.0095` Mobile. Desktop `TBT` was `0 ms` (*Starter* & *Luta Starter* DOM), `18 ms` (*Playground* DOM vs. `240 ms` Canvas), `363 ms` (*M3 Gallery* DOM), and `206 ms` (*Now in CMP* DOM). Mobile `TBT` was `59 ms` (*Starter* DOM), `137 ms` (*Luta Starter* DOM), `357 ms` (*Playground* DOM), `1,891 ms` (*M3 Gallery* DOM), and `2,575 ms` (*Now in CMP* DOM).
- **Accessibility scores:** `Engine.DOM` scored higher on *Starter* (`100` vs `94`), *Luta Starter* (`100` vs `94`), *Playground* (`88` vs `84`), *Material 3 Gallery* (`70` vs `60`), and *Now in Android CMP* (`87` vs `76`). Real HTML projection exposes upstream sample contrast/label warnings directly inside *Material 3 Gallery* rather than hiding them inside an opaque `<canvas>`.
- **INP throttling note:** Section 2 uses active DevTools `cpuSlowdownMultiplier: 4` throttling inside `startTimespan` (`4×` slower CPU execution during the live click and next painted frame), so absolute millisecond values are higher than the `0.0.2` runs in Section 6 while showing consistent `-39.2%` to `-61.9%` DOM improvements across all four interactive apps.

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

## 3. Detailed Artifact Breakdown: `samples/playground` (`0.1.0`, Webpack vs. Vite)

Built from the exact same `commonMain` source (`CMP 1.13.0`, `Kotlin 2.4.20`, `Optimization.Safe`) using `-Pluta.engine=CANVAS` vs. `Engine.DOM`:

| Artifact | `Engine.CANVAS` (`wasmJsBrowserDistribution`) | `Engine.DOM` (`wasmJsBrowserDistribution`) | `Engine.DOM` (`wasmJsViteDistribution`) |
| :--- | :--- | :--- | :--- |
| `skiko.wasm` | `7,241.1 KiB` (`2,996.3 KiB` gz) | **0 B (excluded)** | **0 B (excluded)** |
| App `.wasm` | `2,487.1 KiB` (`837.2 KiB` gz) | `1,823.3 KiB` (`619.8 KiB` gz) | `1,823.3 KiB` (`619.8 KiB` gz) |
| App `.js` *(incl. `skiko.mjs` in Canvas)* | `713.7 KiB` (`105.4 KiB` gz) | `31.2 KiB` (`7.8 KiB` gz) | `32.9 KiB` (`8.5 KiB` gz) |
| Source maps (`.js.map`) | `1,162.8 KiB` *(not fetched on load)* | `74.7 KiB` *(not fetched on load)* | **None (`0 B`)** |
| **Total shipped `.wasm` + `.js`** | **`10,442.0 KiB` (`3,938.9 KiB` gz)** | **`1,854.5 KiB` (`627.6 KiB` gz)** | **`1,856.2 KiB` (`628.3 KiB` gz)** |

---

## 4. Bundler Comparison: `wasmJsBrowserDistribution` vs. `wasmJsViteDistribution` (`0.1.0`)

Because `Binaryen` (`compileProductionExecutableKotlinWasmJsOptimize`) optimizes `.wasm` binaries before JS bundling runs, emitted `.wasm` size is byte-for-byte identical under Webpack and Vite:

| Application (`Engine.DOM`) | `.wasm` Raw / Gzip *(identical)* | Bundler Notes (`wasmJsViteDistribution` vs. `Canvas` Webpack) |
| :--- | :--- | :--- |
| Starter *(Kotlin `2.4.20`)* | `954.2 KiB` / `335.5 KiB` | Vite `28.9 KiB` JS (`7.9 KiB` gz, no `.js.map`) vs. Canvas Webpack `9.36 MiB` (`3.58 MiB` gz) |
| Luta Starter *(Wizard M3, Kotlin `2.5.0`)* | `1,618.4 KiB` / `576.4 KiB` | Vite `221.6 KiB` JS (`47.4 KiB` gz, no `.js.map`) vs. Canvas Webpack `10.08 MiB` (`3.81 MiB` gz) |
| Playground *(6-Card, Kotlin `2.4.20`)* | `1,823.3 KiB` / `619.8 KiB` | Vite `32.9 KiB` JS (`8.5 KiB` gz, `177 ms` bundle, no `.js.map`) vs. Canvas Webpack `10.20 MiB` (`3.85 MiB` gz) |
| Material 3 Gallery *(Kotlin `2.5.0`)* | `4,888.5 KiB` / `1,482.7 KiB` | Vite `227.5 KiB` JS (`48.6 KiB` gz, no `.js.map`) vs. Canvas Webpack `13.32 MiB` (`4.68 MiB` gz) |
| Now in Android CMP *(excl. SQLite, Kotlin `2.5.0`)* | `5,767.4 KiB` / `1,778.7 KiB` | Vite `236.0 KiB` app JS (`50.2 KiB` gz) + SQLite Wasm/JS (`1,448.1 KiB` / `557.7 KiB` gz) |

---

## 5. Dev Server & Edit-to-Browser Loop (`luta-starter`, `0.0.2` baseline)

Measured on [`luta-starter`](https://github.com/aryapreetam/luta-starter) (multiplatform template with Android, iOS, JVM, Material 3, custom font, and Compose Resources) for a 1-line text edit in `App.kt` on the same machine:

| Workflow | Target & Bundler | Warm Edit -> Update | Runtime Behavior |
| :--- | :--- | :--- | :--- |
| `./gradlew :composeApp:hotRunJs` *(Luta Web HMR)* | Kotlin/JS + Vite 8 *(Browser DOM)* | **`5.66 s`** median (`4.88–6.89 s`; `1.82 s` on minimal `samples/starter`) | **`0` full reloads** (in-place swap preserves plain `remember` + `rememberSaveable`, automatic `SaveableStateRegistry` fallback on structural edits) |
| `./gradlew :composeApp:hotRunJvm --auto` *(Compose Hot Reload `1.0.0`)* | Kotlin/JVM on JBR 21 *(Desktop window only)* | `2.65 s` median (`2.52–4.61 s` uncached) | Desktop JVM bytecode swap (does not run in a browser or test DOM/CSS/JS interop) |
| `./gradlew :composeApp:wasmJsViteRun` *(Static Wasm serve)* | Kotlin/Wasm + Vite 8 *(Browser DOM)* | Vite ready in **`423 ms`** (`1.44 s` browser render) | Static dev serve (no watcher; pair with manual rebuild) |
| DOM Wasm dev recompile (`compileDevelopmentExecutableKotlinWasmJs`) | Kotlin/Wasm (`Engine.DOM`) | `22.29 s` (`-35.3%` vs. Canvas) | Full page reload (no Skiko linkage) |
| Canvas Wasm dev rebuild (`wasmJsBrowserDevelopmentWebpack -Pluta.engine=CANVAS`) | Kotlin/Wasm + Webpack 5 *(Browser Canvas)* | `34.46 s` | Full page reload (resets all state) |

---

## 6. Historical `0.0.2` & `0.0.3` Baselines (`CMP 1.10.1`, `Kotlin 2.3.21`)

Preserved for comparison with earlier Compose Multiplatform `1.10.1` releases (including *Parikshan Showcase*):

| Application (`0.0.2`) | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Payload Reduction & Highlights | Live Links |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Starter *(Hello World floor)* | `8.24 MiB` -> **`0 B`** | `9.86 MiB` (`3.61 MiB` gz) | **`937.7 KiB`** (`313.9 KiB` gz) | **`-91.5%`** gz · Desktop `100/100/96/90` · FCP `261 ms` vs `1,043 ms` | — |
| [Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)* | `8.24 MiB` -> **`0 B`** | `10.59 MiB` (`3.81 MiB` gz) | **`1.74 MiB`** (`554.2 KiB` gz) | **`-85.8%`** gz · Desktop `99/100/100/90` · INP `17.5 ms` (`-80.6%`) | — |
| Playground *(6-Card Foundation)* | `8.24 MiB` -> **`0 B`** | `10.87 MiB` (`3.90 MiB` gz) | **`1.84 MiB`** (`591.5 KiB` gz) | **`-85.2%`** gz · Desktop `97/89/96/90` · FCP `958 ms` vs `2,306 ms` | — |
| [Parikshan Showcase](https://github.com/aryapreetam/parikshan) | `8.24 MiB` -> **`0 B`** | `13.64 MiB` (`4.60 MiB` gz) | **`4.77 MiB`** (`1.34 MiB` gz) | **`-71.0%`** gz · Mobile INP `63.0 ms` (`-68.0%`) | [DOM](https://aryapreetam.github.io/parikshan/demo-dom/) · [Canvas](https://aryapreetam.github.io/parikshan/demo/) |
| [Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery) | `8.24 MiB` -> **`0 B`** | `14.17 MiB` (`4.67 MiB` gz) | **`5.26 MiB`** (`1.44 MiB` gz) | **`-69.2%`** gz · Desktop FCP `338 ms` (`-59.7%`) | — |
| [Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)* | `8.24 MiB` -> **`0 B`** | `16.43 MiB` (`5.52 MiB` gz) | **`7.57 MiB`** (`2.27 MiB` gz) | **`-58.8%`** gz · Mobile INP `210.2 ms` (`-72.7%`) | — |

In `0.0.3` (defaulting Binaryen to `Optimization.Safe`), Vite DOM shipped totals measured `982.2 KiB` raw / **`328.6 KiB` gz** on *Starter* and `1.93 MiB` raw / **`620.1 KiB` gz** on *Playground*.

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
