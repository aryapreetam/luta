package io.github.aryapreetam.luta.gradle

import java.io.File

internal data class CanvasParityRunConfig(
    val projectName: String,
    val domDistDir: File,
    val canvasDistDir: File,
    val reportDir: File,
    val viewports: List<String>,
    val dprs: List<Double>,
    val channelTolerance: Int,
    val maxDiffPercent: Double?,
    val timeoutMs: Int,
    val query: String,
    val playwrightSearchPaths: List<String>,
)

internal object CanvasParityScriptGenerator {

    fun writeConfigJson(outputFile: File, config: CanvasParityRunConfig) {
        outputFile.parentFile.mkdirs()
        outputFile.writeText(serializeConfig(config))
    }

    internal fun serializeConfig(config: CanvasParityRunConfig): String {
        return buildString {
            appendLine("{")
            appendLine("""  "projectName": ${ParityScriptGenerator.jsonString(config.projectName)},""")
            appendLine("""  "domDistDir": ${ParityScriptGenerator.jsonString(config.domDistDir.absolutePath)},""")
            appendLine("""  "canvasDistDir": ${ParityScriptGenerator.jsonString(config.canvasDistDir.absolutePath)},""")
            appendLine("""  "reportDir": ${ParityScriptGenerator.jsonString(config.reportDir.absolutePath)},""")
            appendLine("""  "viewports": [${config.viewports.joinToString(", ") { ParityScriptGenerator.jsonString(it) }}],""")
            appendLine("""  "dprs": [${config.dprs.joinToString(", ")}],""")
            appendLine("""  "channelTolerance": ${config.channelTolerance},""")
            appendLine("""  "maxDiffPercent": ${config.maxDiffPercent?.toString() ?: "null"},""")
            appendLine("""  "timeoutMs": ${config.timeoutMs},""")
            appendLine("""  "query": ${ParityScriptGenerator.jsonString(config.query)},""")
            appendLine("""  "playwrightSearchPaths": [""")
            config.playwrightSearchPaths.forEachIndexed { idx, p ->
                val comma = if (idx < config.playwrightSearchPaths.lastIndex) "," else ""
                appendLine("""    ${ParityScriptGenerator.jsonString(p)}$comma""")
            }
            appendLine("""  ]""")
            append("}")
            appendLine()
        }
    }

    fun generateRunnerScript(outputFile: File) {
        outputFile.parentFile.mkdirs()
        outputFile.writeText(RUNNER_SCRIPT)
    }

    private val RUNNER_SCRIPT = """
import fs from 'node:fs';
import http from 'node:http';
import os from 'node:os';
import path from 'node:path';
import zlib from 'node:zlib';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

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
  '.db': 'application/octet-stream',
};

const VIEWPORT_PRESETS = {
  desktop: { name: 'desktop', width: 1280, height: 800, isMobile: false, hasTouch: false },
  mobile: { name: 'mobile', width: 390, height: 844, isMobile: true, hasTouch: true },
};

const PNG_SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function pngChunk(type, data) {
  const lenBuf = Buffer.allocUnsafe(4);
  lenBuf.writeUInt32BE(data.length, 0);
  const typeBuf = Buffer.from(type, 'ascii');
  const crcBuf = Buffer.allocUnsafe(4);
  crcBuf.writeUInt32BE(crc32(Buffer.concat([typeBuf, data])), 0);
  return Buffer.concat([lenBuf, typeBuf, data, crcBuf]);
}

function paethPredictor(a, b, c) {
  const p = a + b - c;
  const pa = Math.abs(p - a);
  const pb = Math.abs(p - b);
  const pc = Math.abs(p - c);
  if (pa <= pb && pa <= pc) return a;
  if (pb <= pc) return b;
  return c;
}

export function decodePng(buffer) {
  if (buffer.length < 8 || !buffer.subarray(0, 8).equals(PNG_SIG)) {
    throw new Error('Invalid PNG signature');
  }
  let offset = 8, width = 0, height = 0, bitDepth = 0, colorType = 0;
  const idatChunks = [];
  while (offset + 8 <= buffer.length) {
    const length = buffer.readUInt32BE(offset);
    const type = buffer.toString('ascii', offset + 4, offset + 8);
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd + 4 > buffer.length) throw new Error(`Truncated PNG chunk: ${'$'}{type}`);
    const chunkData = buffer.subarray(dataStart, dataEnd);
    if (type === 'IHDR') {
      width = chunkData.readUInt32BE(0);
      height = chunkData.readUInt32BE(4);
      bitDepth = chunkData[8];
      colorType = chunkData[9];
      if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6) || chunkData[10] !== 0 || chunkData[11] !== 0 || chunkData[12] !== 0) {
        throw new Error(`Unsupported PNG format (${'$'}{width}x${'$'}{height}, bitDepth=${'$'}{bitDepth}, colorType=${'$'}{colorType})`);
      }
    } else if (type === 'IDAT') {
      idatChunks.push(chunkData);
    } else if (type === 'IEND') {
      break;
    }
    offset = dataEnd + 4;
  }
  const inflated = zlib.inflateSync(Buffer.concat(idatChunks));
  const bpp = colorType === 6 ? 4 : 3;
  const stride = width * bpp;
  const recon = new Uint8Array(height * stride);
  for (let y = 0; y < height; y++) {
    const rawRow = y * (1 + stride);
    const filterType = inflated[rawRow];
    const reconRow = y * stride;
    const prevRow = (y - 1) * stride;
    for (let x = 0; x < stride; x++) {
      const raw = inflated[rawRow + 1 + x];
      const a = x >= bpp ? recon[reconRow + x - bpp] : 0;
      const b = y > 0 ? recon[prevRow + x] : 0;
      const c = (x >= bpp && y > 0) ? recon[prevRow + x - bpp] : 0;
      let val = raw;
      if (filterType === 1) val = (raw + a) & 0xff;
      else if (filterType === 2) val = (raw + b) & 0xff;
      else if (filterType === 3) val = (raw + ((a + b) >> 1)) & 0xff;
      else if (filterType === 4) val = (raw + paethPredictor(a, b, c)) & 0xff;
      recon[reconRow + x] = val;
    }
  }
  if (bpp === 4) return { width, height, data: recon };
  const rgba = new Uint8Array(width * height * 4);
  for (let i = 0, j = 0; i < recon.length; i += 3, j += 4) {
    rgba[j] = recon[i]; rgba[j + 1] = recon[i + 1]; rgba[j + 2] = recon[i + 2]; rgba[j + 3] = 255;
  }
  return { width, height, data: rgba };
}

export function encodePngRgba(width, height, rgba) {
  const ihdr = Buffer.allocUnsafe(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
  const stride = width * 4;
  const raw = Buffer.allocUnsafe(height * (1 + stride));
  for (let y = 0; y < height; y++) {
    raw[y * (1 + stride)] = 0;
    Buffer.from(rgba.buffer, rgba.byteOffset + y * stride, stride).copy(raw, y * (1 + stride) + 1);
  }
  const idat = zlib.deflateSync(raw, { level: 6 });
  return Buffer.concat([PNG_SIG, pngChunk('IHDR', ihdr), pngChunk('IDAT', idat), pngChunk('IEND', Buffer.alloc(0))]);
}

export function analyzeImageContent(img) {
  const { width, height, data } = img;
  if (width <= 0 || height <= 0) return { isBlank: true, uniqueBuckets: 0, nonBackgroundRatio: 0 };
  const bgR = data[0], bgG = data[1], bgB = data[2];
  const buckets = new Set();
  let sampled = 0, nonBg = 0;
  const stepX = width > 800 ? 2 : 1;
  const stepY = height > 800 ? 2 : 1;
  for (let y = 0; y < height; y += stepY) {
    const rowOff = y * width * 4;
    for (let x = 0; x < width; x += stepX) {
      const idx = rowOff + x * 4;
      const r = data[idx], g = data[idx + 1], b = data[idx + 2];
      sampled++;
      const bucket = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
      if (buckets.size < 64) buckets.add(bucket);
      if (Math.abs(r - bgR) > 12 || Math.abs(g - bgG) > 12 || Math.abs(b - bgB) > 12) nonBg++;
    }
  }
  const ratio = sampled > 0 ? nonBg / sampled : 0;
  return { isBlank: buckets.size <= 1 || (nonBg < 24 && ratio < 0.002), uniqueBuckets: buckets.size, nonBackgroundPixels: nonBg, nonBackgroundRatio: Number(ratio.toFixed(5)) };
}

export function diffAndStitchPngs(domPngBuf, canvasPngBuf, opts = {}) {
  const channelTolerance = typeof opts.channelTolerance === 'number' ? opts.channelTolerance : 24;
  const dividerPx = 2;
  const domImg = decodePng(domPngBuf);
  const canvasImg = decodePng(canvasPngBuf);
  const domContent = analyzeImageContent(domImg);
  const canvasContent = analyzeImageContent(canvasImg);
  const width = Math.max(domImg.width, canvasImg.width);
  const height = Math.max(domImg.height, canvasImg.height);
  const totalPixels = width * height;
  const heatmapRgba = new Uint8Array(totalPixels * 4);
  let diffPixels = 0, aaOnlyPixels = 0, sumMaxDelta = 0;

  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const outIdx = (y * width + x) * 4;
      if (x >= domImg.width || y >= domImg.height || x >= canvasImg.width || y >= canvasImg.height) {
        diffPixels++; sumMaxDelta += 255;
        heatmapRgba[outIdx] = 255; heatmapRgba[outIdx + 1] = 0; heatmapRgba[outIdx + 2] = 68; heatmapRgba[outIdx + 3] = 255;
        continue;
      }
      const dIdx = (y * domImg.width + x) * 4;
      const cIdx = (y * canvasImg.width + x) * 4;
      const maxDelta = Math.max(
        Math.abs(domImg.data[dIdx] - canvasImg.data[cIdx]),
        Math.abs(domImg.data[dIdx + 1] - canvasImg.data[cIdx + 1]),
        Math.abs(domImg.data[dIdx + 2] - canvasImg.data[cIdx + 2]),
        Math.abs(domImg.data[dIdx + 3] - canvasImg.data[cIdx + 3])
      );
      sumMaxDelta += maxDelta;
      if (maxDelta > channelTolerance) {
        diffPixels++;
        const intensity = Math.min(1, (maxDelta - channelTolerance) / (255 - channelTolerance));
        heatmapRgba[outIdx] = 255;
        heatmapRgba[outIdx + 1] = Math.round(92 * (1 - intensity));
        heatmapRgba[outIdx + 2] = Math.round(68 * intensity);
        heatmapRgba[outIdx + 3] = 255;
      } else if (maxDelta > 0) {
        aaOnlyPixels++;
        const luma = Math.round(0.299 * canvasImg.data[cIdx] + 0.587 * canvasImg.data[cIdx + 1] + 0.114 * canvasImg.data[cIdx + 2]);
        const base = Math.round(255 - (255 - luma) * 0.28);
        heatmapRgba[outIdx] = Math.min(255, base + 12);
        heatmapRgba[outIdx + 1] = Math.max(0, base - 4);
        heatmapRgba[outIdx + 2] = Math.max(0, base - 24);
        heatmapRgba[outIdx + 3] = 255;
      } else {
        const luma = Math.round(0.299 * canvasImg.data[cIdx] + 0.587 * canvasImg.data[cIdx + 1] + 0.114 * canvasImg.data[cIdx + 2]);
        const dimmed = Math.round(255 - (255 - luma) * 0.25);
        heatmapRgba[outIdx] = dimmed; heatmapRgba[outIdx + 1] = dimmed; heatmapRgba[outIdx + 2] = dimmed; heatmapRgba[outIdx + 3] = 255;
      }
    }
  }

  const stitchedW = width * 3 + dividerPx * 2;
  const stitchedRgba = new Uint8Array(stitchedW * height * 4);
  const panel2X = width + dividerPx;
  const panel3X = width * 2 + dividerPx * 2;
  for (let y = 0; y < height; y++) {
    const rowBase = y * stitchedW * 4;
    for (let d = 0; d < dividerPx; d++) {
      const div1 = rowBase + (width + d) * 4;
      stitchedRgba[div1] = 51; stitchedRgba[div1 + 1] = 65; stitchedRgba[div1 + 2] = 85; stitchedRgba[div1 + 3] = 255;
      const div2 = rowBase + (width * 2 + dividerPx + d) * 4;
      stitchedRgba[div2] = 51; stitchedRgba[div2 + 1] = 65; stitchedRgba[div2 + 2] = 85; stitchedRgba[div2 + 3] = 255;
    }
    if (y < domImg.height) stitchedRgba.set(domImg.data.subarray(y * domImg.width * 4, (y + 1) * domImg.width * 4), rowBase);
    if (y < canvasImg.height) stitchedRgba.set(canvasImg.data.subarray(y * canvasImg.width * 4, (y + 1) * canvasImg.width * 4), rowBase + panel2X * 4);
    stitchedRgba.set(heatmapRgba.subarray(y * width * 4, (y + 1) * width * 4), rowBase + panel3X * 4);
  }
  const pixelDiffPct = totalPixels > 0 ? Number(((diffPixels * 100) / totalPixels).toFixed(3)) : 0;
  const aaOnlyPct = totalPixels > 0 ? Number(((aaOnlyPixels * 100) / totalPixels).toFixed(3)) : 0;
  const similarityPct = Number(Math.max(0, 100 - pixelDiffPct).toFixed(2));
  const meanChannelDelta = totalPixels > 0 ? Number((sumMaxDelta / totalPixels).toFixed(2)) : 0;
  return {
    width, height, domContent, canvasContent, channelTolerance, totalPixels, diffPixels, aaOnlyPixels,
    pixelDiffPct, aaOnlyPct, similarityPct, meanChannelDelta,
    stitchedPngBuffer: encodePngRgba(stitchedW, height, stitchedRgba),
  };
}

export function isSkikoArtifactName(fileName) {
  const lower = String(fileName || '').toLowerCase();
  return lower === 'skiko.wasm' || lower === 'skiko.mjs' || lower === 'skikod8.mjs' || lower === 'js-reexport-symbols.mjs' || /^skiko[\w.-]*\.wasm$/.test(lower);
}

export function isSkikoWasmBuffer(buf) {
  if (!buf || buf.length < 8) return false;
  try {
    const mod = new WebAssembly.Module(buf);
    return WebAssembly.Module.exports(mod).some((e) => e.name.startsWith('org_jetbrains_skia_') || e.name.startsWith('org_jetbrains_skiko_'));
  } catch (_) {
    return buf.includes('org_jetbrains_skia_');
  }
}

export function measureDistributionBytes(distDir) {
  const files = [];
  const walk = (d) => {
    if (!fs.existsSync(d)) return;
    for (const entry of fs.readdirSync(d, { withFileTypes: true })) {
      const full = path.join(d, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (entry.isFile()) files.push(full);
    }
  };
  walk(distDir);
  let rawBytes = 0, gzipBytes = 0, wasmRawBytes = 0, wasmGzipBytes = 0, skikoBytes = 0, filesCount = 0;
  const skikoFiles = [];
  for (const filePath of files.sort()) {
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
      if (!isSkiko && isSkikoWasmBuffer(buf)) isSkiko = true;
    }
    if (isSkiko) {
      skikoBytes += buf.length;
      skikoFiles.push(path.relative(distDir, filePath));
    }
  }
  return { rawBytes, gzipBytes, wasmRawBytes, wasmGzipBytes, skikoBytes, skikoFiles, filesCount };
}

function loadPlaywright(searchPaths) {
  const candidates = [];
  if (process.env.LUTA_PLAYWRIGHT_PATH) candidates.push(process.env.LUTA_PLAYWRIGHT_PATH);
  if (Array.isArray(searchPaths)) candidates.push(...searchPaths);
  for (const dir of candidates) {
    if (!dir || !fs.existsSync(dir)) continue;
    for (const pkg of ['playwright-core', 'playwright']) {
      const pkgRoot = path.basename(dir) === pkg ? dir : path.join(dir, pkg);
      const pkgJson = path.join(pkgRoot, 'package.json');
      if (fs.existsSync(pkgJson)) return createRequire(pkgJson)(pkgRoot);
    }
  }
  throw new Error('Unable to locate playwright-core or playwright. Install playwright-core or set LUTA_PLAYWRIGHT_PATH.');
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
      .filter((n) => n.startsWith('chromium_headless_shell-') || n.startsWith('chromium-'))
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
  return ['/Applications/Google Chrome.app/Contents/MacOS/Google Chrome', '/Applications/Chromium.app/Contents/MacOS/Chromium', '/usr/bin/google-chrome', '/usr/bin/chromium'].find((p) => fs.existsSync(p)) || null;
}

async function launchChromium(chromium) {
  const args = ['--no-sandbox', '--disable-dev-shm-usage', '--use-gl=angle', '--use-angle=swiftshader', '--enable-webgl'];
  if (process.env.LUTA_CHROME_EXECUTABLE && fs.existsSync(process.env.LUTA_CHROME_EXECUTABLE)) {
    return chromium.launch({ headless: true, executablePath: process.env.LUTA_CHROME_EXECUTABLE, args });
  }
  try {
    return await chromium.launch({ headless: true, args });
  } catch (err) {
    const fallback = findCachedChromiumExecutable();
    if (fallback) return chromium.launch({ headless: true, executablePath: fallback, args });
    throw err;
  }
}

function startStaticServer(dir) {
  const base = path.resolve(dir);
  const server = http.createServer((req, res) => {
    const pathname = decodeURIComponent(new URL(req.url || '/', 'http://127.0.0.1').pathname);
    const rel = pathname === '/' ? 'index.html' : pathname.replace(/^\/+/, '');
    const file = path.resolve(base, rel);
    res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
    res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    res.setHeader('Cache-Control', 'no-cache');
    if ((file === base || file.startsWith(base + path.sep)) && fs.existsSync(file) && fs.statSync(file).isFile()) {
      const ext = path.extname(file).toLowerCase();
      res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
      fs.createReadStream(file).pipe(res);
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });
  return new Promise((resolve, reject) => {
    server.on('error', reject);
    server.listen(0, '127.0.0.1', () => {
      resolve({
        url: `http://127.0.0.1:${'$'}{server.address().port}/`,
        close: async () => {
          try { server.closeAllConnections?.(); } catch (_) {}
          await new Promise((r) => server.close(() => r()));
        },
      });
    });
  });
}

function formatBytes(b) {
  if (b >= 1024 * 1024) return `${'$'}{(b / (1024 * 1024)).toFixed(2)} MB`;
  if (b >= 1024) return `${'$'}{(b / 1024).toFixed(1)} KiB`;
  return `${'$'}{b} B`;
}

function escapeHtml(s) {
  return String(s ?? '').replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
}

async function waitForDomSettle(page, timeoutMs) {
  const start = Date.now();
  await page.waitForSelector('[data-luta-node]', { timeout: timeoutMs });
  const firstMs = Date.now() - start;
  await page.evaluate(async () => {
    if (document.fonts?.ready) await document.fonts.ready.catch(() => {});
    const deadline = performance.now() + 2500;
    let last = '';
    let stable = 0;
    while (performance.now() < deadline && stable < 8) {
      await new Promise((r) => requestAnimationFrame(r));
      const nodes = document.querySelectorAll('[data-luta-node]');
      let sig = `${'$'}{nodes.length}|`;
      for (let i = 0; i < Math.min(nodes.length, 50); i++) {
        const r = nodes[i].getBoundingClientRect();
        sig += `${'$'}{Math.round(r.x)},${'$'}{Math.round(r.y)},${'$'}{Math.round(r.width)},${'$'}{Math.round(r.height)};`;
      }
      if (sig === last) stable++; else { stable = 0; last = sig; }
    }
  });
  return firstMs;
}

async function waitForCanvasSettle(page, timeoutMs) {
  const start = Date.now();
  await page.waitForFunction(() => {
    const find = (root, out = []) => {
      if (!root) return out;
      for (const el of root.querySelectorAll('*')) {
        if (el.tagName === 'CANVAS') out.push(el);
        if (el.shadowRoot) find(el.shadowRoot, out);
      }
      return out;
    };
    return find(document).some((c) => c.width > 0 && c.height > 0);
  }, { timeout: timeoutMs });
  const firstMs = Date.now() - start;
  await page.waitForTimeout(1200);
  return firstMs;
}

async function inspectDomHealth(page) {
  return page.evaluate(() => {
    const canvasCount = document.querySelectorAll('canvas').length;
    const domNodeCount = document.querySelectorAll('[data-luta-node]').length;
    const vw = window.innerWidth, vh = window.innerHeight;
    let visibleTextCount = 0, opaqueTextCount = 0;
    for (const span of document.querySelectorAll('span[data-luta-text]')) {
      if (!(span.textContent || '').trim()) continue;
      const r = span.getBoundingClientRect();
      if (r.width <= 0 || r.height <= 0 || r.right <= 0 || r.bottom <= 0 || r.left >= vw || r.top >= vh) continue;
      visibleTextCount++;
      let op = 1, cur = span;
      while (cur && cur.nodeType === 1) {
        const cs = getComputedStyle(cur);
        if (cs.display === 'none' || cs.visibility === 'hidden') { op = 0; break; }
        const v = parseFloat(cs.opacity);
        if (!Number.isNaN(v)) op *= v;
        cur = cur.parentElement;
      }
      if (op >= 0.95) opaqueTextCount++;
    }
    return {
      domNodeCount,
      canvasCount,
      visibleTextCount,
      opaqueTextCount,
      effectiveOpacityRatio: visibleTextCount > 0 ? Number((opaqueTextCount / visibleTextCount).toFixed(3)) : 1,
    };
  });
}

async function startFrameTimer(page) {
  await page.evaluate(() => {
    const deltas = [];
    let running = true, last = performance.now();
    const tick = (now) => {
      if (!running) return;
      const dt = now - last; last = now;
      if (dt > 0 && dt < 2000) deltas.push(dt);
      requestAnimationFrame(tick);
    };
    window.__lutaTimer = {
      stop: () => {
        running = false;
        const s = [...deltas].sort((a, b) => a - b);
        if (!s.length) return { frames: 0, fps: 0, p50Ms: 0, p95Ms: 0, droppedFrames: 0 };
        const avg = s.reduce((a, b) => a + b, 0) / s.length;
        return {
          frames: s.length,
          fps: Number((1000 / avg).toFixed(1)),
          p50Ms: Number(s[Math.floor(s.length * 0.5)].toFixed(2)),
          p95Ms: Number(s[Math.min(s.length - 1, Math.floor(s.length * 0.95))].toFixed(2)),
          droppedFrames: s.filter((v) => v > 25).length,
        };
      },
    };
    requestAnimationFrame(tick);
  });
}

async function stopFrameTimer(page) {
  return page.evaluate(() => {
    const t = window.__lutaTimer;
    delete window.__lutaTimer;
    return t ? t.stop() : { frames: 0, fps: 0, p50Ms: 0, p95Ms: 0, droppedFrames: 0 };
  });
}

async function cdpScroll(cdp, vp) {
  const x = Math.round(vp.width * 0.5);
  if (vp.hasTouch) {
    const y0 = Math.round(vp.height * 0.72), y1 = Math.round(vp.height * 0.25);
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x, y: y0, id: 1 }] });
    for (let i = 1; i <= 12; i++) {
      await cdp.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x, y: Math.round(y0 + ((y1 - y0) * i) / 12), id: 1 }] });
      await new Promise((r) => setTimeout(r, 18));
    }
    await cdp.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  } else {
    for (let i = 0; i < 6; i++) {
      await cdp.send('Input.dispatchMouseEvent', { type: 'mouseWheel', x, y: Math.round(vp.height * 0.5), deltaX: 0, deltaY: 90 });
      await new Promise((r) => setTimeout(r, 32));
    }
  }
}

async function runMatrix(browser, config, domSrv, canvasSrv, vp, dpr, shotsDir) {
  const ctxOpts = { viewport: { width: vp.width, height: vp.height }, deviceScaleFactor: dpr, isMobile: vp.isMobile, hasTouch: vp.hasTouch };
  const [domCtx, canvasCtx] = await Promise.all([browser.newContext(ctxOpts), browser.newContext(ctxOpts)]);
  const domErrors = [], canvasErrors = [], domWarnings = [];
  try {
    const [domPage, canvasPage] = await Promise.all([domCtx.newPage(), canvasCtx.newPage()]);
    const [domCdp, canvasCdp] = await Promise.all([domCtx.newCDPSession(domPage), canvasCtx.newCDPSession(canvasPage)]);
    domPage.on('pageerror', (e) => domErrors.push(e.message || String(e)));
    canvasPage.on('pageerror', (e) => canvasErrors.push(e.message || String(e)));
    domPage.on('console', (m) => {
      const t = m.text();
      if (/IrLinkageError|Error was captured in composition|Expected length, "Infinity"/i.test(t)) domErrors.push(t.split('\n')[0]);
      else if (m.type() === 'warning' || t.includes('[luta]')) domWarnings.push(t);
    });
    canvasPage.on('console', (m) => {
      const t = m.text();
      if (/IrLinkageError|Error was captured in composition/i.test(t)) canvasErrors.push(t.split('\n')[0]);
    });

    const q = config.query || '';
    await Promise.all([
      domPage.goto(domSrv.url + q, { waitUntil: 'domcontentloaded', timeout: config.timeoutMs }),
      canvasPage.goto(canvasSrv.url + q, { waitUntil: 'domcontentloaded', timeout: config.timeoutMs }),
    ]);
    const [domFirstRenderMs, canvasFirstRenderMs] = await Promise.all([
      waitForDomSettle(domPage, config.timeoutMs),
      waitForCanvasSettle(canvasPage, config.timeoutMs),
    ]);

    const checkpoints = [];
    const capture = async (name, extra = {}) => {
      const [domPng, canvasPng, domHealth] = await Promise.all([
        domPage.screenshot({ type: 'png' }),
        canvasPage.screenshot({ type: 'png' }),
        inspectDomHealth(domPage),
      ]);
      const diff = diffAndStitchPngs(domPng, canvasPng, { channelTolerance: config.channelTolerance });
      const shotFile = `${'$'}{vp.name}-dpr${'$'}{dpr}-${'$'}{name}-stitched.png`;
      fs.writeFileSync(path.join(shotsDir, shotFile), diff.stitchedPngBuffer);
      const failures = [];
      if (domHealth.canvasCount !== 0) failures.push(`DOM rendered ${'$'}{domHealth.canvasCount} <canvas> element(s)`);
      if (domHealth.domNodeCount <= 0) failures.push('DOM rendered 0 [data-luta-node] elements');
      if (diff.domContent.isBlank) failures.push('DOM screenshot appears blank');
      if (diff.canvasContent.isBlank) failures.push('CANVAS screenshot appears blank');
      if (domHealth.visibleTextCount > 0 && domHealth.effectiveOpacityRatio < 0.95) failures.push(`DOM opacity ratio ${'$'}{domHealth.effectiveOpacityRatio} < 0.95`);
      if (config.maxDiffPercent !== null && diff.pixelDiffPct > config.maxDiffPercent) failures.push(`pixelDiffPct ${'$'}{diff.pixelDiffPct}% > ${'$'}{config.maxDiffPercent}%`);
      checkpoints.push({
        name, shotRelPath: `shots/${'$'}{shotFile}`, similarityPct: diff.similarityPct, pixelDiffPct: diff.pixelDiffPct,
        aaOnlyPct: diff.aaOnlyPct, domHealth, failures, ...extra,
      });
    };

    await capture('initial');
    await Promise.all([startFrameTimer(domPage), startFrameTimer(canvasPage)]);
    await Promise.all([cdpScroll(domCdp, vp), cdpScroll(canvasCdp, vp)]);
    await Promise.all([domPage.waitForTimeout(dpr >= 2 && !vp.hasTouch ? 800 : 500), canvasPage.waitForTimeout(dpr >= 2 && !vp.hasTouch ? 800 : 500)]);
    const [domScrollPerf, canvasScrollPerf] = await Promise.all([stopFrameTimer(domPage), stopFrameTimer(canvasPage)]);
    await capture('post-scroll', { domScrollPerf, canvasScrollPerf });

    await Promise.all([
      domPage.reload({ waitUntil: 'domcontentloaded', timeout: config.timeoutMs }),
      canvasPage.reload({ waitUntil: 'domcontentloaded', timeout: config.timeoutMs }),
    ]);
    await Promise.all([waitForDomSettle(domPage, config.timeoutMs), waitForCanvasSettle(canvasPage, config.timeoutMs)]);
    await capture('post-reload');

    const failures = [];
    if (domErrors.length) failures.push(`DOM errors: ${'$'}{domErrors.join(' | ')}`);
    if (canvasErrors.length) failures.push(`CANVAS errors: ${'$'}{canvasErrors.join(' | ')}`);
    for (const cp of checkpoints) for (const f of cp.failures) failures.push(`[${'$'}{cp.name}] ${'$'}{f}`);
    const avgSimilarityPct = Number((checkpoints.reduce((a, c) => a + c.similarityPct, 0) / Math.max(1, checkpoints.length)).toFixed(2));
    return {
      viewport: vp.name, width: vp.width, height: vp.height, dpr, domFirstRenderMs, canvasFirstRenderMs,
      domScrollPerf, canvasScrollPerf, avgSimilarityPct, domErrors, canvasErrors,
      domWarnings: [...new Set(domWarnings)], checkpoints, passed: failures.length === 0, failures,
    };
  } finally {
    await Promise.all([domCtx.close().catch(() => {}), canvasCtx.close().catch(() => {})]);
  }
}

function renderHtml(scorecard) {
  const { projectName, domMetrics, canvasMetrics, runs, generatedAt, channelTolerance } = scorecard;
  const gzPct = canvasMetrics.gzipBytes > 0 ? Number((((canvasMetrics.gzipBytes - domMetrics.gzipBytes) / canvasMetrics.gzipBytes) * 100).toFixed(1)) : 0;
  const avgSim = Number((runs.reduce((a, r) => a + r.avgSimilarityPct, 0) / Math.max(1, runs.length)).toFixed(2));
  const warnings = [...new Set(runs.flatMap((r) => r.domWarnings))];
  const sections = runs.map((r) => `
    <section>
      <h2>${'$'}{escapeHtml(r.viewport.toUpperCase())} (${'$'}{r.width}x${'$'}{r.height}, dpr=${'$'}{r.dpr}) <span class="badge ${'$'}{r.passed ? 'pass' : 'fail'}">${'$'}{r.passed ? 'PASS' : 'FAIL'}</span></h2>
      <div class="meta">Similarity: <b>${'$'}{r.avgSimilarityPct}%</b> • First render: DOM <b>${'$'}{r.domFirstRenderMs}ms</b> vs CANVAS <b>${'$'}{r.canvasFirstRenderMs}ms</b> • Scroll: DOM <b>${'$'}{r.domScrollPerf.fps} FPS</b> vs CANVAS <b>${'$'}{r.canvasScrollPerf.fps} FPS</b></div>
      ${'$'}{r.checkpoints.map((cp) => `
        <details open class="card ${'$'}{cp.failures.length ? 'fail' : 'pass'}">
          <summary><strong>${'$'}{escapeHtml(cp.name)}</strong> <span class="pill">Similarity ${'$'}{cp.similarityPct}%</span> <span class="pill">Diff(&gt;${'$'}{channelTolerance}) ${'$'}{cp.pixelDiffPct}%</span> <span class="pill">DOM nodes ${'$'}{cp.domHealth.domNodeCount}</span></summary>
          ${'$'}{cp.failures.length ? `<div class="errs">${'$'}{cp.failures.map((f) => `<div>• ${'$'}{escapeHtml(f)}</div>`).join('')}</div>` : ''}
          <div class="labels"><span>Engine.DOM</span><span>Engine.CANVAS</span><span>Diff Heatmap</span></div>
          <img src="${'$'}{escapeHtml(cp.shotRelPath)}" alt="${'$'}{escapeHtml(cp.name)}" />
        </details>`).join('')}
    </section>`).join('');
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><title>Luta Canvas Parity — ${'$'}{escapeHtml(projectName)}</title>
<style>
  :root{color-scheme:dark;--bg:#0b1120;--panel:#111827;--border:#1f2937;--text:#e5e7eb;--muted:#9ca3af;--pass:#10b981;--fail:#ef4444}
  body{margin:0;padding:24px;background:var(--bg);color:var(--text);font:14px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,sans-serif}
  .grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(200px,1fr));gap:12px;margin:16px 0 20px}
  .kpi{background:var(--panel);border:1px solid var(--border);border-radius:10px;padding:14px}.kpi .l{font-size:12px;color:var(--muted);text-transform:uppercase}.kpi .v{font-size:20px;font-weight:700}
  .badge{padding:2px 8px;border-radius:999px;font-size:11px;font-weight:700}.pass{color:var(--pass)}.fail{color:var(--fail)}
  .meta{color:var(--muted);margin-bottom:10px}.card{background:var(--panel);border:1px solid var(--border);border-radius:10px;padding:12px;margin-bottom:14px}
  .pill{background:#1f2937;padding:2px 8px;border-radius:6px;font-size:12px;margin-left:6px}
  .labels{display:grid;grid-template-columns:1fr 1fr 1fr;text-align:center;color:var(--muted);font-size:12px;margin:8px 0 4px}
  img{width:100%;height:auto;border-radius:6px;border:1px solid var(--border);background:#fff}
  .errs{margin-top:8px;padding:8px;background:rgba(239,68,68,0.12);color:#fca5a5;border-radius:6px}
</style></head><body>
  <h1>Luta Canvas Parity Report — ${'$'}{escapeHtml(projectName)} <span class="badge ${'$'}{scorecard.passed ? 'pass' : 'fail'}">${'$'}{scorecard.passed ? 'PASS' : 'FAIL'}</span></h1>
  <div class="meta">Generated ${'$'}{escapeHtml(generatedAt)} • Anti-alias tolerance &gt; ${'$'}{channelTolerance} • Warnings: ${'$'}{warnings.length}</div>
  <div class="grid">
    <div class="kpi"><div class="l">Gzipped Payload</div><div class="v">${'$'}{formatBytes(domMetrics.gzipBytes)} (-${'$'}{gzPct}%)</div><div class="meta">Canvas: ${'$'}{formatBytes(canvasMetrics.gzipBytes)}</div></div>
    <div class="kpi"><div class="l">Skiko Footprint</div><div class="v">${'$'}{formatBytes(domMetrics.skikoBytes)}</div><div class="meta">Canvas baseline: ${'$'}{formatBytes(canvasMetrics.skikoBytes)}</div></div>
    <div class="kpi"><div class="l">Avg Similarity</div><div class="v">${'$'}{avgSim}%</div><div class="meta">Across ${'$'}{runs.length} matrices</div></div>
  </div>
  ${'$'}{warnings.length ? `<div class="card"><strong>Warnings (${'$'}{warnings.length}):</strong><ul>${'$'}{warnings.map((w) => `<li><code>${'$'}{escapeHtml(w)}</code></li>`).join('')}</ul></div>` : ''}
  ${'$'}{sections}
</body></html>`;
}

async function runCli(configPath) {
  const config = JSON.parse(fs.readFileSync(configPath, 'utf8'));
  const domMetrics = measureDistributionBytes(config.domDistDir);
  const canvasMetrics = measureDistributionBytes(config.canvasDistDir);
  if (domMetrics.skikoBytes !== 0) {
    throw new Error(`DOM build violated Zero-Skiko invariant (${'$'}{domMetrics.skikoFiles.join(', ')})`);
  }
  if (canvasMetrics.skikoBytes <= 0) {
    throw new Error('CANVAS baseline build contains 0 B Skiko — expected real Skiko Canvas output.');
  }

  const shotsDir = path.join(config.reportDir, 'shots');
  fs.rmSync(config.reportDir, { recursive: true, force: true });
  fs.mkdirSync(shotsDir, { recursive: true });

  const pw = loadPlaywright(config.playwrightSearchPaths);
  const browser = await launchChromium(pw.chromium);
  const [domSrv, canvasSrv] = await Promise.all([startStaticServer(config.domDistDir), startStaticServer(config.canvasDistDir)]);
  try {
    const runs = [];
    for (const vpName of config.viewports) {
      const vp = VIEWPORT_PRESETS[vpName.toLowerCase()];
      if (!vp) throw new Error(`Unknown viewport '${'$'}{vpName}'. Expected desktop or mobile.`);
      for (const dpr of config.dprs) {
        const res = await runMatrix(browser, config, domSrv, canvasSrv, vp, dpr, shotsDir);
        runs.push(res);
        console.log(`[luta-canvas-parity] ${'$'}{res.passed ? 'PASS' : 'FAIL'} ${'$'}{config.projectName} @ ${'$'}{vp.name} dpr=${'$'}{dpr}: similarity=${'$'}{res.avgSimilarityPct}%, firstRender(DOM=${'$'}{res.domFirstRenderMs}ms, CANVAS=${'$'}{res.canvasFirstRenderMs}ms)`);
      }
    }
    const scorecard = {
      projectName: config.projectName,
      generatedAt: new Date().toISOString(),
      channelTolerance: config.channelTolerance,
      domMetrics,
      canvasMetrics,
      passed: runs.every((r) => r.passed),
      runs,
    };
    fs.writeFileSync(path.join(config.reportDir, 'scorecard.json'), JSON.stringify(scorecard, null, 2) + '\n', 'utf8');
    fs.writeFileSync(path.join(config.reportDir, 'index.html'), renderHtml(scorecard), 'utf8');
    if (!scorecard.passed) {
      const details = runs.flatMap((r) => r.failures).join('\n - ');
      throw new Error(`Canvas parity checks failed:\n - ${'$'}{details}`);
    }
  } finally {
    await Promise.all([domSrv.close(), canvasSrv.close(), browser.close().catch(() => {})]);
  }
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const cfgPath = process.argv[2];
  if (!cfgPath) {
    console.error('Usage: node run-canvas-parity.mjs <config.json>');
    process.exit(1);
  }
  runCli(cfgPath).catch((err) => {
    console.error('[luta-canvas-parity] FAILED:', err.message || err);
    process.exit(1);
  });
}
""".trimIndent() + "\n"
}
