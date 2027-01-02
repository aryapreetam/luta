#!/usr/bin/env node
/**
 * Lean Multi-Origin Interactive Split-Screen Viewer (DOM vs. Canvas).
 *
 * Serves:
 *   :8080 (default) — Split-screen host shell (viewport presets, Sync, Touch-Drag, Ghost Cursor, Clear Storage)
 *   :8081           — Engine.DOM build (isolated origin: own localStorage / IndexedDB / Service Workers)
 *   :8082           — Engine.CANVAS build (isolated origin)
 *
 * Usage:
 *   node scripts/compare-engines-live.mjs --app now-in-cmp [--no-build] [--port 8080] [--query "?scene=torture"]
 */
import http from 'node:http';
import path from 'node:path';
import {
  DEFAULT_WORKSPACE_DIR,
  buildOrLoadDualEngine,
  readRepoLibVersion,
  resolveAppSpec,
  startStaticServer,
} from './lib/dual-engine-builder.mjs';

function parseArgs(argv) {
  const opts = {
    app: 'now-in-cmp',
    port: 8080,
    noBuild: false,
    coreVersion: '',
    workspaceDir: DEFAULT_WORKSPACE_DIR,
    projectDir: '',
    modulePath: '',
    query: '',
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--no-build') opts.noBuild = true;
    else if (arg === '--app') opts.app = argv[++i] || opts.app;
    else if (arg === '--port') opts.port = Number(argv[++i]) || 8080;
    else if (arg === '--core-version') opts.coreVersion = argv[++i] || '';
    else if (arg === '--workspace-dir') opts.workspaceDir = path.resolve(argv[++i] || '');
    else if (arg === '--project-dir') opts.projectDir = path.resolve(argv[++i] || '');
    else if (arg === '--module') opts.modulePath = argv[++i] || '';
    else if (arg === '--query') {
      opts.query = argv[++i] || '';
      if (opts.query && !opts.query.startsWith('?')) opts.query = `?${opts.query}`;
    } else if (arg === '-h' || arg === '--help') {
      console.log(
        `Usage: node scripts/compare-engines-live.mjs --app <name> [--no-build] [--port 8080] [--core-version <ver>] [--query "?scene=torture"]`
      );
      process.exit(0);
    } else {
      throw new Error(`Unknown option: ${arg}`);
    }
  }
  return opts;
}

function createMirrorBridgeHtml(role) {
  return `<script data-luta-mirror-bridge="true">
(function() {
  const ROLE = ${JSON.stringify(role)};
  const synthetic = new WeakSet();
  let syncEnabled = true;
  let touchDragMode = false;
  let pointerDown = false;

  const ghost = document.createElement('div');
  ghost.style.cssText = 'position:fixed;z-index:2147483647;width:16px;height:16px;margin:-8px 0 0 -8px;border:2px solid #f43f5e;border-radius:50%;pointer-events:none;display:none;box-shadow:0 0 0 1px rgba(255,255,255,0.8);';
  const crossH = document.createElement('div');
  crossH.style.cssText = 'position:absolute;left:-6px;top:5px;width:24px;height:2px;background:#f43f5e;';
  const crossV = document.createElement('div');
  crossV.style.cssText = 'position:absolute;left:5px;top:-6px;width:2px;height:24px;background:#f43f5e;';
  ghost.appendChild(crossH);
  ghost.appendChild(crossV);
  document.documentElement.appendChild(ghost);

  function showGhost(x, y) {
    ghost.style.display = 'block';
    ghost.style.left = x + 'px';
    ghost.style.top = y + 'px';
  }

  function post(payload) {
    if (!syncEnabled || !window.parent || window.parent === window) return;
    window.parent.postMessage({ __lutaMirror: true, from: ROLE, ...payload }, '*');
  }

  function findDeepCanvas(root) {
    if (!root) return null;
    const direct = root.querySelector('canvas');
    if (direct) return direct;
    for (const el of root.querySelectorAll('*')) {
      if (el.shadowRoot) {
        const hit = findDeepCanvas(el.shadowRoot);
        if (hit) return hit;
      }
    }
    return null;
  }

  function resolveTarget(x, y) {
    if (ROLE === 'canvas') {
      return findDeepCanvas(document) || document.body;
    }
    return document.elementFromPoint(x, y) || document.querySelector('[data-luta-viewport="true"]') || document.body;
  }

  for (const type of ['pointerdown', 'pointermove', 'pointerup', 'pointercancel']) {
    window.addEventListener(type, (e) => {
      if (synthetic.has(e)) return;
      if (type === 'pointerdown') pointerDown = true;
      if (type === 'pointerup' || type === 'pointercancel') pointerDown = false;
      const pType = touchDragMode && e.pointerType === 'mouse' ? 'touch' : e.pointerType;
      post({
        kind: 'pointer', type, x: e.clientX, y: e.clientY,
        pointerId: e.pointerId || 1, pointerType: pType,
        button: e.button, buttons: e.buttons, pressure: e.pressure,
        ctrlKey: e.ctrlKey, shiftKey: e.shiftKey, altKey: e.altKey, metaKey: e.metaKey,
      });
      if (touchDragMode && e.pointerType === 'mouse' && (type === 'pointerdown' || (type === 'pointermove' && pointerDown) || type === 'pointerup')) {
        e.stopImmediatePropagation();
        const tEv = new PointerEvent(type, {
          bubbles: true, cancelable: true, composed: true,
          clientX: e.clientX, clientY: e.clientY, pointerId: 99, pointerType: 'touch',
          button: 0, buttons: type === 'pointerup' ? 0 : 1, pressure: type === 'pointerup' ? 0 : 0.5,
        });
        synthetic.add(tEv);
        resolveTarget(e.clientX, e.clientY).dispatchEvent(tEv);
      }
    }, true);
  }

  window.addEventListener('wheel', (e) => {
    if (synthetic.has(e)) return;
    post({ kind: 'wheel', x: e.clientX, y: e.clientY, deltaX: e.deltaX, deltaY: e.deltaY, deltaMode: e.deltaMode, shiftKey: e.shiftKey, ctrlKey: e.ctrlKey });
  }, true);

  for (const type of ['keydown', 'keyup']) {
    window.addEventListener(type, (e) => {
      if (synthetic.has(e)) return;
      post({ kind: 'key', type, key: e.key, code: e.code, keyCode: e.keyCode, ctrlKey: e.ctrlKey, shiftKey: e.shiftKey, altKey: e.altKey, metaKey: e.metaKey });
    }, true);
  }

  window.addEventListener('input', (e) => {
    if (synthetic.has(e)) return;
    const t = e.target;
    if (t && ('value' in t)) {
      post({ kind: 'input', value: String(t.value || ''), data: e.data || '' });
    }
  }, true);

  window.addEventListener('message', async (ev) => {
    const msg = ev.data;
    if (!msg || !msg.__lutaMirror) return;
    if (msg.kind === 'config') {
      syncEnabled = Boolean(msg.syncEnabled);
      touchDragMode = Boolean(msg.touchDragMode);
      if (!syncEnabled) ghost.style.display = 'none';
      return;
    }
    if (msg.kind === 'clear-storage') {
      try { localStorage.clear(); } catch (_) {}
      try { sessionStorage.clear(); } catch (_) {}
      try {
        if (indexedDB && typeof indexedDB.databases === 'function') {
          const dbs = await indexedDB.databases();
          await Promise.all(dbs.map((d) => d.name ? new Promise((res) => { const r = indexedDB.deleteDatabase(d.name); r.onsuccess = r.onerror = r.onblocked = () => res(); }) : Promise.resolve()));
        }
      } catch (_) {}
      try {
        if (typeof caches !== 'undefined') {
          const keys = await caches.keys();
          await Promise.all(keys.map((k) => caches.delete(k)));
        }
      } catch (_) {}
      location.reload();
      return;
    }
    if (msg.from === ROLE || !syncEnabled) return;

    if (msg.kind === 'pointer') {
      showGhost(msg.x, msg.y);
      const target = resolveTarget(msg.x, msg.y);
      if (ROLE === 'canvas' && !document.hasFocus()) {
        window.dispatchEvent(new FocusEvent('focus'));
      }
      const pEv = new PointerEvent(msg.type, {
        bubbles: true, cancelable: true, composed: true,
        clientX: msg.x, clientY: msg.y, pointerId: msg.pointerId, pointerType: msg.pointerType,
        button: msg.button, buttons: msg.buttons, pressure: msg.pressure,
        ctrlKey: msg.ctrlKey, shiftKey: msg.shiftKey, altKey: msg.altKey, metaKey: msg.metaKey,
      });
      synthetic.add(pEv);
      target.dispatchEvent(pEv);
    } else if (msg.kind === 'wheel') {
      showGhost(msg.x, msg.y);
      const target = resolveTarget(msg.x, msg.y);
      const wEv = new WheelEvent('wheel', {
        bubbles: true, cancelable: true, composed: true,
        clientX: msg.x, clientY: msg.y, deltaX: msg.deltaX, deltaY: msg.deltaY, deltaMode: msg.deltaMode,
        shiftKey: msg.shiftKey, ctrlKey: msg.ctrlKey,
      });
      synthetic.add(wEv);
      target.dispatchEvent(wEv);
    } else if (msg.kind === 'key') {
      const target = document.activeElement || resolveTarget(10, 10);
      const kEv = new KeyboardEvent(msg.type, {
        bubbles: true, cancelable: true, composed: true,
        key: msg.key, code: msg.code, keyCode: msg.keyCode,
        ctrlKey: msg.ctrlKey, shiftKey: msg.shiftKey, altKey: msg.altKey, metaKey: msg.metaKey,
      });
      synthetic.add(kEv);
      target.dispatchEvent(kEv);
    } else if (msg.kind === 'input') {
      const el = document.activeElement;
      if (el && ('value' in el) && el.value !== msg.value) {
        el.value = msg.value;
        const iEv = new InputEvent('input', { bubbles: true, cancelable: true, data: msg.data });
        synthetic.add(iEv);
        el.dispatchEvent(iEv);
      }
    }
  });
})();
</script>`;
}

function renderShellHtml(spec, manifest, domUrl, canvasUrl) {
  const domKb = (manifest.dom.gzipBytes / 1024).toFixed(1);
  const canvasMb = (manifest.canvas.gzipBytes / (1024 * 1024)).toFixed(2);
  const pct =
    manifest.canvas.gzipBytes > 0
      ? (((manifest.canvas.gzipBytes - manifest.dom.gzipBytes) / manifest.canvas.gzipBytes) * 100).toFixed(1)
      : '0';

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Luta Live Split-Screen — ${spec.name}</title>
<style>
  :root { color-scheme: dark; }
  * { box-sizing: border-box; }
  body { margin: 0; background: #0b1120; color: #e5e7eb; font: 13px/1.4 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; display: flex; flex-direction: column; height: 100vh; overflow: hidden; }
  header { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 10px 14px; background: #111827; border-bottom: 1px solid #1f2937; }
  header strong { font-size: 14px; margin-right: 6px; }
  button, select { background: #1f2937; color: #e5e7eb; border: 1px solid #374151; border-radius: 6px; padding: 5px 10px; font: inherit; cursor: pointer; }
  button.active { background: #4f46e5; border-color: #6366f1; }
  .pill { margin-left: auto; background: rgba(16,185,129,0.14); color: #34d399; border: 1px solid rgba(16,185,129,0.35); border-radius: 999px; padding: 3px 10px; font-size: 12px; }
  main { flex: 1; display: flex; align-items: center; justify-content: center; gap: 20px; padding: 14px; overflow: auto; }
  .pane { display: flex; flex-direction: column; align-items: center; gap: 6px; }
  .pane-label { font-size: 12px; color: #9ca3af; }
  iframe { border: 2px solid #334155; border-radius: 10px; background: #ffffff; }
</style>
</head>
<body>
  <header>
    <strong>Luta Live Split-Screen (${spec.name})</strong>
    <select id="preset">
      <option value="412x915">Mobile 412×915</option>
      <option value="390x844" selected>iPhone 390×844</option>
      <option value="1280x800">Desktop 1280×800</option>
    </select>
    <button id="syncBtn" class="active">Sync: ON</button>
    <button id="touchBtn">Touch-Drag: OFF</button>
    <button id="clearBtn">Clear Storage &amp; Reload Both</button>
    <span class="pill">DOM ${domKb} KiB gz (0 B Skiko) vs CANVAS ${canvasMb} MB gz (-${pct}%)</span>
  </header>
  <main>
    <div class="pane">
      <div class="pane-label">Engine.DOM — ${domUrl}</div>
      <iframe id="domFrame" src="${domUrl}" width="390" height="844" allow="cross-origin-isolated"></iframe>
    </div>
    <div class="pane">
      <div class="pane-label">Engine.CANVAS (Skia) — ${canvasUrl}</div>
      <iframe id="canvasFrame" src="${canvasUrl}" width="390" height="844" allow="cross-origin-isolated"></iframe>
    </div>
  </main>
<script>
  const domFrame = document.getElementById('domFrame');
  const canvasFrame = document.getElementById('canvasFrame');
  const presetSel = document.getElementById('preset');
  const syncBtn = document.getElementById('syncBtn');
  const touchBtn = document.getElementById('touchBtn');
  const clearBtn = document.getElementById('clearBtn');

  let syncEnabled = true;
  let touchDragMode = false;

  function broadcastConfig() {
    const msg = { __lutaMirror: true, kind: 'config', syncEnabled, touchDragMode };
    domFrame.contentWindow?.postMessage(msg, '*');
    canvasFrame.contentWindow?.postMessage(msg, '*');
  }

  function applyPreset() {
    const [w, h] = presetSel.value.split('x').map(Number);
    for (const f of [domFrame, canvasFrame]) {
      f.width = String(w);
      f.height = String(h);
    }
  }

  presetSel.addEventListener('change', applyPreset);
  syncBtn.addEventListener('click', () => {
    syncEnabled = !syncEnabled;
    syncBtn.textContent = 'Sync: ' + (syncEnabled ? 'ON' : 'OFF');
    syncBtn.classList.toggle('active', syncEnabled);
    broadcastConfig();
  });
  touchBtn.addEventListener('click', () => {
    touchDragMode = !touchDragMode;
    touchBtn.textContent = 'Touch-Drag: ' + (touchDragMode ? 'ON' : 'OFF');
    touchBtn.classList.toggle('active', touchDragMode);
    broadcastConfig();
  });
  clearBtn.addEventListener('click', () => {
    const msg = { __lutaMirror: true, kind: 'clear-storage' };
    domFrame.contentWindow?.postMessage(msg, '*');
    canvasFrame.contentWindow?.postMessage(msg, '*');
  });

  window.addEventListener('message', (ev) => {
    const msg = ev.data;
    if (!msg || !msg.__lutaMirror || !syncEnabled) return;
    if (msg.from === 'dom') canvasFrame.contentWindow?.postMessage(msg, '*');
    else if (msg.from === 'canvas') domFrame.contentWindow?.postMessage(msg, '*');
  });
  domFrame.addEventListener('load', broadcastConfig);
  canvasFrame.addEventListener('load', broadcastConfig);
</script>
</body>
</html>`;
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const spec = resolveAppSpec(opts.app, {
    workspaceDir: opts.workspaceDir,
    projectDir: opts.projectDir,
    modulePath: opts.modulePath,
  });
  const built = buildOrLoadDualEngine(spec, {
    noBuild: opts.noBuild,
    coreVersion: opts.coreVersion || (!spec.inRepo ? readRepoLibVersion() : ''),
  });

  const domServer = await startStaticServer(built.domDir, {
    port: opts.port + 1,
    injectHtml: createMirrorBridgeHtml('dom'),
    coopCoep: true,
  });
  const canvasServer = await startStaticServer(built.canvasDir, {
    port: opts.port + 2,
    injectHtml: createMirrorBridgeHtml('canvas'),
    coopCoep: true,
  });

  const domUrl = `${domServer.url}${opts.query}`;
  const canvasUrl = `${canvasServer.url}${opts.query}`;
  const shellHtml = renderShellHtml(spec, built.manifest, domUrl, canvasUrl);

  const shellServer = http.createServer((req, res) => {
    res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
    res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    res.setHeader('Cache-Control', 'no-cache');
    res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
    res.end(shellHtml);
  });

  await new Promise((resolve, reject) => {
    shellServer.on('error', reject);
    shellServer.listen(opts.port, '127.0.0.1', resolve);
  });

  console.log(`[compare-live] Shell:  http://127.0.0.1:${opts.port}/`);
  console.log(`[compare-live] DOM:    ${domUrl}`);
  console.log(`[compare-live] CANVAS: ${canvasUrl}`);
  console.log('[compare-live] Press Ctrl+C to stop.');

  const shutdown = async () => {
    await Promise.all([
      domServer.close(),
      canvasServer.close(),
      new Promise((r) => shellServer.close(() => r())),
    ]);
    process.exit(0);
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

main().catch((err) => {
  console.error('[compare-live] FAILED:', err.message || err);
  process.exit(1);
});
