#!/usr/bin/env node
/**
 * Reproducible Release Benchmark Runner (Engine.DOM vs. Engine.CANVAS).
 *
 * Builds and measures shipped .wasm + .js code payloads (gzip level 6, excluding .js.map
 * and shared composeResources/) across the 5 benchmark apps documented in
 * docs/reference/benchmarks.md, verifying 0 B skiko.wasm on every DOM build.
 *
 * Optional --lighthouse mode serves each build over local HTTP/1.1 gzip and runs
 * Lighthouse 12.6.1 Desktop & Mobile audits.
 *
 * Usage:
 *   node scripts/run-release-benchmarks.mjs --list
 *   node scripts/run-release-benchmarks.mjs --app starter,playground
 *   node scripts/run-release-benchmarks.mjs [--core-version 0.1.2-SNAPSHOT] [--skip-build] [--lighthouse]
 */
import assert from 'node:assert/strict';
import { execFileSync, spawnSync } from 'node:child_process';
import fs from 'node:fs';
import http from 'node:http';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import zlib from 'node:zlib';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');
const DEFAULT_WORKSPACE = path.resolve(REPO_ROOT, '..');

function readLibVersion() {
  const propsPath = path.join(REPO_ROOT, 'gradle.properties');
  const m = fs.readFileSync(propsPath, 'utf8').match(/^libVersion=(.+)$/m);
  return m ? m[1].trim() : '0.1.1';
}

function buildBenchSpecs(workspaceDir) {
  return [
    {
      name: 'starter',
      label: 'Starter *(Hello World floor)*',
      dir: REPO_ROOT,
      modulePath: ':samples:starter',
      domDistRel: path.join('samples', 'starter', 'build', 'dist', 'wasmJs', 'vite'),
      canvasDistRel: path.join('samples', 'starter', 'build', 'dist', 'wasmJs', 'productionExecutable'),
      domTask: ':samples:starter:wasmJsViteDistribution',
      canvasTask: ':samples:starter:wasmJsBrowserDistribution',
      external: false,
      domUrl: 'https://aryapreetam.github.io/luta/starter/',
      canvasUrl: 'https://aryapreetam.github.io/luta/starter-canvas/',
    },
    {
      name: 'luta-starter',
      label: '[Luta Starter](https://github.com/aryapreetam/luta-starter) *(Wizard M3)*',
      dir: path.join(workspaceDir, 'luta-starter'),
      modulePath: ':composeApp',
      domDistRel: path.join('composeApp', 'build', 'dist', 'wasmJs', 'vite'),
      canvasDistRel: path.join('composeApp', 'build', 'dist', 'wasmJs', 'productionExecutable'),
      domTask: ':composeApp:wasmJsViteDistribution',
      canvasTask: ':composeApp:wasmJsBrowserDistribution',
      external: true,
      domUrl: 'https://aryapreetam.github.io/luta-starter/',
      canvasUrl: 'https://aryapreetam.github.io/luta-starter/canvas/',
    },
    {
      name: 'playground',
      label: 'Playground *(6-Card Foundation)*',
      dir: REPO_ROOT,
      modulePath: ':samples:playground',
      domDistRel: path.join('samples', 'playground', 'build', 'dist', 'wasmJs', 'vite'),
      canvasDistRel: path.join('samples', 'playground', 'build', 'dist', 'wasmJs', 'productionExecutable'),
      domTask: ':samples:playground:wasmJsViteDistribution',
      canvasTask: ':samples:playground:wasmJsBrowserDistribution',
      external: false,
      domUrl: 'https://aryapreetam.github.io/luta/demo/',
      canvasUrl: 'https://aryapreetam.github.io/luta/demo-canvas/',
    },
    {
      name: 'compose-material-3-gallery',
      label: '[Material 3 Gallery](https://github.com/aryapreetam/compose-material-3-gallery)',
      dir: path.join(workspaceDir, 'compose-material-3-gallery'),
      modulePath: ':composeApp',
      domDistRel: path.join('composeApp', 'build', 'dist', 'wasmJs', 'vite'),
      canvasDistRel: path.join('composeApp', 'build', 'dist', 'wasmJs', 'productionExecutable'),
      domTask: ':composeApp:wasmJsViteDistribution',
      canvasTask: ':composeApp:wasmJsBrowserDistribution',
      external: true,
      domUrl: 'https://aryapreetam.github.io/compose-material-3-gallery/',
      canvasUrl: 'https://aryapreetam.github.io/compose-material-3-gallery/canvas/',
    },
    {
      name: 'now-in-cmp',
      label: '[Now in Android CMP](https://github.com/aryapreetam/now-in-cmp) *(incl. SQLite)*',
      dir: path.join(workspaceDir, 'now-in-cmp'),
      modulePath: ':app:webApp',
      domDistRel: path.join('app', 'webApp', 'build', 'dist', 'wasmJs', 'vite'),
      canvasDistRel: path.join('app', 'webApp', 'build', 'dist', 'wasmJs', 'productionExecutable'),
      domTask: ':app:webApp:wasmJsViteDistribution',
      canvasTask: ':app:webApp:wasmJsBrowserDistribution',
      external: true,
      domUrl: 'https://aryapreetam.github.io/now-in-cmp/',
      canvasUrl: 'https://aryapreetam.github.io/now-in-cmp/canvas/',
    },
  ];
}

function parseArgs(argv) {
  const opts = {
    list: false,
    apps: [],
    coreVersion: '',
    workspaceDir: DEFAULT_WORKSPACE,
    skipBuild: false,
    lighthouse: false,
    output: '',
  };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--list') opts.list = true;
    else if (arg === '--skip-build') opts.skipBuild = true;
    else if (arg === '--lighthouse') opts.lighthouse = true;
    else if (arg === '--app') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --app');
      opts.apps.push(...val.split(',').map((s) => s.trim()).filter(Boolean));
    } else if (arg === '--core-version') {
      opts.coreVersion = argv[++i] || '';
      if (!opts.coreVersion) throw new Error('Missing value for --core-version');
    } else if (arg === '--workspace-dir') {
      opts.workspaceDir = path.resolve(argv[++i] || '');
    } else if (arg === '--output') {
      opts.output = path.resolve(argv[++i] || '');
    } else if (arg === '-h' || arg === '--help') {
      console.log(`Usage: node scripts/run-release-benchmarks.mjs [options]

Options:
  --list                   List configured benchmark apps and dist paths
  --app <names>            Comma-separated or repeatable app filter (starter,luta-starter,playground,compose-material-3-gallery,now-in-cmp)
  --core-version <ver>     Override external app Luta version using local plugin + mavenLocal()
  --workspace-dir <path>   Workspace root containing external repos (default: ${DEFAULT_WORKSPACE})
  --skip-build             Measure existing dist directories without rebuilding
  --lighthouse             Run Lighthouse 12.6.1 Desktop & Mobile audits over local gzip HTTP/1.1 server
  --output <path>          Write JSON report to custom path (default: build/reports/luta/benchmarks-<version>.json)`);
      process.exit(0);
    } else {
      throw new Error(`Unknown option: ${arg}`);
    }
  }
  return opts;
}

function formatBytes(bytes) {
  if (bytes === 0) return '0 B';
  const mib = 1024 * 1024;
  if (bytes >= mib) return `${(bytes / mib).toFixed(2)} MiB`;
  return `${(bytes / 1024).toFixed(1)} KiB`;
}

function isSkikoFile(fileName) {
  return /^(skiko\.wasm|skiko\.mjs|skikod8\.mjs|js-reexport-symbols\.mjs)$/i.test(fileName);
}

function collectCodePayloadStats(distDir) {
  assert.ok(fs.existsSync(distDir), `Expected dist directory to exist: ${distDir}`);
  const stats = {
    rawBytes: 0,
    gzipBytes: 0,
    wasmRawBytes: 0,
    wasmGzipBytes: 0,
    jsRawBytes: 0,
    jsGzipBytes: 0,
    skikoRawBytes: 0,
    skikoGzipBytes: 0,
    files: [],
  };

  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      const rel = path.relative(distDir, full);
      if (entry.isDirectory()) {
        // Match docs/reference/benchmarks.md scope: exclude shared composeResources/ assets
        if (entry.name === 'composeResources') continue;
        walk(full);
        continue;
      }
      if (!entry.isFile()) continue;
      if (entry.name.endsWith('.map')) continue;
      const ext = path.extname(entry.name).toLowerCase();
      if (ext !== '.wasm' && ext !== '.js' && ext !== '.mjs') continue;

      const buf = fs.readFileSync(full);
      const gz = zlib.gzipSync(buf, { level: 6 }).length;
      const raw = buf.length;
      stats.rawBytes += raw;
      stats.gzipBytes += gz;
      if (ext === '.wasm') {
        stats.wasmRawBytes += raw;
        stats.wasmGzipBytes += gz;
      } else {
        stats.jsRawBytes += raw;
        stats.jsGzipBytes += gz;
      }
      // Match Canvas skiko.wasm (may be content-hashed by webpack when > 5 MiB) or named skiko files
      const looksLikeSkiko = isSkikoFile(entry.name) || (ext === '.wasm' && raw > 6_500_000 && raw < 9_500_000 && entry.name !== 'nowinandroid.wasm');
      if (isSkikoFile(entry.name) || looksLikeSkiko) {
        stats.skikoRawBytes += raw;
        stats.skikoGzipBytes += gz;
      }
      stats.files.push({ rel, rawBytes: raw, gzipBytes: gz });
    }
  };
  walk(distDir);
  return stats;
}

function runGradleTask(spec, task, engine, coreVersion) {
  const gradlew = path.join(spec.dir, process.platform === 'win32' ? 'gradlew.bat' : 'gradlew');
  assert.ok(fs.existsSync(gradlew), `Missing gradlew in ${spec.dir}`);
  const args = [
    task,
    `-Pluta.engine=${engine}`,
    '--max-workers=1',
    '--no-parallel',
    '--no-configuration-cache',
  ];
  if (spec.external && coreVersion) {
    args.push(
      '--init-script',
      path.join(REPO_ROOT, 'scripts', 'luta-local-override.init.gradle.kts'),
      `-Dluta.repoDir=${REPO_ROOT}`,
      `-Pluta.coreVersion=${coreVersion}`
    );
  }
  console.log(`[bench] (${spec.name} / ${engine}) ./gradlew ${task} -Pluta.engine=${engine}`);
  const res = spawnSync(gradlew, args, { cwd: spec.dir, stdio: 'inherit' });
  if (res.status !== 0) {
    throw new Error(`Build failed for ${spec.name} (${engine}): exit ${res.status}`);
  }
}

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.wasm': 'application/wasm',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.webp': 'image/webp',
  '.woff2': 'font/woff2',
  '.ttf': 'font/ttf',
  '.json': 'application/json; charset=utf-8',
};

function startGzipServer(distDir) {
  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const candidate = path.resolve(distDir, rel);
    if ((candidate === distDir || candidate.startsWith(distDir + path.sep)) && fs.existsSync(candidate) && fs.statSync(candidate).isFile()) {
      const ext = path.extname(candidate).toLowerCase();
      const body = fs.readFileSync(candidate);
      const acceptsGzip = /\bgzip\b/i.test(req.headers['accept-encoding'] || '');
      const headers = {
        'Content-Type': MIME_TYPES[ext] || 'application/octet-stream',
        Vary: 'Accept-Encoding',
        'Cache-Control': 'no-cache',
      };
      if (acceptsGzip) {
        headers['Content-Encoding'] = 'gzip';
        res.writeHead(200, headers);
        res.end(zlib.gzipSync(body, { level: 6 }));
      } else {
        res.writeHead(200, headers);
        res.end(body);
      }
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });
  return new Promise((resolve) => server.listen(0, '127.0.0.1', () => resolve({ server, url: `http://127.0.0.1:${server.address().port}/` })));
}

async function runLighthousePair(distDir) {
  const { server, url } = await startGzipServer(distDir);
  const runPreset = (preset) => {
    const args = [
      '--yes',
      'lighthouse@12.6.1',
      url,
      '--output=json',
      '--quiet',
      '--chrome-flags=--headless=new --no-sandbox',
    ];
    if (preset === 'desktop') args.push('--preset=desktop');
    const out = execFileSync('npx', args, { encoding: 'utf8', maxBuffer: 50 * 1024 * 1024 });
    const lhr = JSON.parse(out);
    const score = (id) => (lhr.categories[id]?.score == null ? null : Math.round(lhr.categories[id].score * 100));
    const num = (id) => (lhr.audits[id]?.numericValue == null ? null : Math.round(lhr.audits[id].numericValue));
    return {
      perf: score('performance'),
      a11y: score('accessibility'),
      bp: score('best-practices'),
      seo: score('seo'),
      fcpMs: num('first-contentful-paint'),
      lcpMs: num('largest-contentful-paint'),
      siMs: num('speed-index'),
      tbtMs: num('total-blocking-time'),
      cls: lhr.audits['cumulative-layout-shift']?.numericValue ?? null,
      bootupMs: num('bootup-time'),
    };
  };
  try {
    return {
      desktop: runPreset('desktop'),
      mobile: runPreset('mobile'),
    };
  } finally {
    try { server.closeAllConnections?.(); } catch (_) {}
    await new Promise((r) => server.close(() => r()));
  }
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const version = opts.coreVersion || readLibVersion();
  const allSpecs = buildBenchSpecs(opts.workspaceDir);
  const specs = opts.apps.length > 0 ? allSpecs.filter((s) => opts.apps.includes(s.name)) : allSpecs;

  if (specs.length === 0) {
    throw new Error(`No matching apps for --app=${opts.apps.join(',')}. Valid: ${allSpecs.map((s) => s.name).join(', ')}`);
  }

  if (opts.list) {
    for (const s of specs) {
      const exists = fs.existsSync(s.dir);
      console.log(`${s.name.padEnd(28)} exists=${exists} dir=${s.dir}`);
      console.log(`  DOM:    ${s.domTask} -> ${s.domDistRel}`);
      console.log(`  CANVAS: ${s.canvasTask} -> ${s.canvasDistRel}`);
    }
    return;
  }

  const results = [];
  for (const spec of specs) {
    if (!fs.existsSync(spec.dir)) {
      throw new Error(`Missing repository directory for ${spec.name}: ${spec.dir}`);
    }
    const domDist = path.join(spec.dir, spec.domDistRel);
    const canvasDist = path.join(spec.dir, spec.canvasDistRel);
    if (!opts.skipBuild) {
      // Build Canvas first, then DOM so DOM dist stays cleanest on disk after run
      runGradleTask(spec, spec.canvasTask, 'CANVAS', opts.coreVersion);
      runGradleTask(spec, spec.domTask, 'DOM', opts.coreVersion);
    }

    const dom = collectCodePayloadStats(domDist);
    const canvas = collectCodePayloadStats(canvasDist);
    assert.equal(
      dom.skikoRawBytes,
      0,
      `ZERO-SKIKO VIOLATION in ${spec.name} DOM build: found ${dom.skikoRawBytes} B of Skiko artifacts`
    );

    const gzReductionPct = canvas.gzipBytes > 0 ? ((canvas.gzipBytes - dom.gzipBytes) / canvas.gzipBytes) * 100 : 0;
    const entry = {
      name: spec.name,
      label: spec.label,
      dom,
      canvas,
      gzReductionPct: Number(gzReductionPct.toFixed(1)),
      domUrl: spec.domUrl,
      canvasUrl: spec.canvasUrl,
    };

    if (opts.lighthouse) {
      console.log(`[bench] (${spec.name}) running Lighthouse 12.6.1 Desktop + Mobile (DOM & Canvas)...`);
      entry.lighthouse = {
        dom: await runLighthousePair(domDist),
        canvas: await runLighthousePair(canvasDist),
      };
    }

    results.push(entry);
  }

  const outPath = opts.output || path.join(REPO_ROOT, 'build', 'reports', 'luta', `benchmarks-${version}.json`);
  fs.mkdirSync(path.dirname(outPath), { recursive: true });
  fs.writeFileSync(outPath, JSON.stringify({ version, measuredAt: new Date().toISOString(), results }, null, 2));

  console.log(`\n### Measured Payload Table (Luta \`${version}\`, \`Optimization.Safe\`, gzip level 6)\n`);
  console.log('| Application | Skiko `.wasm` | Canvas `.wasm` + `.js` | DOM `.wasm` + `.js` | Gzip Reduction |');
  console.log('| :--- | :--- | :--- | :--- | :--- |');
  for (const r of results) {
    const skikoCol = r.canvas.skikoRawBytes > 0 ? `\`${formatBytes(r.canvas.skikoRawBytes)}\` -> **\`0 B\`**` : '**`0 B`**';
    console.log(
      `| ${r.label} | ${skikoCol} | \`${formatBytes(r.canvas.rawBytes)}\` (\`${formatBytes(r.canvas.gzipBytes)}\` gz) | **\`${formatBytes(r.dom.rawBytes)}\`** (\`${formatBytes(r.dom.gzipBytes)}\` gz) | **\`-${r.gzReductionPct.toFixed(1)}%\`** gz |`
    );
  }
  console.log(`\nJSON report written to: ${outPath}`);
}

main().catch((err) => {
  console.error('[bench] FAILED:', err);
  process.exit(1);
});
