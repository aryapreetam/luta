#!/usr/bin/env node
/**
 * Automated Playwright CDP Lockstep DOM vs. Canvas Visual & Behavioral Parity Oracle.
 *
 * Builds (or loads cached) -Pluta.engine=DOM and -Pluta.engine=CANVAS distributions,
 * drives both engines in parallel via trusted CDP input events across Desktop & Mobile
 * viewports and multiple devicePixelRatios (default: 1.0 and 2.0), computes anti-alias
 * tolerant pixel diffs + stitched [DOM | CANVAS | Pixel Diff Heatmap] PNGs, collects
 * payload, latency, scroll FPS/p95, opacity, pageerror, and DomDevDiagnostics metrics,
 * and writes:
 *   build/reports/luta/engine-parity/<app>/index.html
 *   build/reports/luta/engine-parity/<app>/scorecard.json
 *
 * Usage:
 *   node scripts/verify-engine-parity.mjs \
 *     --app web-e2e,now-in-cmp,compose-material-3-gallery \
 *     --viewport desktop,mobile \
 *     --dpr 1,2 \
 *     [--query "?scene=torture"] [--headed] [--no-build] [--core-version 0.1.2-SNAPSHOT]
 */
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import {
  DEFAULT_WORKSPACE_DIR,
  REPO_ROOT,
  buildOrLoadDualEngine,
  isSkikoRuntimeUrl,
  launchChromium,
  loadPlaywright,
  readRepoLibVersion,
  resolveAppSpec,
  startStaticServer,
} from './lib/dual-engine-builder.mjs';
import { diffAndStitchPngs } from './lib/png-diff.mjs';

const VIEWPORT_PRESETS = {
  desktop: { name: 'desktop', width: 1280, height: 800, isMobile: false, hasTouch: false },
  mobile: { name: 'mobile', width: 390, height: 844, isMobile: true, hasTouch: true },
};

function printUsage() {
  console.log(`Usage: node scripts/verify-engine-parity.mjs [options]

Options:
  --app <list>               Comma-separated apps (web-e2e, playground, starter, now-in-cmp,
                             compose-material-3-gallery, luta-starter). Default: web-e2e
  --viewport <list>          Comma-separated viewports: desktop,mobile. Default: desktop,mobile
  --dpr <list>               Comma-separated deviceScaleFactors. Default: 1,2
  --query <qs>               Query string appended to URL (e.g. "?scene=torture")
  --headed                   Launch visible Chromium browser windows
  --no-build                 Reuse cached build/luta-compare/<app>/{dom,canvas}
  --core-version <ver>       Local core snapshot version override for downstream apps
  --workspace-dir <path>     Parent workspace dir for external apps (default: ${DEFAULT_WORKSPACE_DIR})
  --project-dir <path>       Custom Gradle project directory (requires --module)
  --module <gradlePath>      Custom Gradle module path (e.g. :composeApp)
  --channel-tolerance <n>    Anti-alias RGB/A max-channel diff tolerance (default: 24)
  --max-diff-pct <n>         Optional hard ceiling for pixelDiffPct (default: off / report-only)
  -h, --help                 Show this help text`);
}

function parseArgs(argv) {
  const opts = {
    apps: [],
    viewports: [],
    dprs: [],
    query: '',
    headed: false,
    noBuild: false,
    coreVersion: '',
    workspaceDir: DEFAULT_WORKSPACE_DIR,
    projectDir: '',
    modulePath: '',
    channelTolerance: 24,
    maxDiffPct: null,
  };

  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === '--headed') opts.headed = true;
    else if (arg === '--no-build') opts.noBuild = true;
    else if (arg === '-h' || arg === '--help') {
      printUsage();
      process.exit(0);
    } else if (arg === '--app') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --app');
      opts.apps.push(...val.split(',').map((s) => s.trim()).filter(Boolean));
    } else if (arg === '--viewport') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --viewport');
      opts.viewports.push(...val.split(',').map((s) => s.trim().toLowerCase()).filter(Boolean));
    } else if (arg === '--dpr') {
      const val = argv[++i];
      if (!val) throw new Error('Missing value for --dpr');
      opts.dprs.push(...val.split(',').map((s) => Number(s.trim())).filter((n) => Number.isFinite(n) && n > 0));
    } else if (arg === '--query') {
      opts.query = argv[++i] || '';
      if (opts.query && !opts.query.startsWith('?')) opts.query = `?${opts.query}`;
    } else if (arg === '--core-version') {
      opts.coreVersion = argv[++i] || '';
    } else if (arg === '--workspace-dir') {
      opts.workspaceDir = path.resolve(argv[++i] || '');
    } else if (arg === '--project-dir') {
      opts.projectDir = path.resolve(argv[++i] || '');
    } else if (arg === '--module') {
      opts.modulePath = argv[++i] || '';
    } else if (arg === '--channel-tolerance') {
      opts.channelTolerance = Number(argv[++i]);
      if (!Number.isFinite(opts.channelTolerance) || opts.channelTolerance < 0) {
        throw new Error('Invalid --channel-tolerance');
      }
    } else if (arg === '--max-diff-pct') {
      opts.maxDiffPct = Number(argv[++i]);
      if (!Number.isFinite(opts.maxDiffPct) || opts.maxDiffPct < 0) {
        throw new Error('Invalid --max-diff-pct');
      }
    } else {
      throw new Error(`Unknown option: ${arg}`);
    }
  }

  if (opts.apps.length === 0) {
    opts.apps = opts.projectDir ? [path.basename(opts.projectDir)] : ['web-e2e'];
  }
  if (opts.viewports.length === 0) opts.viewports = ['desktop', 'mobile'];
  if (opts.dprs.length === 0) opts.dprs = [1, 2];
  return opts;
}

function formatBytes(bytes) {
  if (bytes >= 1024 * 1024) return `${(bytes / (1024 * 1024)).toFixed(2)} MB`;
  if (bytes >= 1024) return `${(bytes / 1024).toFixed(1)} KiB`;
  return `${bytes} B`;
}

function escapeHtml(str) {
  return String(str ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

async function waitForDomSettle(page, appName, timeoutMs = 25000) {
  const start = Date.now();
  await page.waitForSelector('[data-luta-node]', { timeout: timeoutMs });
  const firstNodeMs = Date.now() - start;

  await page.evaluate(async (app) => {
    if (document.fonts && document.fonts.ready) {
      await document.fonts.ready.catch(() => {});
    }
    const minWaitMs = app === 'now-in-cmp' ? 2200 : 400;
    const deadline = performance.now() + (app === 'now-in-cmp' ? 6000 : 2500);
    const startAt = performance.now();

    const sig = () => {
      const nodes = document.querySelectorAll('[data-luta-node]');
      let s = `${nodes.length}|`;
      const lim = Math.min(nodes.length, 60);
      for (let i = 0; i < lim; i++) {
        const r = nodes[i].getBoundingClientRect();
        s += `${Math.round(r.x)},${Math.round(r.y)},${Math.round(r.width)},${Math.round(r.height)};`;
      }
      return s;
    };

    let last = sig();
    let stable = 0;
    while (performance.now() < deadline) {
      await new Promise((r) => requestAnimationFrame(r));
      const next = sig();
      if (next === last && performance.now() - startAt >= minWaitMs) {
        stable++;
        if (stable >= 8) break;
      } else {
        stable = 0;
        last = next;
      }
    }
  }, appName);

  return firstNodeMs;
}

async function waitForCanvasSettle(page, appName, timeoutMs = 25000) {
  const start = Date.now();
  await page.waitForSelector('canvas', { timeout: timeoutMs });
  // Traverse open Shadow DOMs too because CMP 1.13 ComposeViewport mounts <canvas> inside shadowRoot.
  await page.waitForFunction(
    () => {
      const findCanvases = (root, out = []) => {
        if (!root) return out;
        for (const el of root.querySelectorAll('*')) {
          if (el.tagName === 'CANVAS') out.push(el);
          if (el.shadowRoot) findCanvases(el.shadowRoot, out);
        }
        return out;
      };
      const canvases = findCanvases(document);
      return canvases.some((c) => c.width > 0 && c.height > 0);
    },
    { timeout: timeoutMs }
  );
  const firstCanvasMs = Date.now() - start;
  const settleMs = appName === 'now-in-cmp' ? 3200 : 1200;
  await page.waitForTimeout(settleMs);
  return firstCanvasMs;
}

/**
 * Inspects DOM rendered content to ensure visible elements have effective ancestor opacity >= 0.95
 * and zero <canvas> nodes leaked into Engine.DOM.
 */
async function inspectDomHealth(page) {
  return page.evaluate(() => {
    const canvasCount = document.querySelectorAll('canvas').length;
    const nodes = Array.from(document.querySelectorAll('[data-luta-node]'));
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    let visibleTextCount = 0;
    let opaqueTextCount = 0;
    let lowOpacityVisibleSamples = [];
    const spans = Array.from(document.querySelectorAll('span[data-luta-text]'));

    for (const span of spans) {
      const text = (span.textContent || '').trim();
      if (!text) continue;
      const rect = span.getBoundingClientRect();
      if (rect.width <= 0 || rect.height <= 0) continue;
      if (rect.right <= 0 || rect.bottom <= 0 || rect.left >= vw || rect.top >= vh) continue;
      visibleTextCount++;

      let effOpacity = 1;
      let cur = span;
      while (cur && cur.nodeType === 1) {
        const cs = getComputedStyle(cur);
        if (cs.display === 'none' || cs.visibility === 'hidden') {
          effOpacity = 0;
          break;
        }
        const op = parseFloat(cs.opacity);
        if (!Number.isNaN(op)) effOpacity *= op;
        cur = cur.parentElement;
      }
      if (effOpacity >= 0.95) {
        opaqueTextCount++;
      } else if (effOpacity < 0.05 && lowOpacityVisibleSamples.length < 5) {
        lowOpacityVisibleSamples.push({ text: text.slice(0, 40), effOpacity: Number(effOpacity.toFixed(3)) });
      }
    }

    const effectiveOpacityRatio = visibleTextCount > 0 ? opaqueTextCount / visibleTextCount : 1;
    return {
      domNodeCount: nodes.length,
      canvasCount,
      visibleTextCount,
      opaqueTextCount,
      effectiveOpacityRatio: Number(effectiveOpacityRatio.toFixed(3)),
      lowOpacityVisibleSamples,
      devicePixelRatio: window.devicePixelRatio,
    };
  });
}

async function inspectCanvasHealth(page) {
  return page.evaluate(() => {
    const findCanvases = (root, out = []) => {
      if (!root) return out;
      for (const el of root.querySelectorAll('*')) {
        if (el.tagName === 'CANVAS') out.push(el);
        if (el.shadowRoot) findCanvases(el.shadowRoot, out);
      }
      return out;
    };
    const canvases = findCanvases(document);
    return {
      canvasCount: canvases.length,
      canvasSize: canvases[0] ? { width: canvases[0].width, height: canvases[0].height } : null,
      devicePixelRatio: window.devicePixelRatio,
    };
  });
}

async function startFrameTimer(page) {
  await page.evaluate(() => {
    const deltas = [];
    let running = true;
    let last = performance.now();
    function tick(now) {
      if (!running) return;
      const dt = now - last;
      last = now;
      if (dt > 0 && dt < 2000) deltas.push(dt);
      requestAnimationFrame(tick);
    }
    window.__lutaParityFrameTimer = {
      stop: () => {
        running = false;
        const sorted = [...deltas].sort((a, b) => a - b);
        if (sorted.length === 0) {
          return { frames: 0, fps: 0, p50Ms: 0, p95Ms: 0, droppedFrames: 0 };
        }
        const totalMs = sorted.reduce((acc, v) => acc + v, 0);
        const avgMs = totalMs / sorted.length;
        const p50 = sorted[Math.floor(sorted.length * 0.5)];
        const p95 = sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 0.95))];
        const dropped = sorted.filter((v) => v > 25).length;
        return {
          frames: sorted.length,
          fps: Number((1000 / avgMs).toFixed(1)),
          p50Ms: Number(p50.toFixed(2)),
          p95Ms: Number(p95.toFixed(2)),
          droppedFrames: dropped,
        };
      },
    };
    requestAnimationFrame(tick);
  });
}

async function stopFrameTimer(page) {
  return page.evaluate(() => {
    const t = window.__lutaParityFrameTimer;
    delete window.__lutaParityFrameTimer;
    return t ? t.stop() : { frames: 0, fps: 0, p50Ms: 0, p95Ms: 0, droppedFrames: 0 };
  });
}

async function cdpScrollGesture(cdp, viewport) {
  const x = Math.round(viewport.width * 0.5);
  const startY = Math.round(viewport.height * 0.72);
  const endY = Math.round(viewport.height * 0.25);

  if (viewport.hasTouch) {
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchStart',
      touchPoints: [{ x, y: startY, id: 1 }],
    });
    const steps = 14;
    for (let i = 1; i <= steps; i++) {
      const y = Math.round(startY + ((endY - startY) * i) / steps);
      await cdp.send('Input.dispatchTouchEvent', {
        type: 'touchMove',
        touchPoints: [{ x, y, id: 1 }],
      });
      await new Promise((r) => setTimeout(r, 18));
    }
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchEnd',
      touchPoints: [],
    });
  } else {
    for (let i = 0; i < 8; i++) {
      await cdp.send('Input.dispatchMouseEvent', {
        type: 'mouseWheel',
        x,
        y: Math.round(viewport.height * 0.5),
        deltaX: 0,
        deltaY: 90,
      });
      await new Promise((r) => setTimeout(r, 32));
    }
  }
}

async function cdpTapAt(cdp, x, y, hasTouch) {
  if (hasTouch) {
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchStart',
      touchPoints: [{ x: Math.round(x), y: Math.round(y), id: 2 }],
    });
    await new Promise((r) => setTimeout(r, 40));
    await cdp.send('Input.dispatchTouchEvent', {
      type: 'touchEnd',
      touchPoints: [],
    });
  } else {
    await cdp.send('Input.dispatchMouseEvent', {
      type: 'mouseMoved',
      x: Math.round(x),
      y: Math.round(y),
    });
    await cdp.send('Input.dispatchMouseEvent', {
      type: 'mousePressed',
      x: Math.round(x),
      y: Math.round(y),
      button: 'left',
      clickCount: 1,
    });
    await cdp.send('Input.dispatchMouseEvent', {
      type: 'mouseReleased',
      x: Math.round(x),
      y: Math.round(y),
      button: 'left',
      clickCount: 1,
    });
  }
}

async function cdpPressEscape(cdp) {
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
  await cdp.send('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Escape', code: 'Escape', windowsVirtualKeyCode: 27 });
}

/**
 * Resolves a safe interactive tap coordinate from the DOM page (when available) so BOTH
 * DOM and CANVAS receive the exact same trusted (x, y) coordinate.
 */
async function resolveTapTarget(domPage, appName, viewport, kind) {
  if (kind === 'dialog') {
    const domHit = await domPage.evaluate((app) => {
      const selectors =
        app === 'web-e2e'
          ? ['[data-testid="open-dialog-btn"]', '[data-testid="torture-sheet-btn"]', '[data-testid="torture-dropdown-btn"]']
          : app === 'now-in-cmp'
            ? ['[aria-label="Settings"]', '[data-testid="niaTopAppBar"] button:last-of-type']
            : [];
      for (const sel of selectors) {
        const el = document.querySelector(sel);
        if (!el) continue;
        const r = el.getBoundingClientRect();
        if (r.width > 4 && r.height > 4 && r.top >= 0 && r.bottom <= window.innerHeight && r.left >= 0 && r.right <= window.innerWidth) {
          return { x: r.left + r.width / 2, y: r.top + r.height / 2, label: sel };
        }
      }
      return null;
    }, appName);
    if (domHit) return domHit;
    if (appName === 'now-in-cmp') {
      return { x: viewport.width - 28, y: 32, label: 'top-right-settings' };
    }
    return null;
  }

  // General tap checkpoint: find a visible button or interactive tab in viewport.
  const hit = await domPage.evaluate((app) => {
    const preferred =
      app === 'compose-material-3-gallery'
        ? ['[role="tab"]:nth-of-type(2)', 'button', '[data-luta-clickable="true"]']
        : app === 'now-in-cmp'
          ? ['[data-testid="NiaNavItem"]', '[role="tab"]', '[data-luta-clickable="true"]']
          : ['[data-testid="torture-animated-btn"]', '[data-testid="e2e-topbar-btn"]', 'button', '[data-luta-clickable="true"]'];
    const vw = window.innerWidth;
    const vh = window.innerHeight;
    for (const sel of preferred) {
      const els = Array.from(document.querySelectorAll(sel));
      for (const el of els) {
        const r = el.getBoundingClientRect();
        if (r.width >= 20 && r.height >= 20 && r.left >= 4 && r.top >= 4 && r.right <= vw - 4 && r.bottom <= vh - 4) {
          return { x: r.left + r.width / 2, y: r.top + r.height / 2, label: sel };
        }
      }
    }
    return null;
  }, appName);

  return hit || { x: Math.round(viewport.width * 0.5), y: Math.round(viewport.height * 0.5), label: 'viewport-center' };
}

async function runViewportDprMatrix(browser, spec, domServer, canvasServer, viewport, dpr, opts, shotsDir) {
  const domCtx = await browser.newContext({
    viewport: { width: viewport.width, height: viewport.height },
    deviceScaleFactor: dpr,
    isMobile: viewport.isMobile,
    hasTouch: viewport.hasTouch,
  });
  const canvasCtx = await browser.newContext({
    viewport: { width: viewport.width, height: viewport.height },
    deviceScaleFactor: dpr,
    isMobile: viewport.isMobile,
    hasTouch: viewport.hasTouch,
  });

  const domErrors = [];
  const canvasErrors = [];
  const domWarnings = [];
  const domSkikoRequests = [];

  try {
    const [domPage, canvasPage] = await Promise.all([domCtx.newPage(), canvasCtx.newPage()]);
    const [domCdp, canvasCdp] = await Promise.all([domCtx.newCDPSession(domPage), canvasCtx.newCDPSession(canvasPage)]);

    domPage.on('pageerror', (e) => domErrors.push(e.message || String(e)));
    canvasPage.on('pageerror', (e) => canvasErrors.push(e.message || String(e)));
    const recordConsole = (targetErrors, targetWarnings, label) => (msg) => {
      const txt = msg.text();
      if (/IrLinkageError|Error was captured in composition|Expected length, "Infinity"/i.test(txt)) {
        targetErrors.push(`[${label} console.${msg.type()}] ${txt.split('\n')[0]}`);
      } else if (targetWarnings && (msg.type() === 'warning' || txt.includes('[luta]'))) {
        targetWarnings.push(txt);
      }
    };
    domPage.on('console', recordConsole(domErrors, domWarnings, 'DOM'));
    canvasPage.on('console', recordConsole(canvasErrors, null, 'CANVAS'));
    domPage.on('request', (req) => {
      if (isSkikoRuntimeUrl(req.url())) {
        domSkikoRequests.push(req.url());
      }
    });

    const domUrl = `${domServer.url}${opts.query}`;
    const canvasUrl = `${canvasServer.url}${opts.query}`;

    const t0 = Date.now();
    await Promise.all([
      domPage.goto(domUrl, { waitUntil: 'domcontentloaded', timeout: 30000 }),
      canvasPage.goto(canvasUrl, { waitUntil: 'domcontentloaded', timeout: 30000 }),
    ]);

    const [domFirstRenderMs, canvasFirstRenderMs] = await Promise.all([
      waitForDomSettle(domPage, spec.name),
      waitForCanvasSettle(canvasPage, spec.name),
    ]);
    const totalBootMs = Date.now() - t0;

    const checkpoints = [];

    const captureCheckpoint = async (name, extra = {}) => {
      const [domPng, canvasPng, domHealth, canvasHealth] = await Promise.all([
        domPage.screenshot({ type: 'png' }),
        canvasPage.screenshot({ type: 'png' }),
        inspectDomHealth(domPage),
        inspectCanvasHealth(canvasPage),
      ]);

      const diff = diffAndStitchPngs(domPng, canvasPng, { channelTolerance: opts.channelTolerance });
      const shotFile = `${viewport.name}-dpr${dpr}-${name}-stitched.png`;
      fs.writeFileSync(path.join(shotsDir, shotFile), diff.stitchedPngBuffer);

      const failures = [];
      if (domHealth.canvasCount !== 0) {
        failures.push(`DOM rendered ${domHealth.canvasCount} <canvas> element(s)`);
      }
      if (domHealth.domNodeCount <= 0) {
        failures.push('DOM rendered 0 [data-luta-node] elements');
      }
      if (canvasHealth.canvasCount <= 0) {
        failures.push('CANVAS baseline rendered 0 <canvas> elements');
      }
      if (diff.domContent.isBlank) {
        failures.push('DOM screenshot appears blank');
      }
      if (diff.canvasContent.isBlank) {
        failures.push('CANVAS screenshot appears blank');
      }
      if (domHealth.visibleTextCount > 0 && domHealth.effectiveOpacityRatio < 0.95) {
        failures.push(
          `DOM visible text opacity ratio ${domHealth.effectiveOpacityRatio} < 0.95 (samples: ${JSON.stringify(domHealth.lowOpacityVisibleSamples)})`
        );
      }
      if (opts.maxDiffPct !== null && diff.pixelDiffPct > opts.maxDiffPct) {
        failures.push(`pixelDiffPct ${diff.pixelDiffPct}% exceeded --max-diff-pct ${opts.maxDiffPct}%`);
      }

      checkpoints.push({
        name,
        shotRelPath: `shots/${shotFile}`,
        width: diff.width,
        height: diff.height,
        similarityPct: diff.similarityPct,
        pixelDiffPct: diff.pixelDiffPct,
        aaOnlyPct: diff.aaOnlyPct,
        meanChannelDelta: diff.meanChannelDelta,
        channelTolerance: diff.channelTolerance,
        domBlank: diff.domContent.isBlank,
        canvasBlank: diff.canvasContent.isBlank,
        domHealth,
        canvasHealth,
        failures,
        ...extra,
      });
    };

    // Checkpoint 1: initial render
    await captureCheckpoint('initial');

    // Checkpoint 2: synchronized scroll with FPS / p50 / p95 telemetry
    await Promise.all([startFrameTimer(domPage), startFrameTimer(canvasPage)]);
    await Promise.all([cdpScrollGesture(domCdp, viewport), cdpScrollGesture(canvasCdp, viewport)]);
    const scrollSettleMs = dpr >= 2 && !viewport.hasTouch ? 850 : 500;
    await Promise.all([domPage.waitForTimeout(scrollSettleMs), canvasPage.waitForTimeout(scrollSettleMs)]);
    const [domScrollPerf, canvasScrollPerf] = await Promise.all([stopFrameTimer(domPage), stopFrameTimer(canvasPage)]);
    await captureCheckpoint('post-scroll', { domScrollPerf, canvasScrollPerf });

    // Checkpoint 3: synchronized tap
    const tapTarget = await resolveTapTarget(domPage, spec.name, viewport, 'tap');
    await Promise.all([
      cdpTapAt(domCdp, tapTarget.x, tapTarget.y, viewport.hasTouch),
      cdpTapAt(canvasCdp, tapTarget.x, tapTarget.y, viewport.hasTouch),
    ]);
    await Promise.all([domPage.waitForTimeout(550), canvasPage.waitForTimeout(550)]);
    await captureCheckpoint('post-tap', { tapTarget });

    // Checkpoint 4: optional dialog-open + Escape dismiss (when target exists)
    const dialogTarget = await resolveTapTarget(domPage, spec.name, viewport, 'dialog');
    if (dialogTarget) {
      await Promise.all([
        cdpTapAt(domCdp, dialogTarget.x, dialogTarget.y, viewport.hasTouch),
        cdpTapAt(canvasCdp, dialogTarget.x, dialogTarget.y, viewport.hasTouch),
      ]);
      await Promise.all([domPage.waitForTimeout(600), canvasPage.waitForTimeout(600)]);
      await captureCheckpoint('dialog-open', { dialogTarget });
      await Promise.all([cdpPressEscape(domCdp), cdpPressEscape(canvasCdp)]);
      await Promise.all([domPage.waitForTimeout(350), canvasPage.waitForTimeout(350)]);
    }

    // Checkpoint 5: returning-user reload (catches animateItem opacity=0 & cached storage bugs)
    await Promise.all([
      domPage.reload({ waitUntil: 'domcontentloaded', timeout: 30000 }),
      canvasPage.reload({ waitUntil: 'domcontentloaded', timeout: 30000 }),
    ]);
    await Promise.all([waitForDomSettle(domPage, spec.name), waitForCanvasSettle(canvasPage, spec.name)]);
    await captureCheckpoint('post-reload');

    const runFailures = [];
    if (domErrors.length > 0) runFailures.push(`DOM pageerrors: ${domErrors.join(' | ')}`);
    if (canvasErrors.length > 0) runFailures.push(`CANVAS pageerrors: ${canvasErrors.join(' | ')}`);
    if (domSkikoRequests.length > 0) runFailures.push(`DOM requested Skiko asset(s): ${domSkikoRequests.join(', ')}`);
    for (const cp of checkpoints) {
      for (const f of cp.failures) {
        runFailures.push(`[${cp.name}] ${f}`);
      }
    }

    const avgSimilarity = Number(
      (checkpoints.reduce((sum, cp) => sum + cp.similarityPct, 0) / Math.max(1, checkpoints.length)).toFixed(2)
    );

    return {
      viewport: viewport.name,
      width: viewport.width,
      height: viewport.height,
      dpr,
      domFirstRenderMs,
      canvasFirstRenderMs,
      totalBootMs,
      domScrollPerf,
      canvasScrollPerf,
      avgSimilarityPct: avgSimilarity,
      domErrors,
      canvasErrors,
      domWarnings: [...new Set(domWarnings)],
      domSkikoRequests,
      checkpoints,
      passed: runFailures.length === 0,
      failures: runFailures,
    };
  } finally {
    await Promise.all([domCtx.close().catch(() => {}), canvasCtx.close().catch(() => {})]);
  }
}

function renderHtmlReport(scorecard) {
  const { manifest, runs, app, generatedAt, query, channelTolerance } = scorecard;
  const domGz = manifest.dom.gzipBytes;
  const canvasGz = manifest.canvas.gzipBytes;
  const gzReductionPct = canvasGz > 0 ? Number((((canvasGz - domGz) / canvasGz) * 100).toFixed(1)) : 0;
  const allPassed = runs.every((r) => r.passed);
  const overallAvgSim = Number(
    (runs.reduce((acc, r) => acc + r.avgSimilarityPct, 0) / Math.max(1, runs.length)).toFixed(2)
  );
  const allWarnings = [...new Set(runs.flatMap((r) => r.domWarnings))];

  const runSections = runs
    .map((run) => {
      const statusBadge = run.passed
        ? '<span class="badge pass">PASS</span>'
        : '<span class="badge fail">FAIL</span>';
      const checkpointCards = run.checkpoints
        .map((cp) => {
          const cpStatus = cp.failures.length === 0 ? 'pass' : 'fail';
          const failHtml =
            cp.failures.length > 0
              ? `<div class="fail-list">${cp.failures.map((f) => `<div>• ${escapeHtml(f)}</div>`).join('')}</div>`
              : '';
          const perfNote = cp.domScrollPerf
            ? `<span class="pill">DOM scroll: ${cp.domScrollPerf.fps} FPS (p95 ${cp.domScrollPerf.p95Ms}ms, drops ${cp.domScrollPerf.droppedFrames})</span>
               <span class="pill">CANVAS scroll: ${cp.canvasScrollPerf.fps} FPS (p95 ${cp.canvasScrollPerf.p95Ms}ms, drops ${cp.canvasScrollPerf.droppedFrames})</span>`
            : '';
          return `
            <details class="cp-card ${cpStatus}" open>
              <summary>
                <strong>${escapeHtml(cp.name)}</strong>
                <span class="pill">Similarity: <b>${cp.similarityPct}%</b></span>
                <span class="pill">Diff (&gt;${cp.channelTolerance}): ${cp.pixelDiffPct}%</span>
                <span class="pill">AA-only: ${cp.aaOnlyPct}%</span>
                <span class="pill">DOM nodes: ${cp.domHealth.domNodeCount}</span>
                <span class="pill">Opacity ok: ${Math.round(cp.domHealth.effectiveOpacityRatio * 100)}%</span>
                ${perfNote}
              </summary>
              ${failHtml}
              <div class="shot-labels"><span>Engine.DOM (0 B Skiko)</span><span>Engine.CANVAS (Skia)</span><span>Pixel Diff Heatmap (tol &gt; ${cp.channelTolerance})</span></div>
              <a href="${escapeHtml(cp.shotRelPath)}" target="_blank">
                <img class="stitched" src="${escapeHtml(cp.shotRelPath)}" alt="${escapeHtml(`${run.viewport} dpr=${run.dpr} ${cp.name}`)}" loading="lazy" />
              </a>
            </details>`;
        })
        .join('\n');

      return `
        <section class="run-section">
          <h2>${escapeHtml(run.viewport.toUpperCase())} (${run.width}×${run.height}, dpr=${run.dpr}) ${statusBadge}</h2>
          <div class="meta-row">
            <span>Avg Similarity: <b>${run.avgSimilarityPct}%</b></span>
            <span>First Render: DOM <b>${run.domFirstRenderMs}ms</b> vs CANVAS <b>${run.canvasFirstRenderMs}ms</b></span>
            <span>Scroll FPS: DOM <b>${run.domScrollPerf.fps}</b> (p50 ${run.domScrollPerf.p50Ms}ms / p95 ${run.domScrollPerf.p95Ms}ms) vs CANVAS <b>${run.canvasScrollPerf.fps}</b> (p50 ${run.canvasScrollPerf.p50Ms}ms / p95 ${run.canvasScrollPerf.p95Ms}ms)</span>
            <span>Page Errors: DOM <b>${run.domErrors.length}</b> / CANVAS <b>${run.canvasErrors.length}</b></span>
          </div>
          ${checkpointCards}
        </section>`;
    })
    .join('\n');

  const warningsHtml =
    allWarnings.length > 0
      ? `<section class="warn-box"><h3>DomDevDiagnostics / Console Warnings (${allWarnings.length})</h3><ul>${allWarnings
          .map((w) => `<li><code>${escapeHtml(w)}</code></li>`)
          .join('')}</ul></section>`
      : `<section class="ok-box"><strong>DomDevDiagnostics:</strong> 0 unsupported-API warnings emitted.</section>`;

  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Luta Engine Parity Report — ${escapeHtml(app)}</title>
<style>
  :root { color-scheme: dark; --bg: #0b1120; --panel: #111827; --border: #1f2937; --text: #e5e7eb; --muted: #9ca3af; --pass: #10b981; --fail: #ef4444; --accent: #6366f1; }
  * { box-sizing: border-box; }
  body { margin: 0; padding: 24px; background: var(--bg); color: var(--text); font: 14px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
  h1 { margin: 0 0 6px; font-size: 22px; }
  h2 { margin: 24px 0 10px; font-size: 16px; display: flex; align-items: center; gap: 10px; }
  .sub { color: var(--muted); margin-bottom: 18px; }
  .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 12px; margin-bottom: 20px; }
  .kpi { background: var(--panel); border: 1px solid var(--border); border-radius: 10px; padding: 14px; }
  .kpi .label { color: var(--muted); font-size: 12px; text-transform: uppercase; letter-spacing: 0.04em; }
  .kpi .val { font-size: 20px; font-weight: 700; margin-top: 4px; }
  .kpi .subval { color: var(--muted); font-size: 12px; margin-top: 2px; }
  .badge { display: inline-block; padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 700; }
  .badge.pass { background: rgba(16, 185, 129, 0.18); color: var(--pass); border: 1px solid rgba(16, 185, 129, 0.4); }
  .badge.fail { background: rgba(239, 68, 68, 0.18); color: var(--fail); border: 1px solid rgba(239, 68, 68, 0.4); }
  .meta-row { display: flex; flex-wrap: wrap; gap: 16px; color: var(--muted); margin-bottom: 10px; font-size: 13px; }
  .cp-card { background: var(--panel); border: 1px solid var(--border); border-radius: 10px; padding: 12px; margin-bottom: 14px; }
  .cp-card.fail { border-color: rgba(239, 68, 68, 0.6); }
  .cp-card summary { cursor: pointer; display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
  .pill { background: #1f2937; padding: 2px 8px; border-radius: 6px; font-size: 12px; color: #d1d5db; }
  .shot-labels { display: grid; grid-template-columns: 1fr 1fr 1fr; text-align: center; font-size: 12px; color: var(--muted); margin: 10px 0 4px; }
  img.stitched { width: 100%; height: auto; border-radius: 6px; border: 1px solid var(--border); background: #fff; }
  .fail-list { margin-top: 8px; padding: 8px 10px; border-radius: 6px; background: rgba(239, 68, 68, 0.12); color: #fca5a5; font-size: 13px; }
  .warn-box { background: rgba(245, 158, 11, 0.1); border: 1px solid rgba(245, 158, 11, 0.35); border-radius: 10px; padding: 12px 16px; margin-bottom: 20px; }
  .warn-box ul { margin: 6px 0 0; padding-left: 18px; }
  .ok-box { background: rgba(16, 185, 129, 0.08); border: 1px solid rgba(16, 185, 129, 0.3); border-radius: 10px; padding: 10px 14px; margin-bottom: 20px; font-size: 13px; }
</style>
</head>
<body>
  <h1>Luta DOM vs. Canvas Parity Report — ${escapeHtml(app)} ${allPassed ? '<span class="badge pass">PASS</span>' : '<span class="badge fail">FAIL</span>'}</h1>
  <div class="sub">Generated ${escapeHtml(generatedAt)} • Core ${escapeHtml(manifest.coreVersion)} • Channel tolerance &gt; ${channelTolerance}${query ? ` • Query ${escapeHtml(query)}` : ''}</div>

  <div class="grid">
    <div class="kpi">
      <div class="label">Gzipped Payload</div>
      <div class="val">${formatBytes(domGz)} <span style="color:var(--pass);font-size:14px">(-${gzReductionPct}%)</span></div>
      <div class="subval">Canvas: ${formatBytes(canvasGz)} • Raw DOM ${formatBytes(manifest.dom.rawBytes)} vs ${formatBytes(manifest.canvas.rawBytes)}</div>
    </div>
    <div class="kpi">
      <div class="label">Skiko Footprint</div>
      <div class="val">${formatBytes(manifest.dom.skikoBytes)}</div>
      <div class="subval">Canvas baseline: ${formatBytes(manifest.canvas.skikoBytes)} raw</div>
    </div>
    <div class="kpi">
      <div class="label">Avg Visual Similarity</div>
      <div class="val">${overallAvgSim}%</div>
      <div class="subval">Across ${runs.length} viewport×dpr matrices (tol &gt; ${channelTolerance})</div>
    </div>
    <div class="kpi">
      <div class="label">Wasm Payload (Gzip)</div>
      <div class="val">${formatBytes(manifest.dom.wasmGzipBytes)}</div>
      <div class="subval">Canvas Wasm: ${formatBytes(manifest.canvas.wasmGzipBytes)}</div>
    </div>
  </div>

  ${warningsHtml}
  ${runSections}
</body>
</html>`;
}

async function runForApp(browser, appName, opts) {
  const spec = resolveAppSpec(appName, {
    workspaceDir: opts.workspaceDir,
    projectDir: opts.projectDir,
    modulePath: opts.modulePath,
  });
  const built = buildOrLoadDualEngine(spec, {
    noBuild: opts.noBuild,
    coreVersion: opts.coreVersion || (!spec.inRepo ? readRepoLibVersion() : ''),
  });

  const reportDir = path.join(REPO_ROOT, 'build', 'reports', 'luta', 'engine-parity', spec.name);
  const shotsDir = path.join(reportDir, 'shots');
  fs.rmSync(reportDir, { recursive: true, force: true });
  fs.mkdirSync(shotsDir, { recursive: true });

  const domServer = await startStaticServer(built.domDir);
  const canvasServer = await startStaticServer(built.canvasDir);

  try {
    const runs = [];
    for (const vpName of opts.viewports) {
      const vp = VIEWPORT_PRESETS[vpName];
      if (!vp) throw new Error(`Unknown viewport '${vpName}'. Supported: ${Object.keys(VIEWPORT_PRESETS).join(', ')}`);
      for (const dpr of opts.dprs) {
        console.log(`[engine-parity] Running ${spec.name} @ ${vp.name} (${vp.width}x${vp.height}, dpr=${dpr})...`);
        const result = await runViewportDprMatrix(browser, spec, domServer, canvasServer, vp, dpr, opts, shotsDir);
        runs.push(result);
        const status = result.passed ? 'PASS' : 'FAIL';
        console.log(
          `[engine-parity] ${status} ${spec.name} @ ${vp.name} dpr=${dpr}: avgSimilarity=${result.avgSimilarityPct}%, ` +
            `firstRender(DOM=${result.domFirstRenderMs}ms, CANVAS=${result.canvasFirstRenderMs}ms), ` +
            `scrollFPS(DOM=${result.domScrollPerf.fps}, CANVAS=${result.canvasScrollPerf.fps}), warnings=${result.domWarnings.length}`
        );
        if (!result.passed) {
          for (const f of result.failures) {
            console.error(`  - ${f}`);
          }
        }
      }
    }

    const scorecard = {
      app: spec.name,
      generatedAt: new Date().toISOString(),
      query: opts.query,
      channelTolerance: opts.channelTolerance,
      manifest: built.manifest,
      passed: runs.every((r) => r.passed),
      runs,
    };

    const jsonPath = path.join(reportDir, 'scorecard.json');
    const htmlPath = path.join(reportDir, 'index.html');
    fs.writeFileSync(jsonPath, JSON.stringify(scorecard, null, 2) + '\n', 'utf8');
    fs.writeFileSync(htmlPath, renderHtmlReport(scorecard), 'utf8');
    console.log(`[engine-parity] Report: ${htmlPath}`);
    console.log(`[engine-parity] Scorecard: ${jsonPath}`);
    return scorecard;
  } finally {
    await Promise.all([domServer.close(), canvasServer.close()]);
  }
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const pw = loadPlaywright();
  const browser = await launchChromium(pw.chromium, { headed: opts.headed });
  const scorecards = [];
  try {
    for (const appName of opts.apps) {
      const sc = await runForApp(browser, appName, opts);
      scorecards.push(sc);
    }
  } finally {
    await browser.close().catch(() => {});
  }

  const failed = scorecards.filter((s) => !s.passed);
  assert.equal(
    failed.length,
    0,
    `Engine parity oracle failed for: ${failed.map((f) => f.app).join(', ')}`
  );
  console.log(`[engine-parity] PASS (${scorecards.length} app(s) verified).`);
}

main().catch((err) => {
  console.error('[engine-parity] FAILED:', err.message || err);
  process.exit(1);
});
