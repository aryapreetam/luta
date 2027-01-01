#!/usr/bin/env node
/**
 * Auto-detecting real mobile device verification runner.
 * - If `adb` detects a connected Android device, runs real Chrome for Android checks via
 *   Playwright `_android` over `adb reverse` (zero local Android emulator RAM).
 * - If macOS `xcrun simctl` detects a booted iOS Simulator, opens the live local server URL in
 *   real MobileSafari on the simulator and captures a simulator screenshot for visual verification.
 * - Skips cleanly (exit 0) when neither physical Android nor booted iOS Simulator is attached
 *   so headless Linux CI / devboxes without mobile hardware remain unblocked.
 */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');
const WORKSPACE_ROOT = path.resolve(REPO_ROOT, '..');
const REPORT_DIR = path.join(REPO_ROOT, 'build', 'reports', 'luta', 'real-devices');

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.webp': 'image/webp',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.json': 'application/json; charset=utf-8',
  '.webmanifest': 'application/manifest+json; charset=utf-8',
};

function parseArgs(argv) {
  let distDir = path.join(WORKSPACE_ROOT, 'now-in-cmp', 'app', 'webApp', 'build', 'dist', 'wasmJs', 'productionExecutable');
  let appName = 'now-in-cmp';
  let skipAndroid = false;
  let skipIos = false;
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--dist' && argv[i + 1]) {
      distDir = path.resolve(argv[++i]);
      appName = path.basename(path.resolve(distDir, '..', '..', '..', '..')) || 'app';
    } else if (argv[i] === '--name' && argv[i + 1]) {
      appName = argv[++i];
    } else if (argv[i] === '--skip-android') {
      skipAndroid = true;
    } else if (argv[i] === '--skip-ios') {
      skipIos = true;
    }
  }
  return { distDir, appName, skipAndroid, skipIos };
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
      if (fs.existsSync(pkgJson)) return createRequire(pkgJson)(pkgRoot);
    }
  }
  throw new Error('Playwright not found.');
}

function startDistServer(distDir) {
  const base = path.resolve(distDir);
  let lastAssetSentAt = 0;
  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    res.setHeader('Cache-Control', 'no-cache');
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const candidate = path.resolve(base, rel);
    if ((candidate === base || candidate.startsWith(base + path.sep)) && fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
      const ext = path.extname(candidate).toLowerCase();
      res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
      const stream = fs.createReadStream(candidate);
      stream.on('end', () => {
        if (ext === '.wasm' || ext === '.js' || ext === '.mjs') lastAssetSentAt = Date.now();
      });
      stream.pipe(res);
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });
  return new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => resolve({ server, port: server.address().port, getLastAssetSentAt: () => lastAssetSentAt }));
  });
}

function detectAdbDevice() {
  try {
    const out = execFileSync('adb', ['devices'], { encoding: 'utf8', timeout: 5000 });
    const lines = out.split('\n').map((l) => l.trim()).filter((l) => l && !l.startsWith('List of devices'));
    const ready = lines.find((l) => /\tdevice$/.test(l));
    return ready ? ready.split('\t')[0] : null;
  } catch (_) {
    return null;
  }
}

function detectBootedIosSimulator() {
  if (process.platform !== 'darwin') return null;
  try {
    const out = execFileSync('xcrun', ['simctl', 'list', 'devices', 'booted', '-j'], { encoding: 'utf8', timeout: 10000 });
    const parsed = JSON.parse(out);
    for (const list of Object.values(parsed.devices || {})) {
      const hit = (list || []).find((d) => d.state === 'Booted');
      if (hit) return { udid: hit.udid, name: hit.name };
    }
  } catch (_) {}
  return null;
}

function isAndroidDeviceAwake(serial) {
  try {
    const out = execFileSync('adb', ['-s', serial, 'shell', 'dumpsys', 'power'], { encoding: 'utf8', timeout: 5000 });
    return /mWakefulness=Awake/.test(out);
  } catch (_) {
    return true;
  }
}

function withTimeout(promise, ms, label) {
  return Promise.race([
    promise,
    new Promise((_, reject) => setTimeout(() => reject(new Error(`Timed out after ${ms}ms waiting for ${label}`)), ms)),
  ]);
}

async function verifyOnAndroidDevice(serial, port, appName) {
  if (!isAndroidDeviceAwake(serial)) {
    console.log(`[real-device:android] Device ${serial} screen is asleep/locked (mWakefulness != Awake). Unlock phone to run real Chrome Android verification; skipping Android step.`);
    return { skipped: true, reason: 'device_asleep' };
  }
  console.log(`[real-device:android] Running real Chrome Android verification on ${serial} (${appName})...`);
  execFileSync('adb', ['-s', serial, 'reverse', `tcp:${port}`, `tcp:${port}`], { stdio: 'pipe' });
  // Ensure real Chrome for Android is foregrounded so @chrome_devtools_remote is listening.
  execFileSync(
    'adb',
    ['-s', serial, 'shell', 'am', 'start', '-a', 'android.intent.action.VIEW', '-d', `http://127.0.0.1:${port}/`, 'com.android.chrome'],
    { stdio: 'pipe' }
  );
  await new Promise((r) => setTimeout(r, 2000));
  const cdpPort = 9333 + (port % 400);
  execFileSync('adb', ['-s', serial, 'forward', `tcp:${cdpPort}`, 'localabstract:chrome_devtools_remote'], { stdio: 'pipe' });

  const pw = loadPlaywright();
  let browser = null;
  let page = null;
  try {
    browser = await withTimeout(
      pw.chromium.connectOverCDP(`http://127.0.0.1:${cdpPort}`),
      15000,
      'connectOverCDP(chrome_devtools_remote)'
    );
    const contexts = browser.contexts();
    const context = contexts[0];
    if (!context) {
      throw new Error('Connected to Chrome Android over CDP but found 0 browser contexts');
    }
    const targetPrefix = `http://127.0.0.1:${port}`;
    page = context.pages().find((p) => p.url().startsWith(targetPrefix)) || await context.newPage();
    const pageErrors = [];
    page.on('pageerror', (e) => pageErrors.push(e.message || String(e)));

    if (!page.url().startsWith(targetPrefix)) {
      await page.goto(`http://127.0.0.1:${port}/`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    }
    await page.bringToFront();
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
    if (appName === 'now-in-cmp') {
      await page.waitForSelector(
        '[data-testid="forYou:topicSelection"] [data-luta-clickable="true"], [data-testid^="newsResourceCard:"]',
        { timeout: 25000 }
      );
    }
    await page.waitForTimeout(800);

    const metrics = await page.evaluate(() => {
      const vp = document.querySelector('[data-luta-viewport="true"]');
      const vpRect = vp?.getBoundingClientRect();
      const navItems = Array.from(document.querySelectorAll('[data-testid="NiaNavItem"], [data-testid="e2e_bottom_anchor_bar"]'));
      const navBottoms = navItems.map((el) => el.getBoundingClientRect().bottom);
      const tapHighlight = vp ? getComputedStyle(vp).webkitTapHighlightColor : '';
      return {
        innerWidth: window.innerWidth,
        innerHeight: window.innerHeight,
        vpHeight: vpRect?.height ?? 0,
        nodeCount: document.querySelectorAll('[data-luta-node]').length,
        canvasCount: document.querySelectorAll('canvas').length,
        navCount: navItems.length,
        maxNavBottom: navBottoms.length ? Math.max(...navBottoms) : null,
        tapHighlight,
      };
    });
    console.log(`[real-device:android] Initial metrics: ${JSON.stringify(metrics)}`);
    assert.ok(metrics.nodeCount > 0, 'Expected DOM nodes on Android Chrome');
    assert.equal(metrics.canvasCount, 0, 'Expected 0 <canvas> on Android Chrome');
    assert.ok(Math.abs(metrics.vpHeight - metrics.innerHeight) <= 4, `Viewport height (${metrics.vpHeight}) diverged from innerHeight (${metrics.innerHeight})`);
    if (metrics.maxNavBottom !== null) {
      assert.ok(metrics.maxNavBottom <= metrics.innerHeight + 2, `Bottom nav bar clipped off-screen: bottom=${metrics.maxNavBottom} > innerHeight=${metrics.innerHeight}`);
    }
    assert.equal(metrics.tapHighlight, 'rgba(0, 0, 0, 0)', `Expected transparent tap highlight, got ${metrics.tapHighlight}`);

    // If now-in-cmp starts on fresh onboarding topic grid, tap first topic via real hardware adb tap to populate feed cards
    const wmSize = execFileSync('adb', ['-s', serial, 'shell', 'wm', 'size'], { encoding: 'utf8' });
    const sizeMatch = /(\d+)x(\d+)/.exec(wmSize);
    const physW = sizeMatch ? Number(sizeMatch[1]) : 1080;
    const physH = sizeMatch ? Number(sizeMatch[2]) : 2400;

    const topicGrid = page.locator('[data-testid="forYou:topicSelection"]').first();
    if ((await topicGrid.count()) > 0 && (await page.locator('[data-testid^="newsResourceCard:"]').count()) === 0) {
      const cdp = await context.newCDPSession(page);
      const tapCss = async (x, y, id) => {
        await cdp.send('Input.dispatchTouchEvent', {
          type: 'touchStart',
          touchPoints: [{ x: Math.round(x), y: Math.round(y), radiusX: 6, radiusY: 6, force: 1, id }],
        });
        await new Promise((r) => setTimeout(r, 45));
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
      };
      // Prefer "Compose" (which has multiple feed cards), fallback to first topic chip.
      const composeChip = topicGrid.locator('[data-luta-clickable="true"]').filter({ hasText: 'Compose' }).first();
      const targetChip = (await composeChip.count()) > 0
        ? composeChip
        : topicGrid.locator('[data-luta-clickable="true"]').first();
      const chipBox = await targetChip.boundingBox();
      if (chipBox) {
        await tapCss(chipBox.x + chipBox.width * 0.3, chipBox.y + chipBox.height * 0.5, 1);
        await page.waitForTimeout(700);
        const sel = await targetChip.getAttribute('aria-selected');
        assert.equal(sel, 'true', `Expected tapped topic chip aria-selected="true", got ${sel}`);
        // Tap "Done" button to dismiss onboarding and expose full news feed.
        const doneBtn = page.locator('button', { hasText: 'Done' }).first();
        if ((await doneBtn.count()) > 0) {
          const db = await doneBtn.boundingBox();
          if (db) {
            await tapCss(db.x + db.width / 2, db.y + db.height / 2, 2);
            await page.waitForTimeout(700);
          }
        }
        await page.waitForSelector('[data-testid^="newsResourceCard:"]', { timeout: 35000 });
        await page.waitForTimeout(900);
      }
    }

    const assertAndroidCardsVisible = async (label) => {
      if (appName !== 'now-in-cmp') return;
      const report = await page.evaluate(() => {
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
        const cards = Array.from(document.querySelectorAll('[data-testid^="newsResourceCard:"]'))
          .map((el) => {
            const r = el.getBoundingClientRect();
            return { id: el.getAttribute('data-testid'), top: Math.round(r.top), bottom: Math.round(r.bottom), height: Math.round(r.height), opacity: effectiveOpacity(el) };
          })
          .filter((c) => c.height > 20 && c.bottom > 0 && c.top < window.innerHeight)
          .sort((a, b) => a.top - b.top);
        return {
          inViewport: cards.length,
          invisible: cards.filter((c) => c.opacity < 0.95),
          visible: cards.filter((c) => c.opacity >= 0.95).length,
          cards: cards.slice(0, 4),
        };
      });
      console.log(`[real-device:android] Card visibility (${label}): ${JSON.stringify(report)}`);
      assert.ok(report.inViewport > 0 && report.visible > 0, `Expected visible feed card on Android Chrome (${label}): ${JSON.stringify(report)}`);
      assert.deepEqual(report.invisible, [], `Found invisible (opacity<0.95) feed card on Android Chrome (${label}): ${JSON.stringify(report)}`);
    };

    // Assert pre-scroll card opacity=1 AND capture pre-scroll screenshot on real phone
    await assertAndroidCardsVisible('pre-scroll');
    fs.mkdirSync(REPORT_DIR, { recursive: true });
    const preShot = path.join(REPORT_DIR, `android-${appName}-initial.png`);
    fs.writeFileSync(preShot, execFileSync('adb', ['-s', serial, 'exec-out', 'screencap', '-p'], { maxBuffer: 25 * 1024 * 1024 }));

    // Perform real Android hardware touch swipe via adb input swipe (exercises real Android compositor!)
    const beforeCard = await page.evaluate(() => {
      const card = document.querySelector('[data-testid^="newsResourceCard:"], [data-testid="e2e_lazy_card_0"]');
      return card ? { id: card.getAttribute('data-testid'), top: card.getBoundingClientRect().top } : null;
    });
    execFileSync('adb', ['-s', serial, 'shell', 'input', 'swipe', String(Math.round(physW * 0.5)), String(Math.round(physH * 0.68)), String(Math.round(physW * 0.5)), String(Math.round(physH * 0.28)), '260']);
    await page.waitForTimeout(900);
    const afterCardY = await page.evaluate((id) => {
      if (!id) return null;
      const card = document.querySelector(`[data-testid="${id}"]`);
      return card ? card.getBoundingClientRect().top : -9999;
    }, beforeCard?.id || null);
    console.log(`[real-device:android] Hardware swipe card (${beforeCard?.id}) top: ${beforeCard?.top} -> ${afterCardY}`);
    if (beforeCard && afterCardY !== null) {
      assert.ok(afterCardY < beforeCard.top - 20, `Expected real Android touch swipe to scroll feed (before=${beforeCard.top}, after=${afterCardY})`);
    }
    await assertAndroidCardsVisible('post-scroll');

    // Post-scroll tap on TopAppBar Settings button on real Chrome Android (verifies clip-aware isInLayer)
    const settingsBtn = page.locator('[aria-label="Settings"]').first();
    if ((await settingsBtn.count()) > 0) {
      const sb = await settingsBtn.boundingBox();
      if (sb) {
        const cdp = await context.newCDPSession(page);
        await cdp.send('Input.dispatchTouchEvent', {
          type: 'touchStart',
          touchPoints: [{ x: Math.round(sb.x + sb.width / 2), y: Math.round(sb.y + sb.height / 2), radiusX: 6, radiusY: 6, force: 1, id: 2 }],
        });
        await new Promise((r) => setTimeout(r, 40));
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
        await page.locator('[data-luta-overlay="dialog"]').waitFor({ state: 'visible', timeout: 5000 });
        // Dismiss dialog on backdrop click-up
        await cdp.send('Input.dispatchTouchEvent', {
          type: 'touchStart',
          touchPoints: [{ x: 14, y: 14, radiusX: 6, radiusY: 6, force: 1, id: 3 }],
        });
        await new Promise((r) => setTimeout(r, 40));
        await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
        await page.locator('[data-luta-overlay="dialog"]').waitFor({ state: 'detached', timeout: 5000 });
        console.log('[real-device:android] Post-scroll Settings Dialog open + backdrop click-up dismiss PASS');
      }
    }

    // Returning-user reload on real Android Chrome: cards must appear at opacity=1 without scrolling
    if (appName === 'now-in-cmp') {
      await page.reload({ waitUntil: 'domcontentloaded', timeout: 30000 });
      await page.waitForSelector('[data-testid^="newsResourceCard:"]', { timeout: 35000 });
      await page.waitForTimeout(1000);
      await assertAndroidCardsVisible('returning-user-reload');
    }

    assert.deepEqual(pageErrors, [], `Android Chrome pageerrors: ${pageErrors.join(' | ')}`);

    fs.mkdirSync(REPORT_DIR, { recursive: true });
    const shot = path.join(REPORT_DIR, `android-${appName}.png`);
    const devicePng = execFileSync('adb', ['-s', serial, 'exec-out', 'screencap', '-p'], { maxBuffer: 25 * 1024 * 1024 });
    fs.writeFileSync(shot, devicePng);
    console.log(`[real-device:android] PASS (${appName}). Device screenshot: ${shot}`);
  } finally {
    if (page) await page.close().catch(() => {});
    if (browser) await browser.close().catch(() => {});
    try { execFileSync('adb', ['-s', serial, 'forward', '--remove', `tcp:${cdpPort}`], { stdio: 'pipe' }); } catch (_) {}
    try { execFileSync('adb', ['-s', serial, 'reverse', '--remove', `tcp:${port}`], { stdio: 'pipe' }); } catch (_) {}
  }
}

async function verifyOnIosSimulator(sim, port, appName, getLastAssetSentAt) {
  console.log(`[real-device:ios] Opening http://127.0.0.1:${port}/ on booted iOS Simulator (${sim.name})...`);
  execFileSync('xcrun', ['simctl', 'openurl', sim.udid, `http://127.0.0.1:${port}/`], { stdio: 'pipe' });
  const deadline = Date.now() + 18000;
  while (Date.now() < deadline) {
    await new Promise((r) => setTimeout(r, 500));
    const last = getLastAssetSentAt();
    if (last > 0 && Date.now() - last >= 4500) break;
  }
  fs.mkdirSync(REPORT_DIR, { recursive: true });
  const shot = path.join(REPORT_DIR, `ios-sim-${appName}.png`);
  execFileSync('xcrun', ['simctl', 'io', sim.udid, 'screenshot', shot], { stdio: 'pipe' });
  console.log(`[real-device:ios] Captured real MobileSafari screenshot on ${sim.name}: ${shot}`);
}

async function main() {
  const { distDir, appName, skipAndroid, skipIos } = parseArgs(process.argv.slice(2));
  if (!fs.existsSync(distDir)) {
    console.log(`[real-device] Dist directory missing (${distDir}); skipping.`);
    return;
  }
  const adbSerial = skipAndroid ? null : detectAdbDevice();
  const iosSim = skipIos ? null : detectBootedIosSimulator();
  if (!adbSerial && !iosSim) {
    console.log('[real-device] No connected adb Android device or booted iOS Simulator detected. Skipping cleanly (Tier 1 headless mobile Playwright covers CI).');
    return;
  }
  const { server, port, getLastAssetSentAt } = await startDistServer(distDir);
  try {
    if (adbSerial) {
      await verifyOnAndroidDevice(adbSerial, port, appName);
    } else {
      console.log('[real-device:android] No adb device attached; skipping.');
    }
    if (iosSim) {
      await verifyOnIosSimulator(iosSim, port, appName, getLastAssetSentAt);
    } else {
      console.log('[real-device:ios] No booted iOS Simulator detected; skipping.');
    }
  } finally {
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((r) => server.close(() => r()));
  }
}

main().catch((err) => {
  console.error('[real-device] FAILED:', err);
  process.exit(1);
});
