/**
 * Shared Dual-Engine Builder & Cache for DOM (-Pluta.engine=DOM) vs. Canvas (-Pluta.engine=CANVAS)
 * parity verification and live split-screen inspection.
 */
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';

const LIB_DIR = path.dirname(fileURLToPath(import.meta.url));
export const REPO_ROOT = path.resolve(LIB_DIR, '..', '..');
export const DEFAULT_WORKSPACE_DIR = path.resolve(REPO_ROOT, '..');

export const MIME_TYPES = {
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
  '.db': 'application/octet-stream',
};

export function readRepoLibVersion() {
  const propsPath = path.join(REPO_ROOT, 'gradle.properties');
  if (!fs.existsSync(propsPath)) return '0.1.2-SNAPSHOT';
  const match = fs.readFileSync(propsPath, 'utf8').match(/^libVersion=(.+)$/m);
  return match ? match[1].trim() : '0.1.2-SNAPSHOT';
}

export function resolveAppSpec(appName, opts = {}) {
  const workspaceDir = opts.workspaceDir || DEFAULT_WORKSPACE_DIR;
  if (opts.projectDir && opts.modulePath) {
    const projectDir = path.resolve(opts.projectDir);
    const modPath = opts.modulePath.startsWith(':') ? opts.modulePath : `:${opts.modulePath}`;
    const modDirRel = modPath.replace(/^:/, '').split(':').join(path.sep);
    const name = appName || path.basename(projectDir);
    const inRepo = projectDir === REPO_ROOT;
    return {
      name,
      projectDir,
      modulePath: modPath,
      moduleDirRel: modDirRel,
      inRepo,
    };
  }

  const builtin = {
    'web-e2e': {
      name: 'web-e2e',
      projectDir: REPO_ROOT,
      modulePath: ':tests:web-e2e',
      moduleDirRel: path.join('tests', 'web-e2e'),
      inRepo: true,
    },
    playground: {
      name: 'playground',
      projectDir: REPO_ROOT,
      modulePath: ':samples:playground',
      moduleDirRel: path.join('samples', 'playground'),
      inRepo: true,
    },
    starter: {
      name: 'starter',
      projectDir: REPO_ROOT,
      modulePath: ':samples:starter',
      moduleDirRel: path.join('samples', 'starter'),
      inRepo: true,
    },
    'now-in-cmp': {
      name: 'now-in-cmp',
      projectDir: path.join(workspaceDir, 'now-in-cmp'),
      modulePath: ':app:webApp',
      moduleDirRel: path.join('app', 'webApp'),
      inRepo: false,
    },
    'compose-material-3-gallery': {
      name: 'compose-material-3-gallery',
      projectDir: path.join(workspaceDir, 'compose-material-3-gallery'),
      modulePath: ':composeApp',
      moduleDirRel: 'composeApp',
      inRepo: false,
    },
    'luta-starter': {
      name: 'luta-starter',
      projectDir: path.join(workspaceDir, 'luta-starter'),
      modulePath: ':composeApp',
      moduleDirRel: 'composeApp',
      inRepo: false,
    },
  };

  const spec = builtin[appName];
  if (!spec) {
    throw new Error(
      `Unknown app '${appName}'. Known apps: ${Object.keys(builtin).join(', ')} (or pass --project-dir <path> --module <gradlePath>).`
    );
  }
  return spec;
}

export function isSkikoArtifactName(fileName) {
  const lower = String(fileName || '').toLowerCase();
  return (
    lower === 'skiko.wasm' ||
    lower === 'skiko.mjs' ||
    lower === 'skikod8.mjs' ||
    lower === 'js-reexport-symbols.mjs' ||
    /^skiko[\w.-]*\.wasm$/.test(lower)
  );
}

export function isSkikoRuntimeUrl(url) {
  let pathname = String(url || '');
  try {
    pathname = new URL(pathname, 'http://127.0.0.1').pathname;
  } catch (_) {}
  const base = path.posix.basename(pathname).toLowerCase();
  return isSkikoArtifactName(base);
}

function collectFilesRecursive(rootDir) {
  const results = [];
  if (!fs.existsSync(rootDir)) return results;
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.isFile()) results.push(full);
    }
  };
  walk(rootDir);
  return results.sort();
}

export function isSkikoWasmBuffer(buf) {
  if (!buf || buf.length < 8) return false;
  try {
    const mod = new WebAssembly.Module(buf);
    const exportsList = WebAssembly.Module.exports(mod);
    return exportsList.some((e) => e.name.startsWith('org_jetbrains_skia_') || e.name.startsWith('org_jetbrains_skiko_'));
  } catch (_) {
    return buf.includes('org_jetbrains_skia_');
  }
}

export function measureDistributionBytes(distDir) {
  const files = collectFilesRecursive(distDir);
  let rawBytes = 0;
  let gzipBytes = 0;
  let wasmRawBytes = 0;
  let wasmGzipBytes = 0;
  let skikoBytes = 0;
  let filesCount = 0;
  const skikoFiles = [];

  for (const filePath of files) {
    const base = path.basename(filePath);
    if (base.endsWith('.map')) continue;
    const buf = fs.readFileSync(filePath);
    const gz = zlib.gzipSync(buf, { level: 9 }).length;
    filesCount++;
    rawBytes += buf.length;
    gzipBytes += gz;
    let isSkiko = isSkikoArtifactName(base);
    if (base.endsWith('.wasm')) {
      wasmRawBytes += buf.length;
      wasmGzipBytes += gz;
      if (!isSkiko && isSkikoWasmBuffer(buf)) {
        isSkiko = true;
      }
    }
    if (isSkiko) {
      skikoBytes += buf.length;
      skikoFiles.push(path.relative(distDir, filePath));
    }
  }

  return {
    rawBytes,
    gzipBytes,
    wasmRawBytes,
    wasmGzipBytes,
    skikoBytes,
    skikoFiles,
    filesCount,
  };
}

function buildSingleEngine(spec, engine, opts) {
  if (!fs.existsSync(spec.projectDir)) {
    throw new Error(`Project directory not found for '${spec.name}': ${spec.projectDir}`);
  }
  const gradlew = path.join(spec.projectDir, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
  if (!fs.existsSync(gradlew)) {
    throw new Error(`Gradle wrapper not found at ${gradlew}`);
  }

  const task = `${spec.modulePath}:wasmJsBrowserDistribution`;
  const args = [task, `-Pluta.engine=${engine}`, '--max-workers=1', '--no-parallel', '--no-configuration-cache'];

  if (!spec.inRepo && opts.coreVersion) {
    const initScript = path.join(REPO_ROOT, 'scripts', 'luta-local-override.init.gradle.kts');
    args.push('-I', initScript, `-Dluta.repoDir=${REPO_ROOT}`, `-Pluta.coreVersion=${opts.coreVersion}`);
  } else if (spec.inRepo && opts.coreVersion) {
    args.push(`-Pluta.coreVersion=${opts.coreVersion}`);
  }

  console.log(`[dual-engine] Building ${spec.name} (${task}, Engine.${engine})...`);
  const res = spawnSync(gradlew, args, {
    cwd: spec.projectDir,
    stdio: 'inherit',
    env: { ...process.env },
  });
  if (res.status !== 0) {
    throw new Error(`Gradle build failed for ${spec.name} (${task}, Engine.${engine}) with exit ${res.status}`);
  }

  const distDir = path.join(spec.projectDir, spec.moduleDirRel, 'build', 'dist', 'wasmJs', 'productionExecutable');
  if (!fs.existsSync(distDir)) {
    throw new Error(`Expected production dist directory not found: ${distDir}`);
  }
  return distDir;
}

export function buildOrLoadDualEngine(spec, opts = {}) {
  const cacheRoot = path.join(REPO_ROOT, 'build', 'luta-compare', spec.name);
  const domDir = path.join(cacheRoot, 'dom');
  const canvasDir = path.join(cacheRoot, 'canvas');
  const manifestPath = path.join(cacheRoot, 'manifest.json');

  if (opts.noBuild) {
    if (!fs.existsSync(domDir) || !fs.existsSync(canvasDir)) {
      throw new Error(
        `--no-build requested for '${spec.name}', but cached outputs are missing in ${cacheRoot}. Run without --no-build first.`
      );
    }
    const domMetrics = measureDistributionBytes(domDir);
    const canvasMetrics = measureDistributionBytes(canvasDir);
    assert.equal(
      domMetrics.skikoBytes,
      0,
      `[${spec.name}] Cached DOM build violates Zero-Skiko invariant (${domMetrics.skikoFiles.join(', ')})`
    );
    assert.ok(
      canvasMetrics.skikoBytes > 0,
      `[${spec.name}] Cached CANVAS build has 0 B Skiko — expected real Skiko Canvas baseline.`
    );
    const manifest = fs.existsSync(manifestPath)
      ? JSON.parse(fs.readFileSync(manifestPath, 'utf8'))
      : {
          app: spec.name,
          projectDir: spec.projectDir,
          modulePath: spec.modulePath,
          coreVersion: opts.coreVersion || readRepoLibVersion(),
          builtAt: new Date().toISOString(),
        };
    manifest.dom = domMetrics;
    manifest.canvas = canvasMetrics;
    return { cacheRoot, domDir, canvasDir, manifestPath, manifest };
  }

  fs.mkdirSync(cacheRoot, { recursive: true });

  // Build CANVAS first, then DOM last so the project's live build/dist/ stays on Engine.DOM.
  const builtCanvasDist = buildSingleEngine(spec, 'CANVAS', opts);
  fs.rmSync(canvasDir, { recursive: true, force: true });
  fs.cpSync(builtCanvasDist, canvasDir, { recursive: true });

  const builtDomDist = buildSingleEngine(spec, 'DOM', opts);
  fs.rmSync(domDir, { recursive: true, force: true });
  fs.cpSync(builtDomDist, domDir, { recursive: true });

  const domMetrics = measureDistributionBytes(domDir);
  const canvasMetrics = measureDistributionBytes(canvasDir);

  assert.equal(
    domMetrics.skikoBytes,
    0,
    `[${spec.name}] DOM build violated Zero-Skiko invariant! Found: ${domMetrics.skikoFiles.join(', ')}`
  );
  assert.ok(
    canvasMetrics.skikoBytes > 0,
    `[${spec.name}] CANVAS baseline build has 0 B Skiko — verify -Pluta.engine=CANVAS is respected.`
  );

  const manifest = {
    app: spec.name,
    projectDir: spec.projectDir,
    modulePath: spec.modulePath,
    coreVersion: opts.coreVersion || readRepoLibVersion(),
    builtAt: new Date().toISOString(),
    dom: domMetrics,
    canvas: canvasMetrics,
  };
  fs.writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + '\n', 'utf8');
  console.log(
    `[dual-engine] Cached ${spec.name}: DOM=${domMetrics.gzipBytes} B gz (skiko=${domMetrics.skikoBytes} B) vs CANVAS=${canvasMetrics.gzipBytes} B gz (skiko=${canvasMetrics.skikoBytes} B raw)`
  );
  return { cacheRoot, domDir, canvasDir, manifestPath, manifest };
}

export function loadPlaywright() {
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
  throw new Error('Playwright not found. Run `./gradlew :samples:starter:verifyWebParity` once or set LUTA_PLAYWRIGHT_PATH.');
}

export function findCachedChromiumExecutable() {
  const home = os.homedir();
  const cacheDirs = [
    path.join(home, 'Library', 'Caches', 'ms-playwright'),
    path.join(home, '.cache', 'ms-playwright'),
    process.env.LOCALAPPDATA ? path.join(process.env.LOCALAPPDATA, 'ms-playwright') : null,
  ].filter(Boolean);

  for (const cacheDir of cacheDirs) {
    if (!fs.existsSync(cacheDir)) continue;
    const entries = fs
      .readdirSync(cacheDir)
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
  ];
  return systemBins.find((p) => fs.existsSync(p)) || null;
}

export async function launchChromium(chromium, opts = {}) {
  const headless = !opts.headed;
  const args = [
    '--no-sandbox',
    '--disable-dev-shm-usage',
    ...(headless ? ['--use-gl=angle', '--use-angle=swiftshader', '--enable-webgl'] : []),
  ];
  if (process.env.LUTA_CHROME_EXECUTABLE && fs.existsSync(process.env.LUTA_CHROME_EXECUTABLE)) {
    return chromium.launch({ headless, executablePath: process.env.LUTA_CHROME_EXECUTABLE, args });
  }
  try {
    return await chromium.launch({ headless, args });
  } catch (err) {
    const fallback = findCachedChromiumExecutable();
    if (fallback) {
      return chromium.launch({ headless, executablePath: fallback, args });
    }
    throw err;
  }
}

function safeResolve(baseDir, reqPath) {
  const base = path.resolve(baseDir);
  const resolved = path.resolve(base, reqPath.replace(/^\/+/, ''));
  if (resolved !== base && !resolved.startsWith(base + path.sep)) return null;
  return resolved;
}

export function startStaticServer(dir, opts = {}) {
  const port = typeof opts.port === 'number' ? opts.port : 0;
  const injectBeforeBodyEnd = opts.injectHtml || '';
  const coopCoep = opts.coopCoep !== false;

  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const file = safeResolve(dir, rel);

    if (coopCoep) {
      res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
      res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    }
    res.setHeader('Cross-Origin-Resource-Policy', 'cross-origin');
    res.setHeader('Cache-Control', 'no-cache');

    if (file && fs.existsSync(file) && fs.statSync(file).isFile()) {
      const ext = path.extname(file).toLowerCase();
      if (ext === '.html' && injectBeforeBodyEnd) {
        let html = fs.readFileSync(file, 'utf8');
        if (/<\/body>/i.test(html)) {
          html = html.replace(/<\/body>/i, `${injectBeforeBodyEnd}\n</body>`);
        } else {
          html += `\n${injectBeforeBodyEnd}`;
        }
        res.writeHead(200, { 'Content-Type': MIME_TYPES['.html'] });
        res.end(html);
        return;
      }
      res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
      fs.createReadStream(file).pipe(res);
      return;
    }

    res.writeHead(404);
    res.end('Not found');
  });

  return new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(port, '127.0.0.1', () => {
      const addr = server.address();
      resolve({
        server,
        port: addr.port,
        url: `http://127.0.0.1:${addr.port}/`,
        close: async () => {
          try {
            server.closeAllConnections?.();
          } catch (_) {}
          await new Promise((r) => server.close(() => r()));
        },
      });
    });
  });
}
