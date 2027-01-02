#!/usr/bin/env node
import assert from 'node:assert/strict';
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');
const PHASE2 = process.argv.includes('--phase2');
const PROD_WASM = process.argv.includes('--prod-wasm');
const MOBILE_EXPLICIT = process.argv.includes('--mobile');
const NO_MOBILE = process.argv.includes('--no-mobile');
const RUN_MOBILE = (PHASE2 || MOBILE_EXPLICIT) && !NO_MOBILE;
const EXPECTED_COMPLIANCE_SHA256 = 'a03179b9264e45e6f04bbcfe549d116069720b885574c385a887af9be9980627';

function parseBrowsersArg(argv) {
  const allowed = new Set(['chromium', 'webkit', 'firefox']);
  let raw = null;
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--browsers' && i + 1 < argv.length) {
      raw = argv[i + 1];
      i++;
    } else if (arg.startsWith('--browsers=')) {
      raw = arg.slice('--browsers='.length);
    }
  }
  if (!raw) return ['chromium'];
  const list = raw.split(',').map((s) => s.trim().toLowerCase()).filter(Boolean);
  if (list.length === 0) {
    throw new Error('Invalid --browsers value: expected comma-separated list of chromium,webkit,firefox');
  }
  for (const name of list) {
    if (!allowed.has(name)) {
      throw new Error(`Unsupported browser "${name}" in --browsers. Allowed: chromium, webkit, firefox`);
    }
  }
  return list;
}

const BROWSERS = parseBrowsersArg(process.argv.slice(2));

const STRICT_CSP = [
  "default-src 'self'",
  "script-src 'self' 'wasm-unsafe-eval'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "object-src 'none'",
].join('; ') + ';';

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.jpeg': 'image/jpeg',
  '.webp': 'image/webp',
  '.gif': 'image/gif',
  '.woff2': 'font/woff2',
  '.woff': 'font/woff',
  '.ttf': 'font/ttf',
  '.otf': 'font/otf',
  '.json': 'application/json; charset=utf-8',
  '.map': 'application/json; charset=utf-8',
};

const EXCLUDED_RESOURCES = new Set([
  'skiko.wasm',
  'skiko.mjs',
  'skikod8.mjs',
  'js-reexport-symbols.mjs',
  'index.html',
]);

function isSkikoRuntimeUrl(url) {
  let pathname = String(url || '');
  try {
    pathname = new URL(pathname, 'http://127.0.0.1').pathname;
  } catch (_) {}
  const base = path.posix.basename(pathname).toLowerCase();
  if (
    base === 'skiko.wasm' ||
    base === 'skiko.mjs' ||
    base === 'skikod8.mjs' ||
    base === 'js-reexport-symbols.mjs'
  ) {
    return true;
  }
  if (/(?:^|[-/])ui-skiko(?:[-.]|$)/.test(base)) {
    return false;
  }
  return /skiko/.test(base) || /\/org\.jetbrains\.skiko\//i.test(pathname);
}

function loadPlaywright() {
  const home = os.homedir();
  const candidates = [
    process.env.LUTA_PLAYWRIGHT_PATH,
    path.join(REPO_ROOT, 'node_modules'),
    path.join(home, '.luta', 'tools', 'playwright-core-1.58.2', 'node_modules'),
  ].filter(Boolean);

  const toolsDir = path.join(home, '.luta', 'tools');
  if (fs.existsSync(toolsDir)) {
    for (const entry of fs.readdirSync(toolsDir, { withFileTypes: true })) {
      if (entry.isDirectory() && entry.name.startsWith('playwright-core-')) {
        candidates.push(path.join(toolsDir, entry.name, 'node_modules'));
      }
    }
  }

  const npxRoot = path.join(home, '.npm', '_npx');
  if (fs.existsSync(npxRoot)) {
    const npxDirs = [];
    for (const sub of fs.readdirSync(npxRoot, { withFileTypes: true })) {
      if (!sub.isDirectory()) continue;
      const nm = path.join(npxRoot, sub.name, 'node_modules');
      const pkgJson = ['playwright-core', 'playwright']
        .map((p) => path.join(nm, p, 'package.json'))
        .find((f) => fs.existsSync(f));
      if (!pkgJson) continue;
      const ver = JSON.parse(fs.readFileSync(pkgJson, 'utf8')).version || '';
      npxDirs.push({ nm, ver });
    }
    npxDirs.sort((a, b) => {
      const score = (v) => (v === '1.58.2' ? 0 : !v.includes('-alpha') ? 1 : 2);
      return score(a.ver) - score(b.ver);
    });
    candidates.push(...npxDirs.map((d) => d.nm));
  }

  for (const dir of candidates) {
    if (!fs.existsSync(dir)) continue;
    for (const pkg of ['playwright-core', 'playwright']) {
      const pkgRoot = path.basename(dir) === pkg ? dir : path.join(dir, pkg);
      const pkgJson = path.join(pkgRoot, 'package.json');
      if (fs.existsSync(pkgJson)) {
        return createRequire(pkgJson)(pkgRoot);
      }
    }
  }

  throw new Error(
    'Unable to locate playwright-core or playwright. Run `./gradlew :samples:starter:verifyWebParity` first or set LUTA_PLAYWRIGHT_PATH.'
  );
}

function findCachedChromiumExecutable() {
  const home = os.homedir();
  const cacheDirs = [
    path.join(home, 'Library', 'Caches', 'ms-playwright'),
    path.join(home, '.cache', 'ms-playwright'),
    process.env.LOCALAPPDATA ? path.join(process.env.LOCALAPPDATA, 'ms-playwright') : null,
  ].filter(Boolean);

  for (const cacheDir of cacheDirs) {
    if (!fs.existsSync(cacheDir)) continue;
    const entries = fs.readdirSync(cacheDir)
      .filter((name) => name.startsWith('chromium_headless_shell-') || name.startsWith('chromium-'))
      .sort((a, b) => {
        const aShell = a.startsWith('chromium_headless_shell-') ? 1 : 0;
        const bShell = b.startsWith('chromium_headless_shell-') ? 1 : 0;
        if (aShell !== bShell) return bShell - aShell;
        return (Number(b.split('-').pop()) || 0) - (Number(a.split('-').pop()) || 0);
      });
    for (const dirName of entries) {
      const base = path.join(cacheDir, dirName);
      const bins = [
        path.join(base, 'chrome-headless-shell-mac-arm64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-mac-x64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-linux', 'chrome-headless-shell'),
        path.join(base, 'chrome-linux', 'chrome'),
        path.join(base, 'chrome-mac-arm64', 'Google Chrome for Testing.app', 'Contents', 'MacOS', 'Google Chrome for Testing'),
        path.join(base, 'chrome-mac', 'Chromium.app', 'Contents', 'MacOS', 'Chromium'),
        path.join(base, 'chrome-win', 'chrome.exe'),
      ];
      const hit = bins.find((p) => fs.existsSync(p));
      if (hit) return hit;
    }
  }

  const systemBins = [
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    '/Applications/Chromium.app/Contents/MacOS/Chromium',
    '/usr/bin/google-chrome',
    '/usr/bin/chromium',
    '/usr/bin/chromium-browser',
  ];
  return systemBins.find((p) => fs.existsSync(p)) || null;
}

async function launchChromium(chromium) {
  const args = ['--no-sandbox', '--disable-dev-shm-usage'];
  if (process.env.LUTA_CHROME_EXECUTABLE && fs.existsSync(process.env.LUTA_CHROME_EXECUTABLE)) {
    return chromium.launch({ headless: true, executablePath: process.env.LUTA_CHROME_EXECUTABLE, args });
  }
  try {
    return await chromium.launch({ headless: true, args });
  } catch (err) {
    const fallback = findCachedChromiumExecutable();
    if (fallback) {
      return chromium.launch({ headless: true, executablePath: fallback, args });
    }
    throw err;
  }
}

async function launchBrowser(pw, browserName) {
  if (browserName === 'chromium') {
    return launchChromium(pw.chromium);
  }
  if (browserName === 'firefox') {
    return pw.firefox.launch({ headless: true });
  }
  if (browserName === 'webkit') {
    return pw.webkit.launch({ headless: true });
  }
  throw new Error(`Unsupported browser: ${browserName}`);
}

function resolveEntryFile(outDir, moduleSlug) {
  if (!fs.existsSync(outDir)) {
    throw new Error(
      `Compiled output directory missing: ${outDir}. Run \`./gradlew :samples:playground:verifyWebParity :tests:web-e2e:verifyWebParity\` first.`
    );
  }
  const files = fs.readdirSync(outDir).filter((name) =>
    (name.endsWith('.mjs') || name.endsWith('.js')) &&
    !name.endsWith('.import-object.mjs') &&
    !name.endsWith('.js-builtins.mjs')
  );
  const candidates = files.filter((f) => f.includes(moduleSlug));
  const pool = candidates.length > 0 ? candidates : files;
  const withMain = pool.find((f) => {
    try {
      return fs.readFileSync(path.join(outDir, f), 'utf8').includes('mainWrapper');
    } catch (_) {
      return false;
    }
  });
  const chosen = withMain || pool[0];
  if (!chosen) {
    throw new Error(`No entry .mjs/.js file found in ${outDir}`);
  }
  return chosen;
}

function safeResolve(baseDir, reqPath) {
  if (!baseDir || !fs.existsSync(baseDir)) return null;
  const base = path.resolve(baseDir);
  const rel = reqPath.replace(/^\/+/, '');
  const resolved = path.resolve(base, rel);
  if (resolved !== base && !resolved.startsWith(base + path.sep)) return null;
  return resolved;
}

function buildImportMap(nodeModulesDir) {
  if (!nodeModulesDir || !fs.existsSync(nodeModulesDir)) return {};
  const imports = {};
  const registerPkg = (pkgName, pkgDir) => {
    const pkgJsonPath = path.join(pkgDir, 'package.json');
    if (!fs.existsSync(pkgJsonPath)) return;
    try {
      const pkg = JSON.parse(fs.readFileSync(pkgJsonPath, 'utf8'));
      let entry = null;
      if (typeof pkg.module === 'string') entry = pkg.module;
      else if (typeof pkg.main === 'string') entry = pkg.main;
      else if (pkg.exports && typeof pkg.exports['.'] === 'string') entry = pkg.exports['.'];
      else if (pkg.exports && pkg.exports['.'] && typeof pkg.exports['.'].import === 'string') entry = pkg.exports['.'].import;
      else if (pkg.exports && pkg.exports['.'] && typeof pkg.exports['.'].default === 'string') entry = pkg.exports['.'].default;
      if (entry) {
        const cleanEntry = entry.replace(/^\.\//, '');
        imports[pkgName] = `/@luta_nm/${pkgName}/${cleanEntry}`;
      }
      imports[`${pkgName}/`] = `/@luta_nm/${pkgName}/`;
    } catch (_) {}
  };
  try {
    for (const entry of fs.readdirSync(nodeModulesDir, { withFileTypes: true })) {
      if (entry.name.startsWith('.')) continue;
      const entryPath = path.join(nodeModulesDir, entry.name);
      if (entry.name.startsWith('@') && (entry.isDirectory() || entry.isSymbolicLink())) {
        for (const scoped of fs.readdirSync(entryPath, { withFileTypes: true })) {
          if (scoped.name.startsWith('.')) continue;
          if (scoped.isDirectory() || scoped.isSymbolicLink()) {
            registerPkg(`${entry.name}/${scoped.name}`, path.join(entryPath, scoped.name));
          }
        }
      } else if (entry.isDirectory() || entry.isSymbolicLink()) {
        registerPkg(entry.name, entryPath);
      }
    }
  } catch (_) {}
  return imports;
}

function startStaticServer({ outputDir, entryFileName, resourcesDir, processedResourcesDir, nodeModulesDir = null, cspHeader = null }) {
  const htmlCandidates = [resourcesDir, processedResourcesDir]
    .filter(Boolean)
    .map((d) => path.join(d, 'index.html'))
    .filter((f) => fs.existsSync(f));

  const imports = !cspHeader ? buildImportMap(nodeModulesDir) : {};
  const importMapTag = Object.keys(imports).length > 0
    ? `<script type="importmap">\n${JSON.stringify({ imports }, null, 2)}\n</script>\n`
    : '';
  const entryTag = `${importMapTag}<script type="module" src="/${entryFileName}"></script>`;
  const html = htmlCandidates.length > 0
    ? fs.readFileSync(htmlCandidates[0], 'utf8').replace(/<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi, entryTag)
    : `<!DOCTYPE html><html><body><div id="root"></div>${entryTag}</body></html>`;

  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
    res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    res.setHeader('Cache-Control', 'no-cache');
    if (cspHeader) {
      res.setHeader('Content-Security-Policy', cspHeader);
    }

    if (pathname === '/' || pathname === '/index.html') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(html);
      return;
    }

    if (pathname.startsWith('/@luta_nm/') && nodeModulesDir) {
      const nmRel = pathname.slice('/@luta_nm/'.length);
      const filePath = safeResolve(nodeModulesDir, nmRel);
      if (filePath && fs.existsSync(filePath) && fs.statSync(filePath).isFile()) {
        const ext = path.extname(filePath).toLowerCase();
        res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
        fs.createReadStream(filePath).pipe(res);
        return;
      }
    }

    const baseName = path.basename(pathname);
    const roots = [
      { dir: outputDir, filter: false },
      { dir: processedResourcesDir, filter: true },
      { dir: resourcesDir, filter: true },
    ];
    for (const root of roots) {
      if (!root.dir) continue;
      if (root.filter && EXCLUDED_RESOURCES.has(baseName)) continue;
      const candidate = safeResolve(root.dir, pathname);
      if (candidate && fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
        const ext = path.extname(candidate).toLowerCase();
        res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
        fs.createReadStream(candidate).pipe(res);
        return;
      }
    }
    res.writeHead(404);
    res.end('Not found');
  });

  return new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      resolve({ server, url: `http://127.0.0.1:${server.address().port}/` });
    });
  });
}

async function openTargetPage(browser, url, contextOptions = null) {
  const context = await browser.newContext(
    contextOptions || {
      viewport: { width: 1280, height: 800 },
      deviceScaleFactor: 1.0,
    }
  );
  await context.addInitScript(() => {
    window.__lutaStrictErrors = true;
  });
  const page = await context.newPage();
  const pageErrors = [];
  const consoleWarnings = [];
  const skikoRequests = [];

  page.on('pageerror', (err) => pageErrors.push(err.message || String(err)));
  page.on('console', (msg) => {
    if (msg.type() === 'warning') {
      consoleWarnings.push(msg.text());
    }
  });
  page.on('request', (req) => {
    if (isSkikoRuntimeUrl(req.url())) skikoRequests.push(req.url());
  });

  await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
  await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
  if (pageErrors.length > 0) {
    assert.fail(`Uncaught pageerror(s) during initial load of ${url}: ${pageErrors.join(' | ')}`);
  }
  await page.evaluate(async () => {
    if (document.fonts?.ready) await document.fonts.ready;
    const root = document.querySelector('#root') || document.body;
    let last = '';
    let stable = 0;
    const deadline = performance.now() + 2500;
    while (performance.now() < deadline && stable < 8) {
      await new Promise((r) => requestAnimationFrame(r));
      const nodes = root.querySelectorAll('[data-luta-node]');
      let sig = `${nodes.length}|`;
      for (const n of nodes) {
        const r = n.getBoundingClientRect();
        sig += `${r.x.toFixed(1)},${r.y.toFixed(1)};`;
      }
      if (sig === last) stable++;
      else {
        stable = 0;
        last = sig;
      }
    }
  });

  const canvasCount = await page.locator('canvas').count();
  assert.equal(canvasCount, 0, `Expected 0 <canvas> elements, found ${canvasCount}`);
  assert.deepEqual(skikoRequests, [], `Expected 0 skiko requests, got ${skikoRequests.join(', ')}`);
  if (pageErrors.length > 0) {
    assert.fail(`Uncaught pageerror(s) during initial settle of ${url}: ${pageErrors.join(' | ')}`);
  }

  return { context, page, pageErrors, consoleWarnings };
}

async function scrollIntoViewByWheel(page, testId) {
  const loc = page.locator(`[data-testid="${testId}"]`).first();
  await loc.waitFor({ state: 'attached', timeout: 10000 });
  const viewport = page.viewportSize() || { width: 1280, height: 800 };
  let scrolled = false;
  for (let attempt = 0; attempt < 35; attempt++) {
    const box = await loc.boundingBox();
    if (box && box.y >= 16 && box.y + box.height <= viewport.height - 56) {
      break;
    }
    const deltaY = !box
      ? 300
      : box.y < 16
        ? Math.max(-500, box.y - 120)
        : Math.min(500, box.y + box.height - viewport.height + 160);
    await page.mouse.move(16, viewport.height / 2);
    await page.mouse.wheel(0, deltaY);
    scrolled = true;
    await page.waitForTimeout(60);
  }
  if (scrolled) {
    await page.evaluate(async (id) => {
      let last = '';
      let stable = 0;
      const deadline = performance.now() + 900;
      while (performance.now() < deadline && stable < 5) {
        await new Promise((r) => requestAnimationFrame(r));
        const r = document.querySelector(`[data-testid="${id}"]`)?.getBoundingClientRect();
        const sig = r ? `${r.x.toFixed(1)},${r.y.toFixed(1)}` : '';
        if (sig && sig === last) stable++;
        else {
          stable = 0;
          last = sig;
        }
      }
    }, testId);
  }
  const box = await loc.boundingBox();
  assert.ok(box && box.width > 0 && box.height > 0, `Element [data-testid="${testId}"] has empty box`);
  return box;
}

async function cdpTouchTap(cdp, x, y) {
  const rx = Math.round(x);
  const ry = Math.round(y);
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchStart',
    touchPoints: [{ x: rx, y: ry, radiusX: 6, radiusY: 6, force: 1, id: 1 }],
  });
  await new Promise((r) => setTimeout(r, 35));
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchEnd',
    touchPoints: [],
  });
}

async function cdpTouchDrag(cdp, x1, y1, x2, y2, steps = 10) {
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchStart',
    touchPoints: [{ x: Math.round(x1), y: Math.round(y1), radiusX: 6, radiusY: 6, force: 1, id: 1 }],
  });
  for (let i = 1; i <= steps; i++) {
    const t = i / steps;
    const cx = Math.round(x1 + (x2 - x1) * t);
    const cy = Math.round(y1 + (y2 - y1) * t);
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchMove',
      touchPoints: [{ x: cx, y: cy, radiusX: 6, radiusY: 6, force: 1, id: 1 }],
    });
    await new Promise((r) => setTimeout(r, 16));
  }
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchEnd',
    touchPoints: [],
  });
}

async function cdpTwoFingerPinch(cdp, cx, cy, startHalf = 14, endHalf = 58, steps = 8) {
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchStart',
    touchPoints: [{ x: Math.round(cx - startHalf), y: Math.round(cy), radiusX: 6, radiusY: 6, force: 1, id: 1 }],
  });
  await new Promise((r) => setTimeout(r, 16));
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchStart',
    touchPoints: [
      { x: Math.round(cx - startHalf), y: Math.round(cy), radiusX: 6, radiusY: 6, force: 1, id: 1 },
      { x: Math.round(cx + startHalf), y: Math.round(cy), radiusX: 6, radiusY: 6, force: 1, id: 2 },
    ],
  });
  for (let i = 1; i <= steps; i++) {
    const half = startHalf + ((endHalf - startHalf) * i) / steps;
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchMove',
      touchPoints: [
        { x: Math.round(cx - half), y: Math.round(cy), radiusX: 6, radiusY: 6, force: 1, id: 1 },
        { x: Math.round(cx + half), y: Math.round(cy), radiusX: 6, radiusY: 6, force: 1, id: 2 },
      ],
    });
    await new Promise((r) => setTimeout(r, 18));
  }
  await cdp.send('Input.dispatchTouchEvent', {
    type: 'touchEnd',
    touchPoints: [],
  });
}

async function ensureVisibleByTouchDrag(page, cdp, testId) {
  const loc = page.locator(`[data-testid="${testId}"]`).first();
  await loc.waitFor({ state: 'attached', timeout: 10000 });
  const viewport = page.viewportSize() || { width: 412, height: 839 };
  for (let attempt = 0; attempt < 25; attempt++) {
    const box = await loc.boundingBox();
    if (box && box.y >= 16 && box.y + box.height <= viewport.height - 64) {
      return box;
    }
    const dragX = Math.round(viewport.width * 0.94); // right gutter outside nested LazyColumn
    if (!box || box.y + box.height > viewport.height - 64) {
      await cdpTouchDrag(cdp, dragX, Math.round(viewport.height * 0.76), dragX, Math.round(viewport.height * 0.28), 10);
    } else {
      await cdpTouchDrag(cdp, dragX, Math.round(viewport.height * 0.28), dragX, Math.round(viewport.height * 0.76), 10);
    }
    await page.waitForTimeout(180);
  }
  const box = await loc.boundingBox();
  assert.ok(box && box.width > 0 && box.height > 0, `Mobile element [data-testid="${testId}"] not visible after touch drag: ${JSON.stringify(box)}`);
  return box;
}

async function clickByTestId(page, testId) {
  const loc = page.locator(`[data-testid="${testId}"]`).first();
  try {
    await loc.waitFor({ state: 'attached', timeout: 10000 });
  } catch (err) {
    const diag = await page.evaluate(() => ({
      lutaNodes: document.querySelectorAll('[data-luta-node]').length,
      sampleTestIds: Array.from(document.querySelectorAll('[data-testid]')).slice(0, 10).map((e) => e.getAttribute('data-testid')),
    })).catch(() => null);
    throw new Error(`${err.message || err} | DOM diag=${JSON.stringify(diag)}`);
  }
  const viewport = page.viewportSize() || { width: 1280, height: 800 };
  let scrolled = false;
  for (let attempt = 0; attempt < 30; attempt++) {
    const box = await loc.boundingBox();
    if (box && box.y >= 16 && box.y + box.height <= viewport.height - 16) {
      break;
    }
    const deltaY = !box
      ? 300
      : box.y < 16
        ? Math.max(-500, box.y - 120)
        : Math.min(500, box.y + box.height - viewport.height + 120);
    await page.mouse.move(16, viewport.height / 2);
    await page.mouse.wheel(0, deltaY);
    scrolled = true;
    await page.waitForTimeout(60);
  }
  if (scrolled) {
    // Wait for Compose MouseWheelScrollingLogic animation to settle so pointerdown is not consumed cancelling scroll.
    await page.evaluate(async (id) => {
      let last = '';
      let stable = 0;
      const deadline = performance.now() + 800;
      while (performance.now() < deadline && stable < 5) {
        await new Promise((r) => requestAnimationFrame(r));
        const r = document.querySelector(`[data-testid="${id}"]`)?.getBoundingClientRect();
        const sig = r ? `${r.x.toFixed(1)},${r.y.toFixed(1)}` : '';
        if (sig && sig === last) {
          stable++;
        } else {
          stable = 0;
          last = sig;
        }
      }
    }, testId);
  }
  await loc.waitFor({ state: 'visible', timeout: 5000 });
  const box = await loc.boundingBox();
  assert.ok(box && box.width > 0 && box.height > 0, `Element [data-testid="${testId}"] has empty box`);
  assert.ok(
    box.y >= 0 && box.y + box.height <= viewport.height,
    `Element [data-testid="${testId}"] remained outside viewport: ${JSON.stringify(box)}`
  );
  await page.mouse.click(box.x + box.width / 2, box.y + box.height / 2);
}

async function waitForAttribute(page, testId, attr, expected) {
  const start = Date.now();
  let lastVal = null;
  while (Date.now() - start < 5000) {
    lastVal = await page.locator(`[data-testid="${testId}"]`).first().getAttribute(attr);
    if (lastVal === expected) return lastVal;
    await page.waitForTimeout(40);
  }
  assert.fail(
    `Timed out waiting for [data-testid="${testId}"][${attr}="${expected}"]. Last value: ${JSON.stringify(lastVal)}`
  );
}

async function waitForText(page, testId, predicate, description) {
  const start = Date.now();
  let lastText = '';
  while (Date.now() - start < 5000) {
    lastText = (await page.locator(`[data-testid="${testId}"]`).first().textContent()) || '';
    if (predicate(lastText)) return lastText;
    await page.waitForTimeout(40);
  }
  assert.fail(`Timed out waiting for [data-testid="${testId}"] (${description}). Last text: ${JSON.stringify(lastText)}`);
}

async function runPlaygroundSuite(browser, target, browserName) {
  const outDir = path.join(REPO_ROOT, 'samples', 'playground', 'build', 'compileSync', target, 'main', 'developmentExecutable', 'kotlin');
  const resourcesDir = path.join(REPO_ROOT, 'samples', 'playground', 'src', 'wasmJsMain', 'resources');
  const processedResourcesDir = path.join(REPO_ROOT, 'samples', 'playground', 'build', 'processedResources', target, 'main');
  const entryFileName = resolveEntryFile(outDir, 'playground');

  const { server, url } = await startStaticServer({ outputDir: outDir, entryFileName, resourcesDir, processedResourcesDir });
  let ctx = null;
  try {
    const opened = await openTargetPage(browser, url);
    ctx = opened.context;
    const { page, pageErrors } = opened;

    // 1. Counter actions
    await waitForText(page, 'playground_count', (t) => t.trim() === '3', 'initial count === 3');
    await clickByTestId(page, 'playground_increment');
    await waitForText(page, 'playground_count', (t) => t.trim() === '4', 'increment -> 4');
    await clickByTestId(page, 'playground_decrement');
    await waitForText(page, 'playground_count', (t) => t.trim() === '3', 'decrement -> 3');
    await clickByTestId(page, 'playground_reset');
    await waitForText(page, 'playground_count', (t) => t.trim() === '0', 'reset -> 0');

    // 2. TextField typing and Clear button
    await clickByTestId(page, 'playground_clear_text');
    await waitForText(page, 'playground_text_mirror', (t) => t.includes('(0 chars):'), 'cleared text');
    await clickByTestId(page, 'playground_text_field');
    await page.waitForSelector('input[data-luta-ime="true"]', { timeout: 5000 });
    await page.keyboard.type('Luta E2E');
    await waitForText(page, 'playground_text_mirror', (t) => t.includes('Luta E2E'), 'typed Luta E2E');
    await clickByTestId(page, 'playground_clear_text');
    await waitForText(page, 'playground_text_mirror', (t) => t.includes('(0 chars):'), 'cleared again');

    // 3. Card 05: <form>, ContentType.EmailAddress / NewPassword autocomplete, Enter submit, & native contextmenu
    await clickByTestId(page, 'playground_form_email');
    const emailInputSelector = 'form[data-luta-form="true"] input[type="text"][inputmode="email"][autocomplete="email"]';
    await page.waitForSelector(emailInputSelector, { timeout: 5000 });
    const emailContextAllowed = await page.evaluate((sel) => {
      const el = document.querySelector(sel);
      if (!el) return false;
      const ev = new MouseEvent('contextmenu', { bubbles: true, cancelable: true, button: 2 });
      const dispatched = el.dispatchEvent(ev);
      return dispatched && !ev.defaultPrevented;
    }, emailInputSelector);
    assert.ok(emailContextAllowed, 'Expected native contextmenu not to be cancelled on DOM form input');
    await page.keyboard.type('dev@luta.dev');
    await page.keyboard.press('Enter');
    await waitForText(page, 'playground_form_status', (t) => t.includes('Submitted (dev@luta.dev)'), 'Enter submitted <form>');

    await clickByTestId(page, 'playground_form_password');
    await page.waitForSelector('form[data-luta-form="true"] input[type="password"][autocomplete="new-password"]', { timeout: 5000 });
    await page.keyboard.type('Pass1234!');

    // Also verify ARIA button semantics projection on header action buttons
    const ariaRoleBtn = await page.locator('[data-testid="playground_increment"]').getAttribute('role');
    assert.equal(ariaRoleBtn, 'button');

    // 4. Inline SVG + linearGradient + path check
    const svgCheck = await page.evaluate(() => {
      const host = document.querySelector('[data-testid="playground_svg_canvas"]');
      if (!host) return { ok: false, reason: 'missing playground_svg_canvas' };
      const svg = host.querySelector('svg');
      const grad = host.querySelector('svg linearGradient');
      const paths = host.querySelectorAll('svg path');
      return {
        ok: Boolean(svg && grad && paths.length > 0),
        hasSvg: Boolean(svg),
        hasGrad: Boolean(grad),
        pathCount: paths.length,
      };
    });
    assert.ok(svgCheck.ok, `SVG gradient check failed: ${JSON.stringify(svgCheck)}`);

    // 5. WebElementView <input type="date"> + Dialog z-order stacking
    const dateInputCount = await page.locator('input[data-testid="playground_native_date_input"][type="date"]').count();
    assert.equal(dateInputCount, 1, 'Expected mounted native <input type="date">');

    await clickByTestId(page, 'playground_open_dialog');
    await page.locator('[data-testid="playground_interop_dialog"]').waitFor({ state: 'visible', timeout: 5000 });
    const dialogHit = await page.evaluate(() => {
      const dlg = document.querySelector('[data-testid="playground_interop_dialog"]');
      if (!dlg) return { ok: false, reason: 'missing dialog' };
      const r = dlg.getBoundingClientRect();
      const cx = r.left + r.width / 2;
      const cy = r.top + r.height / 2;
      const topEl = document.elementFromPoint(cx, cy);
      return {
        ok: Boolean(topEl && dlg.contains(topEl)),
        rect: { left: r.left, top: r.top, width: r.width, height: r.height },
        topTag: topEl?.tagName || null,
        topOverlay: topEl?.getAttribute?.('data-luta-overlay') || null,
        coarse: window.matchMedia('(pointer: coarse)').matches,
      };
    });
    assert.ok(dialogHit.ok, `Expected Dialog surface to hit-test above WebElementView: ${JSON.stringify(dialogHit)}`);
    await clickByTestId(page, 'playground_close_dialog');
    await page.locator('[data-testid="playground_interop_dialog"]').waitFor({ state: 'detached', timeout: 5000 });

    if (PHASE2) {
      // Responsive resize reflow check: 1280x800 (2-col) -> 320x800 (1-col) -> 1920x1080 (2-col)
      const waitPlaygroundLayoutSettle = async () => {
        await page.evaluate(async () => {
          let last = '';
          let stable = 0;
          const deadline = performance.now() + 2500;
          while (performance.now() < deadline && stable < 8) {
            await new Promise((r) => requestAnimationFrame(r));
            const c = document.querySelector('[data-testid="card_counter"]')?.getBoundingClientRect();
            const m = document.querySelector('[data-testid="card_ime"]')?.getBoundingClientRect();
            const sig = `${c?.x?.toFixed(1)},${c?.y?.toFixed(1)}|${m?.x?.toFixed(1)},${m?.y?.toFixed(1)}`;
            if (sig === last) stable++;
            else {
              stable = 0;
              last = sig;
            }
          }
        });
      };

      await page.setViewportSize({ width: 1280, height: 800 });
      await waitPlaygroundLayoutSettle();
      const wide1280 = await page.evaluate(() => ({
        c: document.querySelector('[data-testid="card_counter"]').getBoundingClientRect(),
        m: document.querySelector('[data-testid="card_ime"]').getBoundingClientRect(),
      }));
      assert.ok(Math.abs(wide1280.c.y - wide1280.m.y) < 5, `Expected side-by-side cards at 1280px: ${JSON.stringify(wide1280)}`);
      assert.ok(wide1280.m.x > wide1280.c.x, `Expected card_ime right of card_counter at 1280px`);

      await page.setViewportSize({ width: 320, height: 800 });
      await waitPlaygroundLayoutSettle();
      const narrow320 = await page.evaluate(() => ({
        c: document.querySelector('[data-testid="card_counter"]').getBoundingClientRect(),
        m: document.querySelector('[data-testid="card_ime"]').getBoundingClientRect(),
      }));
      assert.ok(narrow320.m.y > narrow320.c.y + 10, `Expected vertical stack at 320px: ${JSON.stringify(narrow320)}`);

      await page.setViewportSize({ width: 1920, height: 1080 });
      await waitPlaygroundLayoutSettle();
      const wide1920 = await page.evaluate(() => ({
        c: document.querySelector('[data-testid="card_counter"]').getBoundingClientRect(),
        m: document.querySelector('[data-testid="card_ime"]').getBoundingClientRect(),
      }));
      assert.ok(Math.abs(wide1920.c.y - wide1920.m.y) < 5, `Expected side-by-side cards at 1920px: ${JSON.stringify(wide1920)}`);
    }

    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors, got: ${pageErrors.join(' | ')}`);
    console.log(`[luta-e2e] PASS Suite A (:samples:playground, ${browserName}/${target})`);
  } finally {
    if (ctx) await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function runInputMatrixSuite(browser, target, browserName) {
  const outDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'compileSync', target, 'main', 'developmentExecutable', 'kotlin');
  const resourcesDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'src', 'wasmJsMain', 'resources');
  const processedResourcesDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'processedResources', target, 'main');
  const nodeModulesDir = path.join(REPO_ROOT, 'build', target === 'js' ? 'js' : 'wasm', 'node_modules');
  const entryFileName = resolveEntryFile(outDir, 'web-e2e');

  const { server, url } = await startStaticServer({ outputDir: outDir, entryFileName, resourcesDir, processedResourcesDir, nodeModulesDir });
  let ctx = null;
  const selectAllShortcut = process.platform === 'darwin' ? 'Meta+A' : 'Control+A';

  try {
    const opened = await openTargetPage(browser, url);
    ctx = opened.context;
    const { page, pageErrors, consoleWarnings } = opened;

    // 0. Parikshan light-DOM viewport contract
    const viewportContract = await page.evaluate(() => {
      const vp = document.querySelector('[data-luta-viewport="true"]');
      return {
        hasViewport: Boolean(vp),
        hasShadowRoot: Boolean(vp?.shadowRoot),
        canvasCount: document.querySelectorAll('canvas').length,
      };
    });
    assert.equal(viewportContract.hasViewport, true, 'Expected [data-luta-viewport="true"] root');
    assert.equal(viewportContract.hasShadowRoot, false, 'Expected light-DOM viewport with shadowRoot === null');
    assert.equal(viewportContract.canvasCount, 0, 'Expected 0 <canvas> elements');

    // 1. Single-line <input>
    await clickByTestId(page, 'e2e_single_input');
    await page.waitForFunction(() => {
      const el = document.activeElement;
      return el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true';
    }, { timeout: 5000 });
    await page.keyboard.type('Hello Luta');
    await waitForText(page, 'e2e_single_mirror', (t) => t === 'Hello Luta', 'single-line typed');
    await page.keyboard.press(selectAllShortcut);
    await page.keyboard.type('Replaced');
    await waitForText(page, 'e2e_single_mirror', (t) => t === 'Replaced', 'single-line select-all replace');

    // 2. Multiline <textarea>
    await clickByTestId(page, 'e2e_multiline_input');
    await page.waitForFunction(() => {
      const el = document.activeElement;
      return el && el.tagName === 'TEXTAREA' && el.getAttribute('data-luta-ime') === 'true';
    }, { timeout: 5000 });
    await page.keyboard.type('Line 1');
    await page.keyboard.press('Enter');
    await page.keyboard.type('Line 2');
    await waitForText(page, 'e2e_multiline_escaped', (t) => t.includes('Line 1\\nLine 2'), 'multiline escaped state');
    await waitForText(page, 'e2e_multiline_mirror', (t) => t.includes('Line 1') && t.includes('Line 2'), 'multiline mirror text');

    // 3. Password <input type="password">
    await clickByTestId(page, 'e2e_password_input');
    await page.waitForFunction(() => {
      const el = document.activeElement;
      return el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true' && el.type === 'password';
    }, { timeout: 5000 });
    if (PHASE2) {
      const pwAc = await page.evaluate(() => document.activeElement?.getAttribute('autocomplete'));
      assert.equal(pwAc, 'current-password', `Expected password autocomplete=current-password, got ${pwAc}`);
    }
    await page.keyboard.type('s3cr3t');
    await waitForText(page, 'e2e_password_mirror', (t) => t === 's3cr3t', 'password mirror text');

    // 4. Read-only BasicTextField
    await clickByTestId(page, 'e2e_readonly_input');
    await page.keyboard.type('MUTATED');
    await page.waitForTimeout(120);
    const roText = await page.locator('[data-testid="e2e_readonly_mirror"]').textContent();
    assert.equal(roText, 'ReadOnly-Immutable', `ReadOnly field mutated: ${JSON.stringify(roText)}`);

    // 5. Email form submit (onDone + native <form> submit hook) & New Password autocomplete
    await clickByTestId(page, 'e2e_email_input');
    await page.waitForFunction(() => {
      const el = document.activeElement;
      return el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true';
    }, { timeout: 5000 });
    const initialHref = page.url();
    if (PHASE2) {
      const emailMeta = await page.evaluate(() => {
        const el = document.activeElement;
        window.__lutaFormSubmits = 0;
        if (!window.__lutaSubmitHooked) {
          window.__lutaSubmitHooked = true;
          document.addEventListener('submit', () => { window.__lutaFormSubmits++; });
        }
        return {
          autocomplete: el?.getAttribute('autocomplete'),
          hasFormParent: Boolean(el?.closest('form[data-luta-form="true"]')),
        };
      });
      assert.equal(emailMeta.autocomplete, 'email');
      assert.equal(emailMeta.hasFormParent, true, 'Expected single-line input wrapped in form[data-luta-form="true"]');
    }
    await page.keyboard.type('dev@luta.dev');
    await page.keyboard.press('Enter');
    await waitForText(page, 'e2e_form_submit_mirror', (t) => t === 'submitted:dev@luta.dev', 'email form submit onDone');
    if (PHASE2) {
      const submits = await page.evaluate(() => window.__lutaFormSubmits || 0);
      assert.ok(submits >= 1, `Expected native submit event on Enter, got count=${submits}`);
      assert.equal(page.url(), initialHref, 'Form submit triggered unwanted page navigation');

      await clickByTestId(page, 'e2e_new_password_input');
      await page.waitForFunction(() => {
        const el = document.activeElement;
        return el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true' && el.type === 'password';
      }, { timeout: 5000 });
      const newPwAc = await page.evaluate(() => document.activeElement?.getAttribute('autocomplete'));
      assert.equal(newPwAc, 'new-password', `Expected ContentType.NewPassword autocomplete=new-password, got ${newPwAc}`);
      await page.keyboard.type('NewPass!9');
      await waitForText(page, 'e2e_new_password_mirror', (t) => t === 'NewPass!9', 'new password mirror text');

      // 6. Phase 2 CSS Flexbox & Grid verification
      const layoutCheck = await page.evaluate(() => {
        const sb = document.querySelector('[data-testid="e2e_layout_space_between"]');
        const sbStart = document.querySelector('[data-testid="e2e_sb_start"]');
        const sbEnd = document.querySelector('[data-testid="e2e_sb_end"]');
        const wr = document.querySelector('[data-testid="e2e_layout_weighted_row"]');
        const w1 = document.querySelector('[data-testid="e2e_weight_1"]');
        const w2 = document.querySelector('[data-testid="e2e_weight_2"]');
        const shadowBox = document.querySelector('[data-testid="e2e_shadow_box"]');
        return {
          sb: sb ? {
            layoutAttr: sb.getAttribute('data-luta-layout'),
            display: getComputedStyle(sb).display,
            flexDirection: getComputedStyle(sb).flexDirection,
            justifyContent: getComputedStyle(sb).justifyContent,
            rect: sb.getBoundingClientRect().toJSON(),
            startPos: getComputedStyle(sbStart).position,
            startTransform: getComputedStyle(sbStart).transform,
            startRect: sbStart.getBoundingClientRect().toJSON(),
            endPos: getComputedStyle(sbEnd).position,
            endTransform: getComputedStyle(sbEnd).transform,
            endRect: sbEnd.getBoundingClientRect().toJSON(),
          } : null,
          wr: wr ? {
            layoutAttr: wr.getAttribute('data-luta-layout'),
            display: getComputedStyle(wr).display,
            flexDirection: getComputedStyle(wr).flexDirection,
            columnGap: getComputedStyle(wr).columnGap,
            w1Pos: getComputedStyle(w1).position,
            w2Pos: getComputedStyle(w2).position,
            w1Rect: w1.getBoundingClientRect().toJSON(),
            w2Rect: w2.getBoundingClientRect().toJSON(),
          } : null,
          shadowBox: shadowBox ? {
            layoutAttr: shadowBox.getAttribute('data-luta-layout'),
            display: getComputedStyle(shadowBox).display,
          } : null,
        };
      });
      assert.equal(layoutCheck.sb?.display, 'flex');
      assert.equal(layoutCheck.sb?.flexDirection, 'row');
      assert.equal(layoutCheck.sb?.justifyContent, 'space-between');
      assert.equal(layoutCheck.sb?.layoutAttr, 'flex-row');
      assert.equal(layoutCheck.sb?.startPos, 'relative');
      assert.equal(layoutCheck.sb?.startTransform, 'none');
      assert.equal(layoutCheck.sb?.endPos, 'relative');
      assert.equal(layoutCheck.sb?.endTransform, 'none');
      assert.ok(Math.abs((layoutCheck.sb.startRect.left - layoutCheck.sb.rect.left) - 10) <= 0.1);
      assert.ok(Math.abs((layoutCheck.sb.rect.right - layoutCheck.sb.endRect.right) - 10) <= 0.1);

      assert.equal(layoutCheck.wr?.display, 'flex');
      assert.equal(layoutCheck.wr?.flexDirection, 'row');
      assert.equal(layoutCheck.wr?.columnGap, '12px');
      assert.equal(layoutCheck.wr?.w1Pos, 'relative');
      assert.equal(layoutCheck.wr?.w2Pos, 'relative');
      assert.ok(Math.abs((layoutCheck.wr.w2Rect.left - layoutCheck.wr.w1Rect.right) - 12) <= 0.1);

      assert.equal(layoutCheck.shadowBox?.display, 'grid');
      assert.equal(layoutCheck.shadowBox?.layoutAttr, 'grid');
    }

    // 7. Dialog-hosted BasicTextField & Parikshan light-DOM dialog contract
    await clickByTestId(page, 'e2e_open_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'visible', timeout: 5000 });
    const dialogContract = await page.evaluate(() => {
      const overlay = document.querySelector('[data-luta-overlay="dialog"][role="dialog"][aria-modal="true"]');
      const surface = document.querySelector('[data-testid="e2e_dialog_surface"]');
      const closeBtn = document.querySelector('[data-testid="e2e_close_dialog"]');
      const closeRect = closeBtn?.getBoundingClientRect();
      return {
        hasOverlay: Boolean(overlay),
        containsSurface: Boolean(overlay && surface && overlay.contains(surface)),
        closeRole: closeBtn?.getAttribute('role') || null,
        closeHasBox: Boolean(closeRect && closeRect.width > 0 && closeRect.height > 0),
      };
    });
    assert.deepEqual(dialogContract, {
      hasOverlay: true,
      containsSurface: true,
      closeRole: 'button',
      closeHasBox: true,
    }, `Parikshan light-DOM dialog contract failed (${browserName}/${target}): ${JSON.stringify(dialogContract)}`);
    await clickByTestId(page, 'e2e_dialog_input');
    await page.waitForFunction(() => {
      const el = document.activeElement;
      const overlay = document.querySelector('[data-luta-popup-overlay="true"]');
      return Boolean(el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true' && overlay && overlay.contains(el));
    }, { timeout: 5000 });
    await page.keyboard.type('Inside Dialog');
    await waitForText(page, 'e2e_dialog_mirror', (t) => t === 'Inside Dialog', 'dialog input mirror');
    assert.equal(await page.locator('[data-testid="e2e_dialog_surface"]').isVisible(), true, 'Dialog closed unexpectedly while typing');
    await clickByTestId(page, 'e2e_close_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'detached', timeout: 5000 });
    await waitForText(page, 'e2e_dialog_outer_mirror', (t) => t === 'Inside Dialog', 'outer mirror persisted after dialog close');

    // 8. RTL layout, mirrored shape corners, and dir="rtl" text
    const rtlCheck = await page.evaluate(() => {
      const first = document.querySelector('[data-testid="e2e_rtl_first"]')?.getBoundingClientRect();
      const second = document.querySelector('[data-testid="e2e_rtl_second"]')?.getBoundingClientRect();
      const shape = document.querySelector('[data-testid="e2e_rtl_shape"]');
      const shapeCs = shape ? getComputedStyle(shape) : null;
      const rtlSpan = document.querySelector('[data-testid="e2e_rtl_text"] span[data-luta-text][dir="rtl"]');
      const rtlSpanCs = rtlSpan ? getComputedStyle(rtlSpan) : null;
      return {
        firstLeft: first?.left ?? null,
        secondLeft: second?.left ?? null,
        topLeft: shapeCs?.borderTopLeftRadius ?? null,
        topRight: shapeCs?.borderTopRightRadius ?? null,
        bottomRight: shapeCs?.borderBottomRightRadius ?? null,
        bottomLeft: shapeCs?.borderBottomLeftRadius ?? null,
        hasRtlSpan: Boolean(rtlSpan),
        rtlDirection: rtlSpanCs?.direction ?? null,
      };
    });
    assert.ok(
      rtlCheck.firstLeft !== null && rtlCheck.secondLeft !== null && rtlCheck.firstLeft > rtlCheck.secondLeft,
      `Expected RTL Row e2e_rtl_first.left > e2e_rtl_second.left (${browserName}/${target}): ${JSON.stringify(rtlCheck)}`
    );
    // RoundedCornerShape(topStart=16.dp, bottomStart=16.dp) on a 28.dp-tall box clamps to 14px per corner and mirrors to the right in RTL.
    assert.equal(rtlCheck.topRight, '14px', `Expected mirrored topRight radius 14px: ${JSON.stringify(rtlCheck)}`);
    assert.equal(rtlCheck.bottomRight, '14px', `Expected mirrored bottomRight radius 14px: ${JSON.stringify(rtlCheck)}`);
    assert.equal(rtlCheck.topLeft, '0px', `Expected mirrored topLeft radius 0px: ${JSON.stringify(rtlCheck)}`);
    assert.equal(rtlCheck.bottomLeft, '0px', `Expected mirrored bottomLeft radius 0px: ${JSON.stringify(rtlCheck)}`);
    assert.equal(rtlCheck.hasRtlSpan, true, `Expected dir="rtl" text span: ${JSON.stringify(rtlCheck)}`);
    assert.equal(rtlCheck.rtlDirection, 'rtl', `Expected computed direction=rtl: ${JSON.stringify(rtlCheck)}`);

    // 9. Browser Back (popstate) -> NavigationEventHandler + Dialog LIFO
    await clickByTestId(page, 'e2e_push_route');
    await waitForText(page, 'e2e_route_depth', (t) => t === 'depth:1', 'route depth 1');
    await clickByTestId(page, 'e2e_push_route');
    await waitForText(page, 'e2e_route_depth', (t) => t === 'depth:2', 'route depth 2');
    await clickByTestId(page, 'e2e_open_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'visible', timeout: 5000 });
    await page.evaluate(() => window.history.back());
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'detached', timeout: 5000 });
    const depthAfterDialogBack = await page.locator('[data-testid="e2e_route_depth"]').textContent();
    assert.equal(depthAfterDialogBack, 'depth:2', `Expected Dialog back not to pop route depth (${browserName}/${target})`);
    await page.waitForTimeout(80);
    await page.evaluate(() => window.history.back());
    await waitForText(page, 'e2e_route_depth', (t) => t === 'depth:1', 'route depth popped 2 -> 1');
    await page.waitForTimeout(80);
    await page.evaluate(() => window.history.back());
    await waitForText(page, 'e2e_route_depth', (t) => t === 'depth:0', 'route depth popped 1 -> 0');

    // 10. WindowInsets safe-area updates
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--cmp-safe-top', '24px');
      window.dispatchEvent(new Event('resize'));
    });
    await waitForText(page, 'e2e_insets_status', (t) => t.startsWith('top:24|content:24|'), 'safeDrawing/safeContent top=24');
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--cmp-safe-top', '0px');
      window.dispatchEvent(new Event('resize'));
    });
    await waitForText(page, 'e2e_insets_status', (t) => t.startsWith('top:0|content:0|'), 'safeDrawing/safeContent reset top=0');

    // 11. Keyboard focus traversal (Tab / Shift+Tab)
    await clickByTestId(page, 'e2e_focus_a');
    await waitForText(page, 'e2e_focus_status', (t) => t === 'focused:a', 'focus box a');
    await page.keyboard.press('Tab');
    await waitForText(page, 'e2e_focus_status', (t) => t === 'focused:b', 'Tab moves focus a -> b');
    await page.keyboard.press('Shift+Tab');
    await waitForText(page, 'e2e_focus_status', (t) => t === 'focused:a', 'Shift+Tab moves focus b -> a');

    // 12. Multiline Paragraph & InlineTextContent (placeholderRects)
    const richMetricsText = await waitForText(
      page,
      'e2e_paragraph_metrics',
      (t) => t !== 'pending' && t.includes('lines:'),
      'multiline paragraph metrics'
    );
    const metricsMatch = /^lines:(\d+)\|ph:(\d+)\|l1:(-?\d+)\|last:(\d+)\|range:(\d+)-(\d+)$/.exec(richMetricsText.trim());
    assert.ok(metricsMatch, `Unexpected paragraph metrics format (${browserName}/${target}): ${richMetricsText}`);
    const [, linesStr, phStr, l1Str, lastStr, rangeStartStr, rangeEndStr] = metricsMatch;
    assert.ok(Number(linesStr) >= 2, `Expected lines >= 2, got ${richMetricsText}`);
    assert.ok(Number(phStr) >= 1, `Expected placeholderRects >= 1, got ${richMetricsText}`);
    assert.ok(Number(l1Str) > 0, `Expected getLineStart(1) > 0, got ${richMetricsText}`);
    assert.ok(Number(lastStr) >= 1, `Expected last line index >= 1, got ${richMetricsText}`);
    assert.ok(Number(rangeEndStr) > Number(rangeStartStr), `Expected non-empty getRangeForRect, got ${richMetricsText}`);

    const richDomCheck = await page.evaluate(() => {
      const badge = document.querySelector('[data-testid="e2e_inline_badge"]')?.getBoundingClientRect();
      const span = document.querySelector('[data-testid="e2e_multiline_rich_text"] span[data-luta-text]');
      const placeholder = span?.querySelector('span[data-luta-placeholder="true"]');
      return {
        badgeW: badge?.width ?? 0,
        badgeH: badge?.height ?? 0,
        hasPlaceholderSpacer: Boolean(placeholder),
        hasObjectReplacement: (span?.textContent || '').includes('\uFFFC'),
      };
    });
    assert.ok(richDomCheck.badgeW > 0 && richDomCheck.badgeH > 0, `Expected non-empty inline badge: ${JSON.stringify(richDomCheck)}`);
    assert.equal(richDomCheck.hasPlaceholderSpacer, true, `Expected placeholder spacer span: ${JSON.stringify(richDomCheck)}`);
    assert.equal(richDomCheck.hasObjectReplacement, false, `Unexpected U+FFFC in rendered text: ${JSON.stringify(richDomCheck)}`);

    // 13. One-time dev-mode warning (Canvas.drawVertices)
    await clickByTestId(page, 'e2e_trigger_unsupported');
    await page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))));
    await clickByTestId(page, 'e2e_trigger_unsupported');
    await page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))));
    const vertexWarnings = consoleWarnings.filter((w) => w.includes('drawVertices'));
    assert.equal(
      vertexWarnings.length,
      1,
      `Expected strictly 1 one-time drawVertices warning (${browserName}/${target}), got ${vertexWarnings.length}: ${JSON.stringify(vertexWarnings)}`
    );
    assert.ok(
      vertexWarnings[0].includes('[luta]') && (vertexWarnings[0].includes('Engine.CANVAS') || vertexWarnings[0].includes('HtmlElementView')),
      `Unexpected drawVertices warning message: ${vertexWarnings[0]}`
    );

    // 14. Enterprise IEEE 754, 64-bit Long, arithmetic traps & Web Crypto compliance verification
    await clickByTestId(page, 'e2e_run_compliance');
    const complianceResult = await waitForText(
      page,
      'e2e_compliance_status',
      (t) => t.startsWith('PASS|') || t.startsWith('FAIL|'),
      'precision & Web Crypto compliance result'
    );
    assert.ok(complianceResult.startsWith('PASS|'), `Compliance check failed (${target}): ${complianceResult}`);
    assert.ok(
      complianceResult.endsWith(`|${EXPECTED_COMPLIANCE_SHA256}`),
      `Unexpected compliance SHA-256 digest (${target}): ${complianceResult}`
    );

    // 15. Clipped LazyColumn scroll + post-scroll TopBar click (clip-aware isInLayer)
    const chromeBox = await scrollIntoViewByWheel(page, 'e2e_clipped_chrome_box');
    const feedBox = await page.locator('[data-testid="e2e_lazy_feed"]').first().boundingBox();
    assert.ok(feedBox && feedBox.height > 80, `Expected non-empty e2e_lazy_feed box, got ${JSON.stringify(feedBox)}`);
    await page.mouse.move(feedBox.x + feedBox.width / 2, feedBox.y + feedBox.height / 2);
    for (let i = 0; i < 3; i++) {
      await page.mouse.wheel(0, 220);
      await page.waitForTimeout(60);
    }
    await page.waitForTimeout(260);
    await clickByTestId(page, 'e2e_chrome_top_btn');
    await waitForText(page, 'e2e_chrome_counts', (t) => t.startsWith('top:1|card:0|'), 'TopBar click without clipped card hijacking');

    // 16. Nested clickable chip & toggle inside clickable card (no bubbling, no 450ms double-toggle)
    const nestedTargets = await page.evaluate(() => {
      const feed = document.querySelector('[data-testid="e2e_lazy_feed"]');
      if (!feed) return null;
      const fr = feed.getBoundingClientRect();
      const chips = Array.from(feed.querySelectorAll('[data-testid^="e2e_lazy_chip_"]'));
      for (const chip of chips) {
        const cr = chip.getBoundingClientRect();
        if (cr.top >= fr.top + 4 && cr.bottom <= fr.bottom - 4 && cr.width > 0 && cr.height > 0) {
          const idx = chip.getAttribute('data-testid').replace('e2e_lazy_chip_', '');
          const tog = feed.querySelector(`[data-testid="e2e_lazy_toggle_${idx}"]`);
          const tr = tog?.getBoundingClientRect();
          if (tr && tr.top >= fr.top + 4 && tr.bottom <= fr.bottom - 4) {
            return {
              chipX: cr.left + cr.width / 2,
              chipY: cr.top + cr.height / 2,
              togX: tr.left + tr.width / 2,
              togY: tr.top + tr.height / 2,
            };
          }
        }
      }
      return null;
    });
    assert.ok(nestedTargets, `Expected visible nested chip/toggle inside e2e_lazy_feed (${browserName}/${target})`);
    await page.mouse.click(nestedTargets.chipX, nestedTargets.chipY);
    await waitForText(page, 'e2e_chrome_counts', (t) => t.includes('top:1|card:0|chip:1|tog:0:false|'), 'chip click did not bubble to card');
    await page.mouse.click(nestedTargets.togX, nestedTargets.togY);
    await waitForText(page, 'e2e_chrome_counts', (t) => t.includes('top:1|card:0|chip:1|tog:1:true|'), 'toggle click activated once');
    await page.waitForTimeout(450);
    const afterToggleHold = await page.locator('[data-testid="e2e_chrome_counts"]').first().textContent();
    assert.ok(
      afterToggleHold && afterToggleHold.includes('card:0|chip:1|tog:1:true|'),
      `Toggle double-fired or bubbled to card after 450ms (${browserName}/${target}): ${afterToggleHold}`
    );

    // 17. 80-item mixed-type LazyColumn recycling, unique node IDs, bounded shadow DOM, RectManager callbacks
    const liveFeedBox = await page.locator('[data-testid="e2e_lazy_feed"]').first().boundingBox();
    await page.mouse.move(liveFeedBox.x + liveFeedBox.width / 2, liveFeedBox.y + liveFeedBox.height / 2);
    for (let i = 0; i < 8; i++) {
      await page.mouse.wheel(0, 320);
      await page.waitForTimeout(45);
    }
    for (let i = 0; i < 4; i++) {
      await page.mouse.wheel(0, -320);
      await page.waitForTimeout(45);
    }
    await page.waitForTimeout(260);
    const recycleAudit = await page.evaluate(() => {
      const allIds = Array.from(document.querySelectorAll('[data-luta-node]')).map((n) => n.getAttribute('data-luta-node'));
      const uniqueIds = new Set(allIds).size;
      const feed = document.querySelector('[data-testid="e2e_lazy_feed"]');
      const feedShadows = feed ? feed.querySelectorAll('[data-luta-shadow-for]').length : -1;
      const counts = document.querySelector('[data-testid="e2e_chrome_counts"]')?.textContent || '';
      const rectMatch = /rect:(\d+)/.exec(counts);
      return {
        totalNodes: allIds.length,
        uniqueIds,
        feedShadows,
        rectCallbacks: rectMatch ? Number(rectMatch[1]) : 0,
      };
    });
    assert.equal(recycleAudit.totalNodes, recycleAudit.uniqueIds, `Duplicate data-luta-node IDs after lazy recycling: ${JSON.stringify(recycleAudit)}`);
    assert.ok(recycleAudit.feedShadows >= 0 && recycleAudit.feedShadows <= 40, `Expected bounded recycled shadows <= 40, got ${JSON.stringify(recycleAudit)}`);
    assert.ok(recycleAudit.rectCallbacks > 0, `Expected RectManager onLayoutRectChanged > 0, got ${JSON.stringify(recycleAudit)}`);

    // 18. Right-click PointerButton.Secondary + Firefox DOM_DELTA_LINE wheel normalization
    const mtBox = await scrollIntoViewByWheel(page, 'e2e_multitouch_box');
    // Prevent headless WebKit's native OS contextmenu popup from swallowing subsequent Playwright mouse.move calls
    // (real Safari contextmenu pointer recovery is still exercised via DomInputEventBridge's contextmenu listener).
    await page.evaluate(() => {
      document.addEventListener('contextmenu', (e) => e.preventDefault(), { once: true });
    });
    await page.mouse.click(mtBox.x + mtBox.width / 2, mtBox.y + mtBox.height / 2, { button: 'right' });
    await waitForText(
      page,
      'e2e_pointer_telemetry',
      (t) => t.includes('type:Mouse|btn:Secondary|'),
      'secondary right-click pointer button'
    );
    await scrollIntoViewByWheel(page, 'e2e_clipped_chrome_box');
    const wheelLineDelta = await page.evaluate(async () => {
      const feed = document.querySelector('[data-testid="e2e_lazy_feed"]');
      if (!feed) return null;
      const fr = feed.getBoundingClientRect();
      const firstCard = Array.from(feed.querySelectorAll('[data-testid^="e2e_lazy_card_"], [data-testid^="e2e_lazy_banner_"]'))
        .find((el) => {
          const r = el.getBoundingClientRect();
          return r.top >= fr.top + 4 && r.bottom <= fr.bottom - 4;
        });
      if (!firstCard) return null;
      const id = firstCard.getAttribute('data-testid');
      const idx = Number((id.match(/(\d+)$/) || [])[1] || 0);
      const dir = idx > 5 ? -3 : 3;
      const beforeY = firstCard.getBoundingClientRect().top;
      const ev = new WheelEvent('wheel', {
        deltaY: dir,
        deltaMode: 1, // DOM_DELTA_LINE (Firefox mouse wheel)
        clientX: fr.left + fr.width / 2,
        clientY: fr.top + fr.height / 2,
        bubbles: true,
        cancelable: true,
      });
      feed.dispatchEvent(ev);
      await new Promise((r) => setTimeout(r, 320));
      const afterEl = document.querySelector(`[data-testid="${id}"]`);
      const afterY = afterEl ? afterEl.getBoundingClientRect().top : (dir > 0 ? -9999 : 9999);
      return { id, dir, beforeY, afterY, shift: Math.abs(afterY - beforeY) };
    });
    assert.ok(
      wheelLineDelta && wheelLineDelta.shift > 25,
      `Expected DOM_DELTA_LINE wheel normalization to scroll > 25px (${browserName}/${target}), got ${JSON.stringify(wheelLineDelta)}`
    );

    // 19. Translucent hover overlay compositing (preserves solid backgroundColor + adds linear-gradient)
    const hoverBox = await scrollIntoViewByWheel(page, 'e2e_hover_focus_btn');
    await page.mouse.move(hoverBox.x + hoverBox.width / 2, hoverBox.y + hoverBox.height / 2);
    await waitForText(page, 'e2e_hover_focus_state', (t) => t.includes('hovered:true|'), 'mouse hover entered');
    const hoverStyles = await page.evaluate(() => {
      const el = document.querySelector('[data-testid="e2e_hover_focus_btn"]');
      const cs = el ? getComputedStyle(el) : null;
      return cs ? { backgroundColor: cs.backgroundColor, backgroundImage: cs.backgroundImage } : null;
    });
    assert.equal(hoverStyles?.backgroundColor, 'rgb(30, 64, 175)', `Translucent hover overlay clobbered base solid fill: ${JSON.stringify(hoverStyles)}`);
    assert.ok(hoverStyles?.backgroundImage?.includes('linear-gradient('), `Expected translucent hover linear-gradient layer: ${JSON.stringify(hoverStyles)}`);
    await page.mouse.move(4, 4);
    await waitForText(page, 'e2e_hover_focus_state', (t) => t.includes('hovered:false|'), 'mouse hover exited');

    // 20. ContentScale.Crop raster clip check (no pixel bleed over text below)
    await scrollIntoViewByWheel(page, 'e2e_crop_image_box');
    const cropCheck = await page.evaluate(() => {
      const box = document.querySelector('[data-testid="e2e_crop_image_box"]');
      const below = document.querySelector('[data-testid="e2e_crop_below_text"]');
      const img = box?.querySelector('[data-luta-img="true"]');
      const rawImg = box?.querySelector('img');
      if (!box || !below || !img) return { ok: false, reason: 'missing nodes' };
      const br = box.getBoundingClientRect();
      const tr = below.getBoundingClientRect();
      const overflow = getComputedStyle(box).overflow;
      const hasSvgClip = Boolean(box.querySelector('svg clipPath'));
      const clipped = overflow === 'clip' || overflow === 'hidden' || hasSvgClip;
      return {
        ok: clipped && br.bottom <= tr.top + 1 && (rawImg ? rawImg.draggable === false : true),
        overflow,
        hasSvgClip,
        boxBottom: br.bottom,
        belowTop: tr.top,
        draggable: rawImg ? rawImg.draggable : false,
      };
    });
    assert.ok(cropCheck.ok, `ContentScale.Crop clip verification failed (${browserName}/${target}): ${JSON.stringify(cropCheck)}`);

    // 21. Modal Dialog isolation: safe-area propagation, wheel lock, Tab trap, resize re-centering, drag-out & click-up dismiss
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--cmp-safe-top', '24px');
      window.dispatchEvent(new Event('resize'));
    });
    await clickByTestId(page, 'e2e_open_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'visible', timeout: 5000 });
    await waitForText(page, 'e2e_dialog_meta', (t) => t.startsWith('dialogTop:24|'), 'Dialog inherited safe-area top=24');

    const scrollBeforeDialogWheel = await page.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
    await page.mouse.move(16, 16);
    await page.mouse.wheel(0, 420);
    await page.waitForTimeout(160);
    const scrollAfterDialogWheel = await page.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
    assert.equal(scrollAfterDialogWheel, scrollBeforeDialogWheel, `Wheel leaked through modal Dialog backdrop (${browserName}/${target})`);

    await clickByTestId(page, 'e2e_dialog_input');
    await waitForText(page, 'e2e_dialog_meta', (t) => t.includes('|focus:input'), 'Dialog input focused');
    await page.keyboard.press('Tab');
    await waitForText(page, 'e2e_dialog_meta', (t) => t.includes('|focus:secondary'), 'Dialog Tab traversal stays inside Dialog');

    await page.setViewportSize({ width: 900, height: 700 });
    await page.waitForTimeout(200);
    const recenteredBox = await page.locator('[data-testid="e2e_dialog_surface"]').first().boundingBox();
    assert.ok(
      recenteredBox && Math.abs((recenteredBox.x + recenteredBox.width / 2) - 450) <= 24,
      `Expected Dialog to re-center at 900px viewport (${browserName}/${target}), got ${JSON.stringify(recenteredBox)}`
    );
    await page.setViewportSize({ width: 1280, height: 800 });
    await page.waitForTimeout(180);

    // Drag starting inside dialog and releasing on backdrop must NOT dismiss dialog
    const dlgBox = await page.locator('[data-testid="e2e_dialog_surface"]').first().boundingBox();
    await page.mouse.move(dlgBox.x + 12, dlgBox.y + 12);
    await page.mouse.down();
    await page.mouse.move(16, 16);
    await page.mouse.up();
    await page.waitForTimeout(120);
    assert.equal(await page.locator('[data-testid="e2e_dialog_surface"]').isVisible(), true, 'Dialog dismissed on inside-to-backdrop drag');

    // Click-up on backdrop: still visible on pointerdown, detaches on pointerup without hitting behind button
    await page.mouse.move(16, 16);
    await page.mouse.down();
    await page.waitForTimeout(60);
    assert.equal(await page.locator('[data-testid="e2e_dialog_surface"]').isVisible(), true, 'Dialog dismissed early on backdrop pointerdown');
    await page.mouse.up();
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'detached', timeout: 5000 });
    const afterBackdropState = await page.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
    assert.ok(afterBackdropState?.includes('behind:0|'), `Backdrop click tapped through to behind button: ${afterBackdropState}`);
    // Re-open Dialog and verify Escape dismisses topmost modal even under DomModalOverlayStack isolation.
    await clickByTestId(page, 'e2e_open_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'visible', timeout: 5000 });
    await page.keyboard.press('Escape');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'detached', timeout: 5000 });
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--cmp-safe-top', '0px');
      window.dispatchEvent(new Event('resize'));
    });

    // 22. LifecycleOwner visibilitychange transitions
    await waitForText(page, 'e2e_lifecycle_state', (t) => t.startsWith('state:RESUMED|'), 'initial RESUMED lifecycle state');
    await page.evaluate(() => {
      Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'hidden' });
      Object.defineProperty(document, 'hidden', { configurable: true, get: () => true });
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await waitForText(page, 'e2e_lifecycle_state', (t) => t.startsWith('state:CREATED|'), 'visibilitychange hidden -> CREATED');
    await page.evaluate(() => {
      Object.defineProperty(document, 'visibilityState', { configurable: true, get: () => 'visible' });
      Object.defineProperty(document, 'hidden', { configurable: true, get: () => false });
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await waitForText(
      page,
      'e2e_lifecycle_state',
      (t) => {
        const m = /^state:RESUMED\|transitions:(\d+)$/.exec(t.trim());
        return Boolean(m && Number(m[1]) >= 2);
      },
      'visibilitychange visible -> RESUMED with >= 2 transitions'
    );

    // 23. Engine Contract Matrix: animateItem(), explicit GraphicsLayer, drawLayer(), SpanStyle + Brush text, ClipOp.Difference, unified RAF + dirty-subtree sync
    await scrollIntoViewByWheel(page, 'e2e_animate_item_toggle');
    // 23a. Explicit rememberGraphicsLayer() starts at alpha=0.15, updates live to alpha=1.0 + translationX=24 on toggle
    const explicitBefore = await page.evaluate(() => {
      const el = document.querySelector('[data-testid="e2e_explicit_layer_box"]');
      if (!el) return null;
      const r = el.getBoundingClientRect();
      return { opacity: parseFloat(getComputedStyle(el).opacity || '1'), left: r.left };
    });
    assert.ok(
      explicitBefore && Math.abs(explicitBefore.opacity - 0.15) <= 0.05,
      `Expected initial explicit GraphicsLayer opacity ~0.15 (${browserName}/${target}), got ${JSON.stringify(explicitBefore)}`
    );
    await clickByTestId(page, 'e2e_explicit_layer_btn');
    await page.waitForTimeout(160);
    const explicitAfter = await page.evaluate(() => {
      const el = document.querySelector('[data-testid="e2e_explicit_layer_box"]');
      if (!el) return null;
      const r = el.getBoundingClientRect();
      return { opacity: parseFloat(getComputedStyle(el).opacity || '1'), left: r.left, transform: getComputedStyle(el).transform };
    });
    assert.ok(
      explicitAfter && explicitAfter.opacity >= 0.99 && Math.abs((explicitAfter.left - explicitBefore.left) - 24) <= 2,
      `Expected live explicit GraphicsLayer alpha=1 + translationX=+24 (${browserName}/${target}), before=${JSON.stringify(explicitBefore)} after=${JSON.stringify(explicitAfter)}`
    );

    // 23b. Modifier.animateItem() fade-in appearance must settle at effective ancestor opacity >= 0.99 (never frozen at 0)
    await clickByTestId(page, 'e2e_animate_item_toggle');
    await page.locator('[data-testid="e2e_anim_item_1"]').waitFor({ state: 'attached', timeout: 5000 });
    await page.waitForTimeout(380);
    const animItemAudit = await page.evaluate(() => {
      const effectiveOpacity = (el) => {
        let cur = el;
        let minOp = 1;
        while (cur && cur !== document.body) {
          const op = parseFloat(getComputedStyle(cur).opacity || '1');
          if (!Number.isNaN(op)) minOp = Math.min(minOp, op);
          cur = cur.parentElement;
        }
        return minOp;
      };
      return ['e2e_anim_item_1', 'e2e_anim_item_30', 'e2e_anim_item_10'].map((tid) => {
        const el = document.querySelector(`[data-testid="${tid}"]`);
        return el ? { tid, op: effectiveOpacity(el), h: Math.round(el.getBoundingClientRect().height) } : { tid, missing: true };
      });
    });
    for (const row of animItemAudit) {
      assert.ok(
        !row.missing && row.op >= 0.99 && row.h >= 24,
        `Modifier.animateItem() item stuck invisible or unmounted (${browserName}/${target}): ${JSON.stringify(animItemAudit)}`
      );
    }

    // 23c. DrawScope.drawLayer(graphicsLayer) applies recorded alpha/transform
    const drawLayerCheck = await page.evaluate(() => {
      const el = document.querySelector('[data-testid="e2e_drawlayer_canvas"]');
      const g = el?.querySelector('svg g[opacity]');
      const op = g ? parseFloat(g.getAttribute('opacity') || '1') : null;
      const rect = g?.querySelector('rect');
      return { hasOpacityGroup: op !== null && Math.abs(op - 0.5) <= 0.02, op, hasRect: Boolean(rect) };
    });
    assert.ok(
      drawLayerCheck.hasOpacityGroup && drawLayerCheck.hasRect,
      `Expected DrawScope.drawLayer() to apply layer opacity~0.5 in SVG (${browserName}/${target}): ${JSON.stringify(drawLayerCheck)}`
    );

    // 23d. AnnotatedString SpanStyle (bold/italic/underline/color/brush) + TextStyle Brush gradient
    const richSpanCheck = await page.evaluate(() => {
      const container = document.querySelector('[data-testid="e2e_rich_span_text"]');
      const spans = Array.from(container?.querySelectorAll('span[data-luta-span="true"]') || []);
      const boldRed = spans.find((s) => s.textContent === 'BoldRed');
      const gradSpan = spans.find((s) => s.textContent === 'GradSpan');
      const brushHost = document.querySelector('[data-testid="e2e_brush_text"] > span[data-luta-text="true"]');
      const brCs = boldRed ? getComputedStyle(boldRed) : null;
      const grCs = gradSpan ? getComputedStyle(gradSpan) : null;
      const bhCs = brushHost ? getComputedStyle(brushHost) : null;
      return {
        spanCount: spans.length,
        boldRedColor: brCs?.color || null,
        boldRedWeight: brCs ? Number(brCs.fontWeight) || (brCs.fontWeight === 'bold' ? 700 : 400) : 0,
        boldRedItalic: brCs?.fontStyle || null,
        boldRedDeco: brCs?.textDecorationLine || brCs?.textDecoration || '',
        gradSpanBg: grCs?.backgroundImage || '',
        brushBg: bhCs?.backgroundImage || '',
        brushClip: bhCs?.webkitBackgroundClip || bhCs?.backgroundClip || '',
      };
    });
    assert.ok(
      richSpanCheck.spanCount >= 2 &&
        richSpanCheck.boldRedColor === 'rgb(220, 38, 38)' &&
        richSpanCheck.boldRedWeight >= 700 &&
        richSpanCheck.boldRedItalic === 'italic' &&
        richSpanCheck.boldRedDeco.includes('underline') &&
        richSpanCheck.gradSpanBg.includes('linear-gradient(') &&
        richSpanCheck.brushBg.includes('linear-gradient(') &&
        richSpanCheck.brushClip.includes('text'),
      `AnnotatedString SpanStyle/Brush rendering check failed (${browserName}/${target}): ${JSON.stringify(richSpanCheck)}`
    );

    // 23e. General ClipOp.Difference (clipRect with top>0 + clipPath) emits SVG <mask> cutouts
    const clipDiffCheck = await page.evaluate(() => {
      const el = document.querySelector('[data-testid="e2e_clip_diff_canvas"]');
      const masks = Array.from(el?.querySelectorAll('svg defs mask') || []);
      const rectCutout = masks.some((m) =>
        /M 20(\.0)? 10(\.0)? H 60(\.0)? V 30(\.0)? H 20(\.0)? Z/.test(
          m.querySelector('path[fill="black"]')?.getAttribute('d') || ''
        )
      );
      return { maskCount: masks.length, rectCutout };
    });
    assert.ok(
      clipDiffCheck.maskCount >= 2 && clipDiffCheck.rectCutout,
      `General ClipOp.Difference SVG mask check failed (${browserName}/${target}): ${JSON.stringify(clipDiffCheck)}`
    );

    // 23f. Unified single-RAF scheduler + dirty-subtree DOM sync on 60fps leaf spinner
    await page.evaluate(() => {
      window.__lutaTelemetry = { syncPasses: 0, nodesVisited: 0, nodesRedrawn: 0, lastVisited: 0, lastRedrawn: 0 };
      window.__lutaOrigRaf = window.requestAnimationFrame.bind(window);
      window.__lutaRafCount = 0;
      window.requestAnimationFrame = (cb) => {
        window.__lutaRafCount++;
        return window.__lutaOrigRaf(cb);
      };
    });
    await clickByTestId(page, 'e2e_spinner_toggle');
    await page.locator('[data-testid="e2e_leaf_spinner"]').waitFor({ state: 'attached', timeout: 5000 });
    await page.waitForTimeout(120);
    // Reset counters after spinner mounts so we measure steady-state 60fps leaf animation only
    await page.evaluate(() => {
      window.__lutaTelemetry = { syncPasses: 0, nodesVisited: 0, nodesRedrawn: 0, lastVisited: 0, lastRedrawn: 0 };
      window.__lutaRafCount = 0;
    });
    await page.waitForTimeout(420);
    const perfTelemetry = await page.evaluate(() => {
      if (window.__lutaOrigRaf) {
        window.requestAnimationFrame = window.__lutaOrigRaf;
      }
      const totalNodes = document.querySelectorAll('[data-luta-node]').length;
      const t = window.__lutaTelemetry || {};
      return {
        totalNodes,
        rafCount: window.__lutaRafCount || 0,
        syncPasses: t.syncPasses || 0,
        avgVisited: t.syncPasses > 0 ? t.nodesVisited / t.syncPasses : totalNodes,
        avgRedrawn: t.syncPasses > 0 ? t.nodesRedrawn / t.syncPasses : totalNodes,
      };
    });
    await clickByTestId(page, 'e2e_spinner_toggle');
    assert.ok(
      perfTelemetry.syncPasses >= 4 &&
        perfTelemetry.rafCount <= Math.max(40, perfTelemetry.syncPasses + 8) &&
        perfTelemetry.avgVisited < perfTelemetry.totalNodes * 0.45,
      `Expected unified single-RAF + dirty-subtree skip during leaf animation (${browserName}/${target}): ${JSON.stringify(perfTelemetry)}`
    );

    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors, got: ${pageErrors.join(' | ')}`);
    console.log(`[luta-e2e] PASS Suite B (:tests:web-e2e input matrix + completeness + adversarial + compliance, ${browserName}/${target})`);
    return complianceResult;
  } finally {
    if (ctx) await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function runPhase2StarterAndCspSuite(browser, target, browserName) {
  const outDir = path.join(REPO_ROOT, 'samples', 'starter', 'build', 'compileSync', target, 'main', 'developmentExecutable', 'kotlin');
  const resourcesDir = path.join(REPO_ROOT, 'samples', 'starter', 'src', 'wasmJsMain', 'resources');
  const processedResourcesDir = path.join(REPO_ROOT, 'samples', 'starter', 'build', 'processedResources', target, 'main');
  const entryFileName = resolveEntryFile(outDir, 'starter');

  const { server, url } = await startStaticServer({
    outputDir: outDir,
    entryFileName,
    resourcesDir,
    processedResourcesDir,
    cspHeader: STRICT_CSP,
  });
  let ctx = null;
  try {
    ctx = await browser.newContext({
      viewport: { width: 1280, height: 800 },
      deviceScaleFactor: 1.0,
    });
    await ctx.addInitScript(() => {
      window.__lutaCspViolations = [];
      document.addEventListener('securitypolicyviolation', (e) => {
        window.__lutaCspViolations.push({
          violatedDirective: e.violatedDirective,
          effectiveDirective: e.effectiveDirective,
          blockedURI: e.blockedURI,
        });
      });
    });
    const page = await ctx.newPage();
    const pageErrors = [];
    const skikoRequests = [];
    page.on('pageerror', (err) => pageErrors.push(err.message || String(err)));
    page.on('request', (req) => {
      if (isSkikoRuntimeUrl(req.url())) skikoRequests.push(req.url());
    });

    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
    await page.waitForFunction(() => document.body.innerText.includes('Hello from Luta!'), { timeout: 10000 });

    const check = await page.evaluate(() => {
      const gridBox = Array.from(document.querySelectorAll('[data-luta-node]')).find(
        (el) => el.getAttribute('data-luta-layout') === 'grid' && el.textContent.includes('Hello from Luta!')
      );
      return {
        canvasCount: document.querySelectorAll('canvas').length,
        cspViolations: window.__lutaCspViolations || [],
        hasGridBox: Boolean(gridBox),
        gridDisplay: gridBox ? getComputedStyle(gridBox).display : null,
      };
    });
    assert.equal(check.canvasCount, 0);
    assert.deepEqual(skikoRequests, []);
    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors under strict CSP: ${pageErrors.join(' | ')}`);
    assert.deepEqual(check.cspViolations, [], `Expected 0 CSP violations: ${JSON.stringify(check.cspViolations)}`);
    assert.ok(check.hasGridBox && check.gridDisplay === 'grid', `Expected CSS grid layout on starter root Box: ${JSON.stringify(check)}`);
    console.log(`[luta-e2e] PASS Suite C (:samples:starter strict CSP + CSS grid, ${browserName}/${target})`);
  } finally {
    if (ctx) await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function runProdWasmComplianceSuite(browser, expectedCompliance, browserName) {
  const distDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'dist', 'wasmJs', 'productionExecutable');
  if (!fs.existsSync(distDir)) {
    throw new Error(
      `Production Wasm dist missing: ${distDir}. Run \`./gradlew :tests:web-e2e:wasmJsBrowserDistribution\` first.`
    );
  }
  const distFiles = fs.readdirSync(distDir);
  const skikoMatches = distFiles.filter((f) => isSkikoRuntimeUrl(f));
  assert.deepEqual(skikoMatches, [], `Unexpected Skiko artifacts in production dist: ${skikoMatches.join(', ')}`);

  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
    res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    res.setHeader('Cache-Control', 'no-cache');
    const rel = pathname === '/' ? 'index.html' : pathname;
    const candidate = safeResolve(distDir, rel);
    if (candidate && fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
      const ext = path.extname(candidate).toLowerCase();
      res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
      fs.createReadStream(candidate).pipe(res);
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });

  const url = await new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      resolve(`http://127.0.0.1:${server.address().port}/`);
    });
  });

  let ctx = null;
  try {
    const opened = await openTargetPage(browser, url);
    ctx = opened.context;
    const { page, pageErrors } = opened;

    await clickByTestId(page, 'e2e_run_compliance');
    const prodCompliance = await waitForText(
      page,
      'e2e_compliance_status',
      (t) => t.startsWith('PASS|') || t.startsWith('FAIL|'),
      'production Wasm precision & Web Crypto compliance'
    );
    assert.ok(prodCompliance.startsWith('PASS|'), `Prod Wasm compliance failed: ${prodCompliance}`);
    assert.ok(
      prodCompliance.endsWith(`|${EXPECTED_COMPLIANCE_SHA256}`),
      `Unexpected prod Wasm SHA-256 digest: ${prodCompliance}`
    );
    if (expectedCompliance) {
      assert.equal(
        prodCompliance,
        expectedCompliance,
        `Prod Wasm compliance (${prodCompliance}) diverged from JS/dev compliance (${expectedCompliance})`
      );
    }

    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors in prod Wasm dist: ${pageErrors.join(' | ')}`);
    console.log(`[luta-e2e] PASS Suite D (:tests:web-e2e prod Binaryen Wasm compliance, ${browserName} -> ${prodCompliance})`);
  } finally {
    if (ctx) await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function runMobileAndHybridSuite(pw, browser, browserName) {
  const outDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'compileSync', 'wasmJs', 'main', 'developmentExecutable', 'kotlin');
  const resourcesDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'src', 'wasmJsMain', 'resources');
  const processedResourcesDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'processedResources', 'wasmJs', 'main');
  const nodeModulesDir = path.join(REPO_ROOT, 'build', 'wasm', 'node_modules');
  const entryFileName = resolveEntryFile(outDir, 'web-e2e');
  const { server, url } = await startStaticServer({ outputDir: outDir, entryFileName, resourcesDir, processedResourcesDir, nodeModulesDir });

  try {
    if (browserName === 'chromium') {
      // Suite E1: Mobile Chromium (Pixel 7, real CDP Input.dispatchTouchEvent)
      const pixel7 = pw.devices['Pixel 7'];
      const opened = await openTargetPage(browser, url, { ...pixel7 });
      const { context: ctx, page, pageErrors } = opened;
      const cdp = await ctx.newCDPSession(page);
      try {
        const mobileInit = await page.evaluate(() => {
          const vp = document.querySelector('[data-luta-viewport="true"]');
          const bar = document.querySelector('[data-testid="e2e_bottom_anchor_bar"]');
          const textSpan = document.querySelector('span[data-luta-text]');
          return {
            innerHeight: window.innerHeight,
            barBottom: bar?.getBoundingClientRect().bottom ?? null,
            tapHighlight: vp ? getComputedStyle(vp).webkitTapHighlightColor : null,
            textUserSelect: textSpan ? getComputedStyle(textSpan).userSelect : null,
          };
        });
        assert.ok(
          mobileInit.barBottom !== null && mobileInit.barBottom <= mobileInit.innerHeight + 2,
          `Mobile Pixel 7 bottom bar clipped off-screen: ${JSON.stringify(mobileInit)}`
        );
        assert.equal(mobileInit.tapHighlight, 'rgba(0, 0, 0, 0)', `Expected transparent tap highlight on Pixel 7: ${JSON.stringify(mobileInit)}`);
        assert.equal(mobileInit.textUserSelect, 'none', `Expected user-select:none on coarse touch device: ${JSON.stringify(mobileInit)}`);

        // Bring clipped LazyColumn card into view via real CDP touch drag
        await ensureVisibleByTouchDrag(page, cdp, 'e2e_clipped_chrome_box');
        const feedBox = await page.locator('[data-testid="e2e_lazy_feed"]').first().boundingBox();
        const card0Before = await page.locator('[data-testid="e2e_lazy_card_0"]').first().boundingBox();
        assert.ok(feedBox && card0Before, `Expected feedBox and e2e_lazy_card_0 before touch drag`);

        // Real CDP vertical touch drag on LazyColumn
        await cdpTouchDrag(
          cdp,
          feedBox.x + feedBox.width * 0.5,
          feedBox.y + feedBox.height * 0.82,
          feedBox.x + feedBox.width * 0.5,
          feedBox.y + feedBox.height * 0.15,
          12
        );
        await page.waitForTimeout(450);
        const card0After = await page.evaluate(() => {
          const el = document.querySelector('[data-testid="e2e_lazy_card_0"]');
          return el ? el.getBoundingClientRect().top : -9999;
        });
        assert.ok(card0After < card0Before.y - 35, `Expected CDP touch drag to scroll LazyColumn (before=${card0Before.y}, after=${card0After})`);

        // Post-scroll CDP tap on TopBar button (must NOT hit scrolled-off card)
        const topBtnBox = await page.locator('[data-testid="e2e_chrome_top_btn"]').first().boundingBox();
        await cdpTouchTap(cdp, topBtnBox.x + topBtnBox.width / 2, topBtnBox.y + topBtnBox.height / 2);
        await waitForText(page, 'e2e_chrome_counts', (t) => t.startsWith('top:1|card:0|'), 'Pixel 7 post-scroll TopBar tap');

        // Nested CDP tap on chip & toggle (no bubbling, no 450ms double-toggle)
        const nestedMobile = await page.evaluate(() => {
          const feed = document.querySelector('[data-testid="e2e_lazy_feed"]');
          const fr = feed.getBoundingClientRect();
          for (const chip of feed.querySelectorAll('[data-testid^="e2e_lazy_chip_"]')) {
            const cr = chip.getBoundingClientRect();
            if (cr.top >= fr.top + 4 && cr.bottom <= fr.bottom - 4 && cr.width > 0) {
              const idx = chip.getAttribute('data-testid').replace('e2e_lazy_chip_', '');
              const tog = feed.querySelector(`[data-testid="e2e_lazy_toggle_${idx}"]`);
              const tr = tog?.getBoundingClientRect();
              if (tr && tr.top >= fr.top + 4 && tr.bottom <= fr.bottom - 4) {
                return { chipX: cr.left + cr.width / 2, chipY: cr.top + cr.height / 2, togX: tr.left + tr.width / 2, togY: tr.top + tr.height / 2 };
              }
            }
          }
          return null;
        });
        assert.ok(nestedMobile, 'Expected visible nested chip & toggle on Pixel 7');
        await cdpTouchTap(cdp, nestedMobile.chipX, nestedMobile.chipY);
        await waitForText(page, 'e2e_chrome_counts', (t) => t.includes('top:1|card:0|chip:1|tog:0:false|'), 'Pixel 7 nested chip tap');
        await cdpTouchTap(cdp, nestedMobile.togX, nestedMobile.togY);
        await waitForText(page, 'e2e_chrome_counts', (t) => t.includes('top:1|card:0|chip:1|tog:1:true|'), 'Pixel 7 nested toggle tap');
        await page.waitForTimeout(450);
        const mobileCountsHold = await page.locator('[data-testid="e2e_chrome_counts"]').first().textContent();
        assert.ok(mobileCountsHold?.includes('card:0|chip:1|tog:1:true|'), `Pixel 7 toggle double-fired or bubbled: ${mobileCountsHold}`);

        // Horizontal CDP touch drag on LazyRow
        const rowBox = await ensureVisibleByTouchDrag(page, cdp, 'e2e_lazy_row');
        const h0Before = await page.locator('[data-testid="e2e_hitem_0"]').first().boundingBox();
        await cdpTouchDrag(
          cdp,
          rowBox.x + rowBox.width * 0.85,
          rowBox.y + rowBox.height * 0.5,
          rowBox.x + rowBox.width * 0.15,
          rowBox.y + rowBox.height * 0.5,
          12
        );
        await page.waitForTimeout(350);
        const h0AfterLeft = await page.evaluate(() => {
          const el = document.querySelector('[data-testid="e2e_hitem_0"]');
          return el ? el.getBoundingClientRect().left : -9999;
        });
        assert.ok(h0AfterLeft < h0Before.x - 35, `Expected horizontal touch drag on LazyRow (before=${h0Before.x}, after=${h0AfterLeft})`);

        // Synthetic pointercancel recovery (must not leave pointer stuck pressed)
        await ensureVisibleByTouchDrag(page, cdp, 'e2e_chrome_top_btn');
        const topBtnBox2 = await page.locator('[data-testid="e2e_chrome_top_btn"]').first().boundingBox();
        await page.evaluate(({ x, y }) => {
          const vp = document.querySelector('[data-luta-viewport="true"]');
          vp.dispatchEvent(new PointerEvent('pointerdown', { pointerId: 77, pointerType: 'touch', clientX: x, clientY: y, isPrimary: true, bubbles: true }));
          vp.dispatchEvent(new PointerEvent('pointercancel', { pointerId: 77, pointerType: 'touch', clientX: x, clientY: y, isPrimary: true, bubbles: true }));
        }, { x: topBtnBox2.x + 10, y: topBtnBox2.y + 10 });
        await page.waitForTimeout(80);
        await cdpTouchTap(cdp, topBtnBox2.x + topBtnBox2.width / 2, topBtnBox2.y + topBtnBox2.height / 2);
        await waitForText(page, 'e2e_chrome_counts', (t) => t.startsWith('top:2|card:0|'), 'pointercancel recovery tap');

        // 2-finger CDP touch pinch on e2e_multitouch_box
        const mtBox = await ensureVisibleByTouchDrag(page, cdp, 'e2e_multitouch_box');
        await cdpTwoFingerPinch(cdp, mtBox.x + mtBox.width / 2, mtBox.y + mtBox.height / 2);
        await waitForText(
          page,
          'e2e_pointer_telemetry',
          (t) => {
            const m = /maxPts:(\d+)\|type:Touch\|/.exec(t);
            return Boolean(m && Number(m[1]) >= 2);
          },
          '2-finger CDP multi-touch (maxPts >= 2, type:Touch)'
        );

        // No sticky touch hover on e2e_hover_focus_btn
        const hoverBtnBox = await ensureVisibleByTouchDrag(page, cdp, 'e2e_hover_focus_btn');
        await cdpTouchTap(cdp, hoverBtnBox.x + hoverBtnBox.width / 2, hoverBtnBox.y + hoverBtnBox.height / 2);
        await waitForText(page, 'e2e_hover_focus_btn', (t) => t.includes('(1)'), 'Pixel 7 hover button clicked');
        await page.waitForTimeout(120);
        const mobileHoverState = await page.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
        assert.ok(mobileHoverState?.includes('hovered:false|'), `Sticky touch hover detected on Pixel 7: ${mobileHoverState}`);

        assert.deepEqual(pageErrors, [], `Expected 0 pageerrors on Pixel 7: ${pageErrors.join(' | ')}`);
        console.log('[luta-e2e] PASS Suite E1 (Mobile Chromium Pixel 7 CDP touch/scroll/pinch/cancel/hover)');
      } finally {
        await ctx.close().catch(() => {});
      }

      // Suite E3: Hybrid Touch+Mouse+Keyboard (1440x900, hasTouch: true, isMobile: false)
      const hybridOpened = await openTargetPage(browser, url, {
        viewport: { width: 1440, height: 900 },
        hasTouch: true,
        isMobile: false,
        deviceScaleFactor: 2,
      });
      const { context: hCtx, page: hPage, pageErrors: hErrors } = hybridOpened;
      try {
        const hoverBox = await scrollIntoViewByWheel(hPage, 'e2e_hover_focus_btn');
        await hPage.touchscreen.tap(hoverBox.x + hoverBox.width / 2, hoverBox.y + hoverBox.height / 2);
        await waitForText(hPage, 'e2e_hover_focus_btn', (t) => t.includes('(1)'), 'Hybrid touch tap');
        const afterHybridTap = await hPage.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
        assert.ok(afterHybridTap?.includes('hovered:false|') && afterHybridTap?.includes('mode:Touch|'), `Unexpected hybrid state after tap: ${afterHybridTap}`);

        await hPage.mouse.move(hoverBox.x + hoverBox.width / 2, hoverBox.y + hoverBox.height / 2);
        await waitForText(hPage, 'e2e_hover_focus_state', (t) => t.includes('hovered:true|'), 'Hybrid mouse hover after touch');

        const mtBox = await scrollIntoViewByWheel(hPage, 'e2e_multitouch_box');
        await hPage.mouse.click(mtBox.x + mtBox.width / 2, mtBox.y + mtBox.height / 2, { button: 'right' });
        await waitForText(hPage, 'e2e_pointer_telemetry', (t) => t.includes('type:Mouse|btn:Secondary|'), 'Hybrid right-click');

        await hPage.keyboard.press('Tab');
        await waitForText(hPage, 'e2e_hover_focus_state', (t) => t.includes('mode:Keyboard|'), 'Hybrid Tab -> Keyboard mode');
        const vpMode = await hPage.locator('[data-luta-viewport="true"]').getAttribute('data-luta-input-mode');
        assert.equal(vpMode, 'keyboard', `Expected data-luta-input-mode="keyboard", got ${vpMode}`);

        // Wait for Compose BringIntoView scroll triggered by Tab focus before scrolling back to mtBox.
        await hPage.waitForTimeout(260);
        const mtBoxAfterTab = await scrollIntoViewByWheel(hPage, 'e2e_multitouch_box');
        await hPage.touchscreen.tap(mtBoxAfterTab.x + mtBoxAfterTab.width / 2, mtBoxAfterTab.y + mtBoxAfterTab.height / 2);
        await waitForText(hPage, 'e2e_pointer_telemetry', (t) => t.includes('type:Touch|'), 'Hybrid switch back to Touch');
        await waitForText(hPage, 'e2e_hover_focus_state', (t) => t.includes('mode:Touch|'), 'Hybrid Touch mode restored');

        assert.deepEqual(hErrors, [], `Expected 0 pageerrors on Hybrid Chromium: ${hErrors.join(' | ')}`);
        console.log('[luta-e2e] PASS Suite E3 (Hybrid Touch + Mouse + Keyboard 1440x900)');
      } finally {
        await hCtx.close().catch(() => {});
      }

      // Suite E4: PWA Offline Service Worker + Splash Removal + Safe-Area Insets (main & Dialog)
      await runPwaOfflineSuite(browser, outDir, entryFileName, resourcesDir, processedResourcesDir);
    } else if (browserName === 'webkit') {
      // Suite E2: Mobile WebKit (iPhone 14 — iOS touch, transparent tap highlight, < 16px auto-zoom guard)
      const iphone14 = pw.devices['iPhone 14'];
      const opened = await openTargetPage(browser, url, { ...iphone14 });
      const { context: ctx, page, pageErrors } = opened;
      try {
        const iosInit = await page.evaluate(() => {
          const vp = document.querySelector('[data-luta-viewport="true"]');
          const bar = document.querySelector('[data-testid="e2e_bottom_anchor_bar"]');
          return {
            innerHeight: window.innerHeight,
            barBottom: bar?.getBoundingClientRect().bottom ?? null,
            tapHighlight: vp ? getComputedStyle(vp).webkitTapHighlightColor : null,
          };
        });
        assert.ok(
          iosInit.barBottom !== null && iosInit.barBottom <= iosInit.innerHeight + 2,
          `iPhone 14 bottom bar clipped off-screen: ${JSON.stringify(iosInit)}`
        );
        assert.equal(iosInit.tapHighlight, 'rgba(0, 0, 0, 0)', `Expected transparent tap highlight on iPhone 14: ${JSON.stringify(iosInit)}`);

        // Tap single-line input (13.5sp < 16px) -> verify iOS Safari < 16px auto-zoom guard
        const inputBox = await page.locator('[data-testid="e2e_single_input"]').first().boundingBox();
        assert.ok(inputBox, 'Expected e2e_single_input visible on iPhone 14');
        await page.touchscreen.tap(inputBox.x + inputBox.width / 2, inputBox.y + inputBox.height / 2);
        await page.waitForFunction(() => {
          const el = document.activeElement;
          return el && el.tagName === 'INPUT' && el.getAttribute('data-luta-ime') === 'true';
        }, { timeout: 5000 });
        const iosImeCheck = await page.evaluate(() => {
          const el = document.activeElement;
          const cs = getComputedStyle(el);
          return { fontSize: parseFloat(cs.fontSize), transform: cs.transform };
        });
        assert.ok(
          iosImeCheck.fontSize >= 16 && iosImeCheck.transform !== 'none',
          `Expected iOS < 16px auto-zoom guard (fontSize >= 16 + inverse scale), got ${JSON.stringify(iosImeCheck)}`
        );
        await page.keyboard.type('iOS OK');
        await waitForText(page, 'e2e_single_mirror', (t) => t === 'iOS OK', 'iPhone 14 input typing');

        // Scroll to hover button using bidirectional touch pointer drag (handles fling overshoot cleanly)
        const viewport = page.viewportSize() || { width: 390, height: 664 };
        for (let attempt = 0; attempt < 25; attempt++) {
          // Wait for any residual Compose fling decay to finish before reading position.
          await page.evaluate(async () => {
            let last = '';
            let stable = 0;
            const deadline = performance.now() + 900;
            while (performance.now() < deadline && stable < 5) {
              await new Promise((r) => requestAnimationFrame(r));
              const r = document.querySelector('[data-testid="e2e_hover_focus_btn"]')?.getBoundingClientRect();
              const sig = r ? `${r.x.toFixed(1)},${r.y.toFixed(1)}` : '';
              if (sig && sig === last) stable++;
              else { stable = 0; last = sig; }
            }
          });
          const box = await page.locator('[data-testid="e2e_hover_focus_btn"]').first().boundingBox();
          if (box && box.y >= 16 && box.y + box.height <= viewport.height - 64) break;
          const scrollDown = !box || box.y > viewport.height - 64;
          const targetMidY = viewport.height * 0.45;
          const desiredDelta = box ? Math.min(Math.round(viewport.height * 0.36), Math.max(80, Math.round(Math.abs((box.y + box.height / 2) - targetMidY)))) : Math.round(viewport.height * 0.36);
          const x = Math.round(viewport.width * 0.94);
          const y1 = Math.round(scrollDown ? Math.min(viewport.height * 0.78, targetMidY + desiredDelta / 2) : Math.max(viewport.height * 0.22, targetMidY - desiredDelta / 2));
          const y2 = scrollDown ? y1 - desiredDelta : y1 + desiredDelta;
          await page.evaluate(async ({ x, y1, y2 }) => {
            const vp = document.querySelector('[data-luta-viewport="true"]');
            if (!vp) return;
            vp.dispatchEvent(new PointerEvent('pointerdown', { pointerId: 91, pointerType: 'touch', clientX: x, clientY: y1, isPrimary: true, bubbles: true }));
            for (let i = 1; i <= 10; i++) {
              const cy = y1 + ((y2 - y1) * i) / 10;
              vp.dispatchEvent(new PointerEvent('pointermove', { pointerId: 91, pointerType: 'touch', clientX: x, clientY: cy, isPrimary: true, bubbles: true }));
              await new Promise((r) => setTimeout(r, 12));
            }
            // Brief dwell at y2 zeroes VelocityTracker so controlled positioning drags do not overshoot past y < 0.
            await new Promise((r) => setTimeout(r, 90));
            vp.dispatchEvent(new PointerEvent('pointerup', { pointerId: 91, pointerType: 'touch', clientX: x, clientY: y2, isPrimary: true, bubbles: true }));
          }, { x, y1, y2 });
          await page.waitForTimeout(140);
        }
        const hoverBox = await page.locator('[data-testid="e2e_hover_focus_btn"]').first().boundingBox();
        assert.ok(hoverBox && hoverBox.y >= 0 && hoverBox.y + hoverBox.height <= viewport.height, `iPhone 14 hover button not scrolled into view: ${JSON.stringify(hoverBox)}`);
        await page.touchscreen.tap(hoverBox.x + hoverBox.width / 2, hoverBox.y + hoverBox.height / 2);
        await waitForText(page, 'e2e_hover_focus_btn', (t) => t.includes('(1)'), 'iPhone 14 tap button');
        await page.waitForTimeout(120);
        const iosHoverState = await page.locator('[data-testid="e2e_hover_focus_state"]').first().textContent();
        assert.ok(iosHoverState?.includes('hovered:false|'), `Sticky touch hover on iPhone 14: ${iosHoverState}`);

        assert.deepEqual(pageErrors, [], `Expected 0 pageerrors on iPhone 14 WebKit: ${pageErrors.join(' | ')}`);
        console.log('[luta-e2e] PASS Suite E2 (Mobile WebKit iPhone 14 touch + iOS auto-zoom guard)');
      } finally {
        await ctx.close().catch(() => {});
      }
    }
  } finally {
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function runPwaOfflineSuite(browser, devOutDir, devEntryFileName, resourcesDir, processedResourcesDir) {
  const prodDistDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'dist', 'wasmJs', 'productionExecutable');
  const useProd = fs.existsSync(prodDistDir) && fs.existsSync(path.join(prodDistDir, 'index.html'));
  const serveRoot = useProd ? prodDistDir : devOutDir;

  const precacheFiles = ['/'];
  if (useProd) {
    for (const f of fs.readdirSync(prodDistDir)) {
      if (/\.(html|js|mjs|wasm|css|json)$/i.test(f)) precacheFiles.push(`/${f}`);
    }
  } else {
    for (const f of fs.readdirSync(devOutDir)) {
      if (/\.(js|mjs|wasm)$/i.test(f)) precacheFiles.push(`/${f}`);
    }
  }

  const baseHtml = useProd
    ? fs.readFileSync(path.join(prodDistDir, 'index.html'), 'utf8')
    : `<!DOCTYPE html><html><head><meta charset="UTF-8"><title>Luta PWA Test</title></head><body><div id="root"></div><script type="module" src="/${devEntryFileName}"></script></body></html>`;

  const pwaHtml = baseHtml
    .replace(
      /<\/head>/i,
      `<meta name="viewport" content="width=device-width, initial-scale=1.0, viewport-fit=cover"><link rel="manifest" href="/manifest.webmanifest"></head>`
    )
    .replace(
      /<body([^>]*)>/i,
      `<body$1><div data-luta-splash="true" id="luta-splash-probe">Loading PWA...</div>`
    );

  const manifestJson = JSON.stringify({
    name: 'Luta E2E PWA',
    short_name: 'LutaPWA',
    start_url: '/',
    display: 'standalone',
    background_color: '#F8FAFC',
    theme_color: '#4F46E5',
  });

  const swJs = `
const CACHE = 'luta-pwa-e2e-v1';
const ASSETS = ${JSON.stringify(Array.from(new Set(precacheFiles)))};
self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((c) => c.addAll(ASSETS)).then(() => self.skipWaiting()));
});
self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim());
});
self.addEventListener('fetch', (event) => {
  event.respondWith(
    caches.match(event.request).then((hit) => hit || fetch(event.request))
  );
});
`;

  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    res.setHeader('Cache-Control', 'no-cache');
    if (pathname === '/' || pathname === '/index.html') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(pwaHtml);
      return;
    }
    if (pathname === '/manifest.webmanifest') {
      res.writeHead(200, { 'Content-Type': 'application/manifest+json; charset=utf-8' });
      res.end(manifestJson);
      return;
    }
    if (pathname === '/sw.js') {
      res.writeHead(200, { 'Content-Type': 'application/javascript; charset=utf-8', 'Service-Worker-Allowed': '/' });
      res.end(swJs);
      return;
    }
    const roots = useProd ? [serveRoot] : [devOutDir, processedResourcesDir, resourcesDir].filter(Boolean);
    for (const root of roots) {
      const candidate = safeResolve(root, pathname);
      if (candidate && fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
        const ext = path.extname(candidate).toLowerCase();
        res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
        fs.createReadStream(candidate).pipe(res);
        return;
      }
    }
    res.writeHead(404);
    res.end('Not found');
  });

  const url = await new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => resolve(`http://127.0.0.1:${server.address().port}/`));
  });

  const ctx = await browser.newContext({
    viewport: { width: 412, height: 839 },
    hasTouch: true,
    isMobile: true,
    serviceWorkers: 'allow',
  });
  await ctx.addInitScript(() => {
    window.__lutaStrictErrors = true;
  });
  try {
    const page = await ctx.newPage();
    const pageErrors = [];
    page.on('pageerror', (e) => pageErrors.push(e.message || String(e)));

    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });

    // Splash element must auto-remove after first committed layout pass
    const splashCountOnline = await page.locator('[data-luta-splash]').count();
    assert.equal(splashCountOnline, 0, 'Expected [data-luta-splash] to be removed after first Compose frame');

    // Register SW and wait for precache + activation
    await page.evaluate(async () => {
      const reg = await navigator.serviceWorker.register('/sw.js', { scope: '/' });
      await navigator.serviceWorker.ready;
      if (!navigator.serviceWorker.controller && reg.active) {
        await new Promise((resolve) => {
          navigator.serviceWorker.addEventListener('controllerchange', resolve, { once: true });
          setTimeout(resolve, 600);
        });
      }
    });
    await page.reload({ waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
    const controlled = await page.evaluate(() => Boolean(navigator.serviceWorker.controller));
    assert.equal(controlled, true, 'Expected PWA Service Worker to control page before offline reload');

    // Go offline and verify full Wasm reload from Cache API
    await ctx.setOffline(true);
    await page.reload({ waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
    const offlineCheck = await page.evaluate(() => ({
      nodes: document.querySelectorAll('[data-luta-node]').length,
      canvases: document.querySelectorAll('canvas').length,
      splashes: document.querySelectorAll('[data-luta-splash]').length,
    }));
    assert.ok(offlineCheck.nodes > 0 && offlineCheck.canvases === 0 && offlineCheck.splashes === 0, `Offline PWA boot check failed: ${JSON.stringify(offlineCheck)}`);

    // Verify safe-area inset propagation on main screen AND open Dialog while offline
    await page.evaluate(() => {
      document.documentElement.style.setProperty('--cmp-safe-top', '44px');
      window.dispatchEvent(new Event('resize'));
    });
    await waitForText(page, 'e2e_insets_status', (t) => t.startsWith('top:44|content:44|'), 'PWA offline safe-area top=44');
    await clickByTestId(page, 'e2e_open_dialog');
    await page.locator('[data-testid="e2e_dialog_surface"]').waitFor({ state: 'visible', timeout: 5000 });
    await waitForText(page, 'e2e_dialog_meta', (t) => t.startsWith('dialogTop:44|'), 'PWA Dialog safe-area top=44');

    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors in PWA offline mode: ${pageErrors.join(' | ')}`);
    console.log(`[luta-e2e] PASS Suite E4 (PWA Offline Service Worker + Splash Removal + Safe-Area Insets, ${useProd ? 'prod-wasm' : 'dev-wasm'})`);
  } finally {
    await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

async function main() {
  const pw = loadPlaywright();
  const failures = [];
  for (const browserName of BROWSERS) {
    const targets = browserName === 'chromium' ? ['js', 'wasmJs'] : ['wasmJs'];
    let browser = null;
    try {
      browser = await launchBrowser(pw, browserName);
      const complianceByTarget = {};
      for (const target of targets) {
        try {
          await runPlaygroundSuite(browser, target, browserName);
        } catch (err) {
          console.error(`[luta-e2e] FAIL Suite A (${browserName}/${target}):`, err);
          failures.push(`Suite A (${browserName}/${target}): ${err.message || err}`);
        }
        try {
          complianceByTarget[target] = await runInputMatrixSuite(browser, target, browserName);
        } catch (err) {
          console.error(`[luta-e2e] FAIL Suite B (${browserName}/${target}):`, err);
          failures.push(`Suite B (${browserName}/${target}): ${err.message || err}`);
        }
        if (PHASE2) {
          try {
            await runPhase2StarterAndCspSuite(browser, target, browserName);
          } catch (err) {
            console.error(`[luta-e2e] FAIL Suite C (${browserName}/${target}):`, err);
            failures.push(`Suite C (${browserName}/${target}): ${err.message || err}`);
          }
        }
      }

      if (complianceByTarget.js && complianceByTarget.wasmJs) {
        try {
          assert.equal(
            complianceByTarget.js,
            complianceByTarget.wasmJs,
            `Compliance digest mismatch between js (${complianceByTarget.js}) and wasmJs (${complianceByTarget.wasmJs}) on ${browserName}`
          );
        } catch (err) {
          failures.push(`Cross-target compliance parity (${browserName}): ${err.message || err}`);
        }
      }

      if (PROD_WASM) {
        try {
          await runProdWasmComplianceSuite(browser, complianceByTarget.js || complianceByTarget.wasmJs || null, browserName);
        } catch (err) {
          console.error(`[luta-e2e] FAIL Suite D (${browserName}/prod-wasm):`, err);
          failures.push(`Suite D (${browserName}/prod-wasm): ${err.message || err}`);
        }
      }

      if (RUN_MOBILE && (browserName === 'chromium' || browserName === 'webkit')) {
        try {
          await runMobileAndHybridSuite(pw, browser, browserName);
        } catch (err) {
          console.error(`[luta-e2e] FAIL Suite E (${browserName}/mobile-hybrid-pwa):`, err);
          failures.push(`Suite E (${browserName}/mobile-hybrid-pwa): ${err.message || err}`);
        }
      }
    } catch (err) {
      console.error(`[luta-e2e] FAIL Browser launch (${browserName}):`, err);
      failures.push(`Browser (${browserName}): ${err.message || err}`);
    } finally {
      if (browser) await browser.close().catch(() => {});
    }
  }

  if (failures.length > 0) {
    console.error(`[luta-e2e] FAILED (${failures.length} suite failure(s)):\n - ${failures.join('\n - ')}`);
    process.exit(1);
  }
  const summaryParts = ['Suite A', 'Suite B'];
  if (PHASE2) summaryParts.push('Suite C [Phase 2]');
  if (PROD_WASM) summaryParts.push('Suite D [Prod Wasm]');
  if (RUN_MOBILE) summaryParts.push('Suite E [Mobile + Hybrid + PWA]');
  console.log(`[luta-e2e] ALL SUITES PASSED (${summaryParts.join(' + ')} across ${BROWSERS.join(', ')}).`);
}

main().catch((err) => {
  console.error('[luta-e2e] Fatal error:', err);
  process.exit(1);
});
