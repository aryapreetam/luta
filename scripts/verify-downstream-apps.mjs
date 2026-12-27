#!/usr/bin/env node
import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');
const DEFAULT_WORKSPACE = path.resolve(REPO_ROOT, '..');

function readPluginVersion() {
  const propsPath = path.join(REPO_ROOT, 'gradle.properties');
  if (!fs.existsSync(propsPath)) return '0.0.3';
  const match = fs.readFileSync(propsPath, 'utf8').match(/^libVersion=(.+)$/m);
  return match ? match[1].trim() : '0.0.3';
}

function buildAppSpecs(workspaceDir) {
  return [
    {
      name: 'luta-starter',
      dir: path.join(workspaceDir, 'luta-starter'),
      modulePath: ':composeApp',
      moduleDirRel: 'composeApp',
      hasJs: true,
      autoApply: false,
    },
    {
      name: 'compose-material-3-gallery',
      dir: path.join(workspaceDir, 'compose-material-3-gallery'),
      modulePath: ':composeApp',
      moduleDirRel: 'composeApp',
      hasJs: true,
      autoApply: false,
    },
    {
      name: 'now-in-cmp',
      dir: path.join(workspaceDir, 'now-in-cmp'),
      modulePath: ':app:webApp',
      moduleDirRel: path.join('app', 'webApp'),
      hasJs: false,
      autoApply: false,
    },
  ];
}

function printUsage() {
  console.log(`Usage: node scripts/verify-downstream-apps.mjs [options]

Runs Luta local snapshot/plugin verification across external consumer apps without modifying those repositories.

Options:
  --list                     List configured apps, paths, init-scripts, and tasks, then exit 0
  --app <name>               Filter to specific app(s); repeatable or comma-separated
  --core-version <ver>       Target Luta core artifact version (default: libVersion from gradle.properties)
  --workspace-dir <path>     Parent workspace containing repos (default: ${DEFAULT_WORKSPACE})
  --publish                  Run scripts/publish-local-snapshot.sh --version <ver> first
  --skip-parity              Skip verifyWebParity on dual-target apps
  --skip-dist                Skip wasmJsBrowserDistribution + Skiko/size check
  --skip-browser             Skip headless Chromium smoke render on built dist
  -h, --help                 Show this help text`);
}

function parseArgs(argv) {
  const opts = {
    list: false,
    apps: [],
    coreVersion: readPluginVersion(),
    workspaceDir: DEFAULT_WORKSPACE,
    publish: false,
    skipParity: false,
    skipDist: false,
    skipBrowser: false,
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--list') opts.list = true;
    else if (arg === '--publish') opts.publish = true;
    else if (arg === '--skip-parity') opts.skipParity = true;
    else if (arg === '--skip-dist') opts.skipDist = true;
    else if (arg === '--skip-browser') opts.skipBrowser = true;
    else if (arg === '-h' || arg === '--help') {
      printUsage();
      process.exit(0);
    } else if (arg === '--app') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --app');
      opts.apps.push(...val.split(',').map((s) => s.trim()).filter(Boolean));
    } else if (arg === '--core-version') {
      opts.coreVersion = argv[++i] || '';
      if (!opts.coreVersion) throw new Error('Missing value for --core-version');
    } else if (arg === '--workspace-dir') {
      opts.workspaceDir = path.resolve(argv[++i] || '');
    } else {
      throw new Error(`Unknown option: ${arg}`);
    }
  }
  return opts;
}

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
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.json': 'application/json; charset=utf-8',
};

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

  throw new Error('Unable to locate playwright-core or playwright. Run verifyWebParity once or set LUTA_PLAYWRIGHT_PATH.');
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
      .sort((a, b) => (Number(b.split('-').pop()) || 0) - (Number(a.split('-').pop()) || 0));
    for (const dirName of entries) {
      const base = path.join(cacheDir, dirName);
      const bins = [
        path.join(base, 'chrome-headless-shell-mac-arm64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-mac-x64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-linux', 'chrome-headless-shell'),
        path.join(base, 'chrome-linux', 'chrome'),
        path.join(base, 'chrome-mac-arm64', 'Google Chrome for Testing.app', 'Contents', 'MacOS', 'Google Chrome for Testing'),
        path.join(base, 'chrome-mac', 'Chromium.app', 'Contents', 'MacOS', 'Chromium'),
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
  ];
  return systemBins.find((p) => fs.existsSync(p)) || null;
}

async function launchChromium(chromium) {
  const args = ['--no-sandbox', '--disable-dev-shm-usage'];
  try {
    return await chromium.launch({ headless: true, args });
  } catch (err) {
    const fallback = findCachedChromiumExecutable();
    if (fallback) return chromium.launch({ headless: true, executablePath: fallback, args });
    throw err;
  }
}

function findFilesRecursive(rootDir, predicate) {
  const matches = [];
  if (!fs.existsSync(rootDir)) return matches;
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.isFile() && predicate(entry.name, full)) matches.push(full);
    }
  };
  walk(rootDir);
  return matches.sort();
}

function safeResolve(baseDir, reqPath) {
  const base = path.resolve(baseDir);
  const resolved = path.resolve(base, reqPath.replace(/^\/+/, ''));
  if (resolved !== base && !resolved.startsWith(base + path.sep)) return null;
  return resolved;
}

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

async function smokeRenderDist(browser, distDir, screenshotPath) {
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
    server.listen(0, '127.0.0.1', () => resolve(`http://127.0.0.1:${server.address().port}/`));
  });

  let ctx = null;
  try {
    ctx = await browser.newContext({ viewport: { width: 1280, height: 800 }, deviceScaleFactor: 1.0 });
    const page = await ctx.newPage();
    const pageErrors = [];
    const linkageErrors = [];
    const skikoRequests = [];

    page.on('pageerror', (err) => {
      const msg = err.message || String(err);
      pageErrors.push(msg);
      if (/IrLinkageError/i.test(msg)) linkageErrors.push(msg);
    });
    page.on('console', (msg) => {
      if (msg.type() === 'error' && /IrLinkageError/i.test(msg.text())) {
        linkageErrors.push(msg.text());
      }
    });
    page.on('request', (req) => {
      if (isSkikoRuntimeUrl(req.url())) skikoRequests.push(req.url());
    });

    await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.waitForSelector('[data-luta-node]', { timeout: 30000 });
    await page.evaluate(async () => {
      if (document.fonts?.ready) await document.fonts.ready;
      for (let i = 0; i < 10; i++) {
        await new Promise((r) => requestAnimationFrame(r));
      }
    });

    const nodeCount = await page.locator('[data-luta-node]').count();
    const canvasCount = await page.locator('canvas').count();
    assert.ok(nodeCount > 0, `Expected > 0 [data-luta-node] elements, got ${nodeCount}`);
    assert.equal(canvasCount, 0, `Expected 0 <canvas> elements, got ${canvasCount}`);
    assert.deepEqual(skikoRequests, [], `Expected 0 skiko requests, got ${skikoRequests.join(', ')}`);
    assert.deepEqual(linkageErrors, [], `Detected IrLinkageError: ${linkageErrors.join(' | ')}`);
    assert.deepEqual(pageErrors, [], `Detected pageerrors: ${pageErrors.join(' | ')}`);

    fs.mkdirSync(path.dirname(screenshotPath), { recursive: true });
    await page.screenshot({ path: screenshotPath });
    return { nodeCount };
  } finally {
    if (ctx) await ctx.close().catch(() => {});
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((resolve) => server.close(() => resolve()));
  }
}

function runGradle(app, initScript, coreVersion, pluginVersion, taskArgs) {
  const gradlew = path.join(app.dir, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
  if (!fs.existsSync(gradlew)) {
    throw new Error(`Missing Gradle wrapper at ${gradlew}`);
  }
  const args = [
    '--init-script',
    initScript,
    `-Dluta.repoDir=${REPO_ROOT}`,
    `-Dluta.pluginVersion=${pluginVersion}`,
    `-Pluta.coreVersion=${coreVersion}`,
    '--no-configuration-cache',
    ...taskArgs,
  ];
  console.log(`\n[downstream:${app.name}] Running ./gradlew ${args.join(' ')}`);
  const res = spawnSync(gradlew, args, { cwd: app.dir, stdio: 'inherit' });
  if (res.status !== 0) {
    throw new Error(`Gradle failed in ${app.name} for tasks [${taskArgs.join(' ')}] (exit=${res.status})`);
  }
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const pluginVersion = readPluginVersion();
  const allApps = buildAppSpecs(opts.workspaceDir);
  const selected = opts.apps.length === 0
    ? allApps
    : allApps.filter((a) => opts.apps.includes(a.name));

  if (selected.length === 0) {
    throw new Error(`No matching apps for --app ${opts.apps.join(',')}. Valid: ${allApps.map((a) => a.name).join(', ')}`);
  }

  if (opts.list) {
    console.log(`Workspace base: ${opts.workspaceDir}`);
    console.log(`Target coreVersion: ${opts.coreVersion} | pluginVersion: ${pluginVersion}\n`);
    for (const app of selected) {
      const exists = fs.existsSync(app.dir);
      const initName = app.autoApply ? 'luta-auto-apply.init.gradle.kts' : 'luta-local-override.init.gradle.kts';
      const parityTask = app.hasJs ? `${app.modulePath}:verifyWebParity` : 'N/A (wasmJs-only)';
      const distTask = `${app.modulePath}:wasmJsBrowserDistribution`;
      console.log(`- ${app.name} [${exists ? 'FOUND' : 'MISSING'}]`);
      console.log(`    dir:    ${app.dir}`);
      console.log(`    init:   scripts/${initName}`);
      console.log(`    tasks:  parity=${parityTask} | dist=${distTask}`);
    }
    return;
  }

  if (opts.publish) {
    console.log(`[downstream] Publishing local snapshot ${opts.coreVersion} + plugin...`);
    execFileSync(path.join(SCRIPT_DIR, 'publish-local-snapshot.sh'), ['--version', opts.coreVersion], {
      cwd: REPO_ROOT,
      stdio: 'inherit',
    });
  }

  const reportRoot = path.join(REPO_ROOT, 'build', 'reports', 'luta', 'downstream');
  const results = [];
  let browser = null;

  try {
    for (const app of selected) {
      const record = {
        app: app.name,
        parity: app.hasJs ? (opts.skipParity ? 'SKIP' : 'PENDING') : 'N/A',
        dist: opts.skipDist ? 'SKIP' : 'PENDING',
        wasmRawBytes: null,
        wasmGzBytes: null,
        browser: opts.skipBrowser ? 'SKIP' : 'PENDING',
        domNodes: null,
        status: 'PASS',
        error: null,
      };
      try {
        if (!fs.existsSync(app.dir)) {
          throw new Error(`Repository directory does not exist: ${app.dir}`);
        }
        const initScript = path.join(
          SCRIPT_DIR,
          app.autoApply ? 'luta-auto-apply.init.gradle.kts' : 'luta-local-override.init.gradle.kts'
        );

        if (app.hasJs && !opts.skipParity) {
          runGradle(app, initScript, opts.coreVersion, pluginVersion, [`${app.modulePath}:verifyWebParity`]);
          record.parity = 'PASS';
        }

        const distDir = path.join(app.dir, app.moduleDirRel, 'build', 'dist', 'wasmJs', 'productionExecutable');
        if (!opts.skipDist) {
          runGradle(app, initScript, opts.coreVersion, pluginVersion, [`${app.modulePath}:wasmJsBrowserDistribution`]);
          const distRoot = path.join(app.dir, app.moduleDirRel, 'build', 'dist');
          const skikoFiles = findFilesRecursive(distRoot, (name) => name.toLowerCase() === 'skiko.wasm');
          assert.deepEqual(skikoFiles, [], `skiko.wasm leaked into ${app.name}: ${skikoFiles.join(', ')}`);
          const wasmFiles = findFilesRecursive(distDir, (name) => name.endsWith('.wasm'));
          assert.ok(wasmFiles.length > 0, `No .wasm found under ${distDir}`);
          const primaryBytes = fs.readFileSync(wasmFiles[0]);
          record.wasmRawBytes = primaryBytes.length;
          record.wasmGzBytes = zlib.gzipSync(primaryBytes, { level: 9 }).length;
          record.dist = 'PASS';
        }

        if (!opts.skipBrowser) {
          assert.ok(fs.existsSync(distDir), `Production dist missing for browser smoke: ${distDir}`);
          if (!browser) {
            const pw = loadPlaywright();
            browser = await launchChromium(pw.chromium);
          }
          const screenshotPath = path.join(reportRoot, `${app.name}.png`);
          const { nodeCount } = await smokeRenderDist(browser, distDir, screenshotPath);
          record.domNodes = nodeCount;
          record.browser = 'PASS';
        }
      } catch (err) {
        record.status = 'FAIL';
        record.error = err.message || String(err);
        if (record.parity === 'PENDING') record.parity = 'FAIL';
        if (record.dist === 'PENDING') record.dist = 'FAIL';
        if (record.browser === 'PENDING') record.browser = 'FAIL';
        console.error(`[downstream:${app.name}] FAILED: ${record.error}`);
      }
      results.push(record);
    }
  } finally {
    if (browser) await browser.close().catch(() => {});
  }

  console.log('\n=== Downstream Regression Summary ===');
  for (const r of results) {
    const sizeLabel = r.wasmGzBytes != null ? `${(r.wasmRawBytes / 1024).toFixed(1)} KiB raw / ${(r.wasmGzBytes / 1024).toFixed(1)} KiB gz` : '-';
    const domLabel = r.domNodes != null ? `${r.domNodes} nodes` : '-';
    console.log(
      `${r.status} | ${r.app} | parity=${r.parity} | dist=${r.dist} (${sizeLabel}) | browser=${r.browser} (${domLabel})` +
        (r.error ? ` | err=${r.error}` : '')
    );
  }

  if (results.some((r) => r.status !== 'PASS')) {
    process.exit(1);
  }
}

main().catch((err) => {
  console.error('[downstream] Fatal:', err);
  process.exit(1);
});
