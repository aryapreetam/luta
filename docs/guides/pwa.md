# Mobile Web & PWA Guide

This guide covers viewport configuration, safe-area insets, mobile IME behavior, splash screens, and offline Service Worker caching for Luta (`Engine.DOM`) applications.

## 1. Viewport & Safe-Area Insets

When `ComposeViewport` mounts directly on `document.body`, Luta configures the root viewport with `position: fixed; inset: 0; overscroll-behavior: none; touch-action: none;` and clamps layout dimensions against live `window.innerHeight` so bottom navigation bars track mobile browser toolbars and keyboard transitions without clipping below the visible screen.

For edge-to-edge rendering around notches, status bars, and home indicators (including iOS "Add to Home Screen" standalone mode), add `viewport-fit=cover` to `index.html`:

```html
<meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover">
```

Safe-area inset behavior in `0.1.1`:

- **Automatic safe-area tracking:** When mounted on `document.body`, Luta automatically enables `env(safe-area-inset-*)` tracking (`WindowInsets.safeDrawing`, `safeContent`, `safeGestures`) whenever `viewport-fit=cover` is present or the app runs in standalone/fullscreen/minimal-ui PWA display mode. Safe-area insets propagate into `Dialog` and `Popup` overlays (honoring `usePlatformInsets` and `useSoftwareKeyboardInset`).
- **Explicit configuration:** Pass `enableBrowserWindowInsets = true` in `ComposeViewport(configure = { enableBrowserWindowInsets = true })` when your Compose UI handles software keyboard padding explicitly via `Modifier.imePadding()` (this opts into `navigator.virtualKeyboard.overlaysContent = true` where supported). Without `enableBrowserWindowInsets = true`, Luta leaves browser keyboard viewport resizing active so screens without `imePadding()` stay scrollable above the on-screen keyboard.
- **Disabling insets explicitly:** Set `enableBrowserWindowInsets = false` in `configure { ... }` to opt out of automatic safe-area inset tracking.

## 2. Splash Screen Handoff (`data-luta-splash`)

Wasm initialization takes a short period before the first Compose frame commits. To display static HTML content during Wasm download and instantiation without a blank screen, add `data-luta-splash="true"` to a splash element in `index.html`:

```html
<div data-luta-splash="true" style="position:fixed;inset:0;display:grid;place-items:center;background:#F8FAFC;">
  Loading...
</div>
```

Luta removes `[data-luta-splash]` elements automatically after the first committed Compose layout pass.

## 3. Preserving PWA & Service Worker Scripts in `index.html`

Both `wasmJsBrowserDistribution` (webpack) and `wasmJsViteDistribution` (Vite) preserve non-bundle `<script>` tags in `index.html` (such as `coi-serviceworker.js` or custom Service Worker registration scripts). Only the Kotlin app bundle `<script>` tag is rewritten to the hashed production entry module.

## 4. Offline Service Worker Caching & `luta-manifest.json`

A Kotlin/Wasm distribution consists of a hashed `.wasm` module paired with matching `.mjs`/`.js` glue modules (`*.import-object.mjs`, entry `.js`). Caching an older `.wasm` alongside a newer `.js` entry (or vice versa) causes Wasm instantiation link errors.

Follow these rules when precaching a Luta PWA:

1. **Precache atomically per release version:** Put `index.html`, the entry `.js`/`.mjs`, and all `.wasm` chunks in a single versioned cache (or Workbox precache manifest) so every update swaps the HTML, JS glue, and Wasm binary together.
2. **Generate a deterministic file inventory with `luta-manifest.json`:** Enable `luta { emitAssetManifest.set(true) }` (or pass `-Pluta.emitAssetManifest=true`) with `wasmJsViteDistribution` to emit `luta-manifest.json` containing every hashed asset's path, byte size, SHA-256 hash, and `sha384-...` Subresource Integrity token. Feed those entries into Workbox `injectManifest` or your Service Worker precache list.
3. **Preserve `Content-Type: application/wasm`:** Your host and Service Worker cache responses must serve `.wasm` files with `Content-Type: application/wasm` so `WebAssembly.instantiateStreaming` succeeds offline.
4. **Add a Web App Manifest:** Link a `manifest.webmanifest` (`display: "standalone"`, `start_url`, `icons`, `theme_color`, `background_color`) in `<head>`.

Minimal Service Worker precache pattern:

```js
const CACHE = 'app-v1';
const ASSETS = [
  '/',
  '/index.html',
  '/app.js',
  // Include the exact hashed .wasm file(s) from your build or luta-manifest.json
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE).then((cache) => cache.addAll(ASSETS)).then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  event.respondWith(caches.match(event.request).then((hit) => hit || fetch(event.request)));
});
```

## 5. COOP / COEP & Cross-Origin Image Caveats

Standard single-threaded Luta Wasm distributions do **not** require `SharedArrayBuffer`, so you do not need `Cross-Origin-Opener-Policy: same-origin` or `Cross-Origin-Embedder-Policy: require-corp` headers.

If you enable COOP/COEP headers for third-party WebAssembly threads or `coi-serviceworker`, note that `Cross-Origin-Embedder-Policy: require-corp` blocks cross-origin images (such as external CDN URLs loaded via Coil 3) unless those remote servers send `Cross-Origin-Resource-Policy: cross-origin` or CORS headers. Omit COEP when loading arbitrary third-party images without CORP headers.

## 6. Mobile Input, IME & iOS Standalone Caveats

- **Touch, multi-touch & hybrid input:** Touch scrolling (`LazyColumn`, `LazyRow`, `LazyVerticalStaggeredGrid`, `LazyHorizontalGrid`), multi-touch gestures (`detectTransformGestures`), mouse hover, right-click (`PointerButtons.isSecondaryPressed`), and keyboard `Tab` traversal operate simultaneously on touch-only and hybrid (touchscreen laptop / tablet + trackpad) devices.
- **iOS Safari `< 16px` input zoom guard:** Focused `BasicTextField` / Material 3 `TextField` controls with font sizes below `16px` automatically render the native `<input>` / `<textarea>` at `16px` with an inverse CSS `scale()` on iOS touch browsers to prevent permanent viewport auto-zoom.
- **Embedded vs. full-viewport `ComposeViewport`:** When mounted inside an existing scrollable HTML page element rather than `document.body`, Luta sets `touch-action: pan-y pinch-zoom` and hands off overscroll to the host page via `RootScrollObserver`.
- **iOS standalone cold kills:** iOS aggressively terminates backgrounded standalone PWA WebContent processes. `LocalLifecycleOwner` emits `CREATED` on `visibilitychange` / `pagehide` and `RESUMED` on `pageshow` / return to foreground, allowing apps to persist critical navigation or form state to `localStorage` / `sessionStorage`. Built-in opt-in `SaveableStateRegistry` `sessionStorage` persistence is planned post-`0.1.1`.
