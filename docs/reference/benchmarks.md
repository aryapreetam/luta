# Benchmarks

All numbers below were measured directly on this repository against Compose Multiplatform `1.10.1` and Kotlin `2.3.21`.

## 1. Starter Bundle Size (`samples/starter`)

`samples/starter` renders `BasicText("Hello from Luta!")` inside a centered `Box(Modifier.fillMaxSize())`.

| Artifact | Luta (`Engine.DOM`, `wasmJs`) | CMP `1.10.1` Skiko Runtime Alone (`Engine.CANVAS`) |
| :--- | :--- | :--- |
| `skiko.wasm` | **0 KB (excluded)** | 8,440 KiB (3,208 KiB gzipped) |
| `skiko.mjs` | **0 KB (excluded)** | 618 KiB (68 KiB gzipped) |
| App `.wasm` | 861 KiB (288 KiB gzipped) | *(plus compiled app `.wasm`)* |
| App `.js` | 16.6 KiB (5.0 KiB gzipped) | *(plus compiled app `.js`)* |
| **Total shipped `.wasm` + `.js`** | **878 KiB (293 KiB gzipped)** | **9,058 KiB+ (3,276 KiB+ gzipped)** |

### Interactive Consumer Smoke App (`BasicText` + `clickable` + `rememberSaveable`)

Measured on an isolated standalone consumer project resolving `io.github.aryapreetam.luta:0.0.1` from live Maven Central (`wasmJsBrowserDistribution`):

| Artifact | Raw Size | Gzipped Size |
| :--- | :--- | :--- |
| `skiko.wasm` / `skiko.mjs` | **0 KB** | **0 KB** |
| App `.wasm` | 935 KiB (957,792 B) | 312 KiB (319,479 B) |
| App `.js` | 16.6 KiB (16,988 B) | 5.0 KiB (5,090 B) |

---

## 2. Lighthouse Audit (`samples/starter`, `Engine.DOM`)

Measured in headless Chromium against the production distribution of `samples/starter`:

| Category / Metric | Measured Result |
| :--- | :--- |
| Performance | `98` |
| Accessibility | `98` |
| Best Practices | `96` |
| SEO | `90` |
| First Contentful Paint (FCP) | `299 ms` (`0.3s`) |
| Total Blocking Time (TBT) | `20 ms` |
| Cumulative Layout Shift (CLS) | `0` |

---

## 3. Reproducing Locally

```bash
# Build production Wasm distribution for starter
./gradlew :samples:starter:wasmJsBrowserDistribution

# Verify 0 KB skiko.wasm
find samples/starter/build/dist -name "skiko.wasm"

# Measure raw and gzipped sizes
for f in samples/starter/build/dist/wasmJs/productionExecutable/*.{wasm,js}; do
  echo "$(basename "$f"): raw=$(wc -c < "$f")B gzip=$(gzip -c "$f" | wc -c)B"
done
```
