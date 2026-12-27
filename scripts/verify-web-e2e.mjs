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

function startStaticServer({ outputDir, entryFileName, resourcesDir, processedResourcesDir, cspHeader = null }) {
  const htmlCandidates = [resourcesDir, processedResourcesDir]
    .filter(Boolean)
    .map((d) => path.join(d, 'index.html'))
    .filter((f) => fs.existsSync(f));

  const entryTag = `<script type="module" src="/${entryFileName}"></script>`;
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

async function openTargetPage(browser, url) {
  const context = await browser.newContext({
    viewport: { width: 1280, height: 800 },
    deviceScaleFactor: 1.0,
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

  return { context, page, pageErrors, consoleWarnings };
}

async function clickByTestId(page, testId) {
  const loc = page.locator(`[data-testid="${testId}"]`).first();
  await loc.waitFor({ state: 'attached', timeout: 10000 });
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
    await page.mouse.move(viewport.width / 2, viewport.height / 2);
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
      if (!dlg) return false;
      const r = dlg.getBoundingClientRect();
      const topEl = document.elementFromPoint(r.left + r.width / 2, r.top + r.height / 2);
      return Boolean(topEl && dlg.contains(topEl));
    });
    assert.ok(dialogHit, 'Expected Dialog surface to hit-test above WebElementView');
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
  const entryFileName = resolveEntryFile(outDir, 'web-e2e');

  const { server, url } = await startStaticServer({ outputDir: outDir, entryFileName, resourcesDir, processedResourcesDir });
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

    assert.deepEqual(pageErrors, [], `Expected 0 pageerrors, got: ${pageErrors.join(' | ')}`);
    console.log(`[luta-e2e] PASS Suite B (:tests:web-e2e input matrix + completeness + compliance, ${browserName}/${target})`);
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
  console.log(`[luta-e2e] ALL SUITES PASSED (${summaryParts.join(' + ')} across ${BROWSERS.join(', ')}).`);
}

main().catch((err) => {
  console.error('[luta-e2e] Fatal error:', err);
  process.exit(1);
});
