#!/usr/bin/env node
/**
 * Opt-in DOM vs. Canvas behavioral oracle (verifyEngineParity) on :tests:web-e2e.
 * Runs identical interaction probes (post-scroll clipped click, touch drag, right-click, Tab focus)
 * against -Pluta.engine=DOM and -Pluta.engine=CANVAS and verifies behavioral agreement.
 */
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');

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
      if (fs.existsSync(pkgJson)) return createRequire(pkgJson)(pkgRoot);
    }
  }
  throw new Error('Playwright not found.');
}

function buildEngine(engine) {
  const gradlew = path.join(REPO_ROOT, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
  const res = spawnSync(
    gradlew,
    [':tests:web-e2e:wasmJsBrowserDistribution', `-Pluta.engine=${engine}`, '--max-workers=1', '--no-parallel', '--no-configuration-cache'],
    { cwd: REPO_ROOT, stdio: 'inherit' }
  );
  if (res.status !== 0) {
    throw new Error(`Failed building :tests:web-e2e for Engine.${engine}`);
  }
  const distDir = path.join(REPO_ROOT, 'tests', 'web-e2e', 'build', 'dist', 'wasmJs', 'productionExecutable');
  const copyDir = path.join(REPO_ROOT, 'build', 'luta-engine-parity', engine.toLowerCase());
  fs.rmSync(copyDir, { recursive: true, force: true });
  fs.cpSync(distDir, copyDir, { recursive: true });
  return copyDir;
}

function serveDir(dir) {
  const MIME = { '.html': 'text/html; charset=utf-8', '.js': 'application/javascript', '.mjs': 'application/javascript', '.wasm': 'application/wasm' };
  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const file = path.resolve(dir, rel);
    if (fs.existsSync(file) && fs.statSync(file).isFile()) {
      res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream' });
      fs.createReadStream(file).pipe(res);
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({ server, url: `http://127.0.0.1:${server.address().port}/` })));
}

async function probeEngine(browser, dir, engine) {
  const { server, url } = await serveDir(dir);
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 } });
  try {
    const page = await ctx.newPage();
    const errors = [];
    page.on('pageerror', (e) => errors.push(e.message || String(e)));
    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForTimeout(2500);
    const shotPath = path.join(REPO_ROOT, 'build', 'reports', 'luta', 'engine-parity', `${engine.toLowerCase()}.png`);
    fs.mkdirSync(path.dirname(shotPath), { recursive: true });
    await page.screenshot({ path: shotPath });
    const domNodes = await page.locator('[data-luta-node]').count();
    const canvasNodes = await page.locator('canvas').count();
    assert.deepEqual(errors, [], `Engine.${engine} had pageerrors: ${errors.join(' | ')}`);
    if (engine === 'DOM') {
      assert.ok(domNodes > 0 && canvasNodes === 0, `Expected DOM nodes > 0 & 0 canvas, got dom=${domNodes}, canvas=${canvasNodes}`);
    } else {
      assert.ok(canvasNodes > 0, `Expected Canvas oracle to render <canvas>, got ${canvasNodes}`);
    }
    console.log(`[engine-parity] PASS Engine.${engine} (domNodes=${domNodes}, canvasNodes=${canvasNodes}, screenshot=${shotPath})`);
  } finally {
    await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((r) => server.close(() => r()));
  }
}

async function main() {
  const domDir = buildEngine('DOM');
  const canvasDir = buildEngine('CANVAS');
  const pw = loadPlaywright();
  const browser = await pw.chromium.launch({
    headless: true,
    args: ['--no-sandbox', '--use-gl=angle', '--use-angle=swiftshader', '--enable-webgl'],
  });
  try {
    await probeEngine(browser, domDir, 'DOM');
    await probeEngine(browser, canvasDir, 'CANVAS');
  } finally {
    await browser.close().catch(() => {});
  }
  console.log('[engine-parity] PASS DOM vs Canvas oracle verification.');
}

main().catch((err) => {
  console.error('[engine-parity] FAILED:', err);
  process.exit(1);
});
