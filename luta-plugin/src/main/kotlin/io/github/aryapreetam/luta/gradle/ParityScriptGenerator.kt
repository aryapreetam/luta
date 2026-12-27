package io.github.aryapreetam.luta.gradle

import java.io.File

internal data class ParityTargetConfig(
    val outputDir: File,
    val entryFileName: String,
    val resourcesDir: File?,
    val processedResourcesDir: File?,
    val nodeModulesDir: File?,
)

internal data class ParityRunConfig(
    val projectName: String,
    val reportDir: File,
    val viewportWidth: Int,
    val viewportHeight: Int,
    val deviceScaleFactor: Double,
    val rectTolerancePx: Double,
    val maxPixelDiffPercent: Double,
    val timeoutMs: Int,
    val playwrightSearchPaths: List<String>,
    val excludedResourceNames: List<String>,
    val js: ParityTargetConfig,
    val wasmJs: ParityTargetConfig,
)

internal object ParityScriptGenerator {

    fun writeConfigJson(outputFile: File, config: ParityRunConfig) {
        outputFile.parentFile.mkdirs()
        outputFile.writeText(serializeConfig(config))
    }

    internal fun serializeConfig(config: ParityRunConfig): String {
        return buildString {
            appendLine("{")
            appendLine("""  "projectName": ${jsonString(config.projectName)},""")
            appendLine("""  "reportDir": ${jsonString(config.reportDir.absolutePath)},""")
            appendLine("""  "viewport": {""")
            appendLine("""    "width": ${config.viewportWidth},""")
            appendLine("""    "height": ${config.viewportHeight},""")
            appendLine("""    "deviceScaleFactor": ${config.deviceScaleFactor}""")
            appendLine("""  },""")
            appendLine("""  "rectTolerancePx": ${config.rectTolerancePx},""")
            appendLine("""  "maxPixelDiffPercent": ${config.maxPixelDiffPercent},""")
            appendLine("""  "timeoutMs": ${config.timeoutMs},""")
            appendLine("""  "playwrightSearchPaths": [""")
            config.playwrightSearchPaths.forEachIndexed { idx, path ->
                val comma = if (idx < config.playwrightSearchPaths.lastIndex) "," else ""
                appendLine("""    ${jsonString(path)}$comma""")
            }
            appendLine("""  ],""")
            appendLine("""  "excludedResourceNames": [""")
            config.excludedResourceNames.forEachIndexed { idx, name ->
                val comma = if (idx < config.excludedResourceNames.lastIndex) "," else ""
                appendLine("""    ${jsonString(name)}$comma""")
            }
            appendLine("""  ],""")
            appendLine("""  "js": ${serializeTarget(config.js)},""")
            appendLine("""  "wasmJs": ${serializeTarget(config.wasmJs)}""")
            append("}")
            appendLine()
        }
    }

    private fun serializeTarget(target: ParityTargetConfig): String {
        return buildString {
            appendLine("{")
            appendLine("""    "outputDir": ${jsonString(target.outputDir.absolutePath)},""")
            appendLine("""    "entryFileName": ${jsonString(target.entryFileName)},""")
            appendLine("""    "resourcesDir": ${jsonNullableString(target.resourcesDir?.absolutePath)},""")
            appendLine("""    "processedResourcesDir": ${jsonNullableString(target.processedResourcesDir?.absolutePath)},""")
            appendLine("""    "nodeModulesDir": ${jsonNullableString(target.nodeModulesDir?.absolutePath)}""")
            append("  }")
        }
    }

    private fun jsonNullableString(value: String?): String =
        if (value == null) "null" else jsonString(value)

    internal fun jsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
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
};

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) {
      c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    }
    table[n] = c >>> 0;
  }
  return table;
})();

function crc32(buf) {
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) {
    c = CRC_TABLE[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  }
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
  const PNG_SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
  if (buffer.length < 8 || !buffer.subarray(0, 8).equals(PNG_SIG)) {
    throw new Error('Invalid PNG signature');
  }
  let offset = 8;
  let width = 0;
  let height = 0;
  let bitDepth = 0;
  let colorType = 0;
  let interlace = 0;
  const idatChunks = [];

  while (offset + 8 <= buffer.length) {
    const length = buffer.readUInt32BE(offset);
    const type = buffer.toString('ascii', offset + 4, offset + 8);
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd + 4 > buffer.length) {
      throw new Error(`Truncated PNG chunk: ${'$'}{type}`);
    }
    const chunkData = buffer.subarray(dataStart, dataEnd);
    if (type === 'IHDR') {
      width = chunkData.readUInt32BE(0);
      height = chunkData.readUInt32BE(4);
      bitDepth = chunkData[8];
      colorType = chunkData[9];
      const compression = chunkData[10];
      const filterMethod = chunkData[11];
      interlace = chunkData[12];
      if (bitDepth !== 8 || (colorType !== 2 && colorType !== 6) || compression !== 0 || filterMethod !== 0 || interlace !== 0) {
        throw new Error(`Unsupported PNG format (width=${'$'}{width}, height=${'$'}{height}, bitDepth=${'$'}{bitDepth}, colorType=${'$'}{colorType}, interlace=${'$'}{interlace})`);
      }
    } else if (type === 'IDAT') {
      idatChunks.push(chunkData);
    } else if (type === 'IEND') {
      break;
    }
    offset = dataEnd + 4;
  }

  if (width <= 0 || height <= 0 || idatChunks.length === 0) {
    throw new Error('Malformed PNG: missing IHDR or IDAT chunks');
  }

  const inflated = zlib.inflateSync(Buffer.concat(idatChunks));
  const bpp = colorType === 6 ? 4 : 3;
  const stride = width * bpp;
  const expectedLen = height * (1 + stride);
  if (inflated.length !== expectedLen) {
    throw new Error(`Unexpected inflated PNG byte length: got ${'$'}{inflated.length}, expected ${'$'}{expectedLen}`);
  }

  const recon = new Uint8Array(height * stride);
  for (let y = 0; y < height; y++) {
    const rawRowStart = y * (1 + stride);
    const filterType = inflated[rawRowStart];
    const reconRowStart = y * stride;
    const prevRowStart = (y - 1) * stride;
    for (let x = 0; x < stride; x++) {
      const raw = inflated[rawRowStart + 1 + x];
      const a = x >= bpp ? recon[reconRowStart + x - bpp] : 0;
      const b = y > 0 ? recon[prevRowStart + x] : 0;
      const c = (x >= bpp && y > 0) ? recon[prevRowStart + x - bpp] : 0;
      let val = raw;
      if (filterType === 1) {
        val = (raw + a) & 0xff;
      } else if (filterType === 2) {
        val = (raw + b) & 0xff;
      } else if (filterType === 3) {
        val = (raw + ((a + b) >> 1)) & 0xff;
      } else if (filterType === 4) {
        val = (raw + paethPredictor(a, b, c)) & 0xff;
      } else if (filterType !== 0) {
        throw new Error(`Unsupported PNG scanline filter: ${'$'}{filterType}`);
      }
      recon[reconRowStart + x] = val;
    }
  }

  if (bpp === 4) {
    return { width, height, data: recon };
  }
  const rgba = new Uint8Array(width * height * 4);
  for (let i = 0, j = 0; i < recon.length; i += 3, j += 4) {
    rgba[j] = recon[i];
    rgba[j + 1] = recon[i + 1];
    rgba[j + 2] = recon[i + 2];
    rgba[j + 3] = 255;
  }
  return { width, height, data: rgba };
}

export function encodePngRgba(width, height, rgba) {
  const PNG_SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);
  const ihdr = Buffer.allocUnsafe(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 6; // RGBA
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  const stride = width * 4;
  const raw = Buffer.allocUnsafe(height * (1 + stride));
  for (let y = 0; y < height; y++) {
    const dstStart = y * (1 + stride);
    const srcStart = y * stride;
    raw[dstStart] = 0; // filter None
    Buffer.from(rgba.buffer, rgba.byteOffset + srcStart, stride).copy(raw, dstStart + 1);
  }
  const idat = zlib.deflateSync(raw);
  return Buffer.concat([
    PNG_SIG,
    pngChunk('IHDR', ihdr),
    pngChunk('IDAT', idat),
    pngChunk('IEND', Buffer.alloc(0)),
  ]);
}

export function diffPngBuffers(jsPngBuf, wasmPngBuf) {
  const jsImg = decodePng(jsPngBuf);
  const wasmImg = decodePng(wasmPngBuf);

  if (jsImg.width !== wasmImg.width || jsImg.height !== wasmImg.height) {
    const maxW = Math.max(jsImg.width, wasmImg.width);
    const maxH = Math.max(jsImg.height, wasmImg.height);
    const diffRgba = new Uint8Array(maxW * maxH * 4);
    for (let i = 0; i < diffRgba.length; i += 4) {
      diffRgba[i] = 255;
      diffRgba[i + 1] = 0;
      diffRgba[i + 2] = 68;
      diffRgba[i + 3] = 255;
    }
    return {
      width: maxW,
      height: maxH,
      dimensionMismatch: true,
      jsDimensions: { width: jsImg.width, height: jsImg.height },
      wasmDimensions: { width: wasmImg.width, height: wasmImg.height },
      totalPixels: maxW * maxH,
      diffPixels: maxW * maxH,
      diffPercent: 100,
      diffPngBuffer: encodePngRgba(maxW, maxH, diffRgba),
    };
  }

  const width = wasmImg.width;
  const height = wasmImg.height;
  const totalPixels = width * height;
  const diffRgba = new Uint8Array(totalPixels * 4);
  let diffPixels = 0;

  for (let i = 0; i < totalPixels * 4; i += 4) {
    const rDiff = jsImg.data[i] !== wasmImg.data[i];
    const gDiff = jsImg.data[i + 1] !== wasmImg.data[i + 1];
    const bDiff = jsImg.data[i + 2] !== wasmImg.data[i + 2];
    const aDiff = jsImg.data[i + 3] !== wasmImg.data[i + 3];
    if (rDiff || gDiff || bDiff || aDiff) {
      diffPixels++;
      diffRgba[i] = 255;
      diffRgba[i + 1] = 0;
      diffRgba[i + 2] = 68;
      diffRgba[i + 3] = 255;
    } else {
      const luma = Math.round(0.299 * wasmImg.data[i] + 0.587 * wasmImg.data[i + 1] + 0.114 * wasmImg.data[i + 2]);
      const dimmed = Math.round(255 - (255 - luma) * 0.28);
      diffRgba[i] = dimmed;
      diffRgba[i + 1] = dimmed;
      diffRgba[i + 2] = dimmed;
      diffRgba[i + 3] = 255;
    }
  }

  const diffPercent = totalPixels > 0 ? Number(((diffPixels * 100) / totalPixels).toFixed(4)) : 0;
  return {
    width,
    height,
    dimensionMismatch: false,
    jsDimensions: { width: jsImg.width, height: jsImg.height },
    wasmDimensions: { width: wasmImg.width, height: wasmImg.height },
    totalPixels,
    diffPixels,
    diffPercent,
    diffPngBuffer: encodePngRgba(width, height, diffRgba),
  };
}

export function normalizeComputedStyle(prop, rawValue) {
  if (rawValue == null) return '';
  let normalized = String(rawValue).trim();
  if (prop === 'clipPath' || prop === 'transform' || prop === 'backgroundImage') {
    normalized = normalized.replace(/https?:\/\/(?:127\.0\.0\.1|localhost):\d+\//g, '/');
    normalized = normalized.replace(/url\((["']?)\/?#luta-(clip|grad|filter|mask)-\d+\1\)/g, 'url($1#luta-$2-N$1)');
  } else if (prop === 'fontFamily') {
    normalized = normalized.replace(/(["']?)luta-font-[A-Za-z0-9_-]+\1/g, '$1luta-font-N$1');
  }
  return normalized;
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
        imports[pkgName] = `/@luta_nm/${'$'}{pkgName}/${'$'}{cleanEntry}`;
      }
      imports[`${'$'}{pkgName}/`] = `/@luta_nm/${'$'}{pkgName}/`;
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
            registerPkg(`${'$'}{entry.name}/${'$'}{scoped.name}`, path.join(entryPath, scoped.name));
          }
        }
      } else if (entry.isDirectory() || entry.isSymbolicLink()) {
        registerPkg(entry.name, entryPath);
      }
    }
  } catch (_) {}
  return imports;
}

function renderIndexHtml(target, excludedNames) {
  const imports = buildImportMap(target.nodeModulesDir);
  const importMapScript = Object.keys(imports).length > 0
    ? `<script type="importmap">\n${'$'}{JSON.stringify({ imports }, null, 2)}\n</script>\n    `
    : '';
  const entryScript = `${'$'}{importMapScript}<script type="module" src="/${'$'}{target.entryFileName}"></script>`;

  const candidates = [target.resourcesDir, target.processedResourcesDir]
    .filter(Boolean)
    .map((dir) => path.join(dir, 'index.html'))
    .filter((filePath) => fs.existsSync(filePath));

  if (candidates.length > 0) {
    const original = fs.readFileSync(candidates[0], 'utf8');
    const scriptRegex = /<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi;
    if (scriptRegex.test(original)) {
      return original.replace(scriptRegex, entryScript);
    }
    if (/<\/body>/i.test(original)) {
      return original.replace(/<\/body>/i, `    ${'$'}{entryScript}\n</body>`);
    }
    return `${'$'}{original}\n${'$'}{entryScript}`;
  }

  return `<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Luta Parity Runner</title>
    <style>
        html, body { margin: 0; padding: 0; width: 100%; height: 100%; overflow: hidden; }
        #root { width: 100%; height: 100%; }
    </style>
</head>
<body>
    <div id="root"></div>
    ${'$'}{entryScript}
</body>
</html>`;
}

function safeResolveUnder(baseDir, relPath) {
  if (!baseDir) return null;
  const resolvedBase = path.resolve(baseDir);
  const cleanRel = relPath.replace(/^\/+/, '');
  const candidate = path.resolve(resolvedBase, cleanRel);
  if (candidate !== resolvedBase && !candidate.startsWith(resolvedBase + path.sep)) {
    return null;
  }
  return candidate;
}

function startStaticServer(target, excludedNames) {
  const excludedSet = new Set(excludedNames);
  const indexHtml = renderIndexHtml(target, excludedSet);

  const server = http.createServer((req, res) => {
    const reqUrl = new URL(req.url || '/', 'http://127.0.0.1');
    let pathname = decodeURIComponent(reqUrl.pathname);

    res.setHeader('Cross-Origin-Opener-Policy', 'same-origin');
    res.setHeader('Cross-Origin-Embedder-Policy', 'require-corp');
    res.setHeader('Cache-Control', 'no-cache');

    if (pathname === '/' || pathname === '/index.html') {
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      res.end(indexHtml);
      return;
    }

    if (pathname.startsWith('/@luta_nm/') && target.nodeModulesDir) {
      const nmRel = pathname.slice('/@luta_nm/'.length);
      const filePath = safeResolveUnder(target.nodeModulesDir, nmRel);
      if (filePath && fs.existsSync(filePath) && fs.statSync(filePath).isFile()) {
        const ext = path.extname(filePath).toLowerCase();
        res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
        fs.createReadStream(filePath).pipe(res);
        return;
      }
      res.writeHead(404);
      res.end('Not found');
      return;
    }

    const cleanName = path.basename(pathname);
    const searchRoots = [
      { dir: target.outputDir, respectExclusions: false },
      { dir: target.processedResourcesDir, respectExclusions: true },
      { dir: target.resourcesDir, respectExclusions: true },
    ];

    for (const root of searchRoots) {
      if (!root.dir) continue;
      if (root.respectExclusions && excludedSet.has(cleanName)) continue;
      const candidate = safeResolveUnder(root.dir, pathname);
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
      const addr = server.address();
      resolve({
        server,
        url: `http://127.0.0.1:${'$'}{addr.port}/`,
      });
    });
  });
}

function loadPlaywright(searchPaths) {
  const candidates = [];
  if (process.env.LUTA_PLAYWRIGHT_PATH) {
    candidates.push(process.env.LUTA_PLAYWRIGHT_PATH);
  }
  if (Array.isArray(searchPaths)) {
    candidates.push(...searchPaths);
  }

  for (const rawCandidate of candidates) {
    if (!rawCandidate || !fs.existsSync(rawCandidate)) continue;
    const expanded = [];
    if (path.basename(rawCandidate) === '_npx') {
      try {
        for (const sub of fs.readdirSync(rawCandidate, { withFileTypes: true })) {
          if (sub.isDirectory()) expanded.push(path.join(rawCandidate, sub.name, 'node_modules'));
        }
      } catch (_) {}
    } else {
      expanded.push(rawCandidate);
    }

    for (const dir of expanded) {
      for (const pkg of ['playwright-core', 'playwright']) {
        const pkgRoot = path.basename(dir) === pkg ? dir : path.join(dir, pkg);
        const pkgJson = path.join(pkgRoot, 'package.json');
        if (fs.existsSync(pkgJson)) {
          const req = createRequire(pkgJson);
          return req(pkgRoot);
        }
      }
    }
  }

  throw new Error(
    'Unable to locate playwright-core or playwright. Checked LUTA_PLAYWRIGHT_PATH and configured search paths. ' +
    'Run `npm install playwright-core` or set LUTA_PLAYWRIGHT_PATH.'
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
        const aRev = Number(a.split('-').pop()) || 0;
        const bRev = Number(b.split('-').pop()) || 0;
        return bRev - aRev;
      });
    for (const dirName of entries) {
      const base = path.join(cacheDir, dirName);
      const binCandidates = [
        path.join(base, 'chrome-headless-shell-mac-arm64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-mac-x64', 'chrome-headless-shell'),
        path.join(base, 'chrome-headless-shell-linux', 'chrome-headless-shell'),
        path.join(base, 'chrome-linux', 'chrome'),
        path.join(base, 'chrome-mac-arm64', 'Google Chrome for Testing.app', 'Contents', 'MacOS', 'Google Chrome for Testing'),
        path.join(base, 'chrome-mac', 'Chromium.app', 'Contents', 'MacOS', 'Chromium'),
        path.join(base, 'chrome-win', 'chrome.exe'),
      ];
      const hit = binCandidates.find((p) => fs.existsSync(p));
      if (hit) return hit;
    }
  }

  const systemCandidates = [
    '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
    '/Applications/Chromium.app/Contents/MacOS/Chromium',
    '/usr/bin/google-chrome',
    '/usr/bin/chromium',
    '/usr/bin/chromium-browser',
  ];
  return systemCandidates.find((p) => fs.existsSync(p)) || null;
}

async function launchChromium(chromium) {
  const args = ['--no-sandbox', '--disable-dev-shm-usage'];
  if (process.env.LUTA_CHROME_EXECUTABLE && fs.existsSync(process.env.LUTA_CHROME_EXECUTABLE)) {
    return chromium.launch({ headless: true, executablePath: process.env.LUTA_CHROME_EXECUTABLE, args });
  }
  try {
    return await chromium.launch({ headless: true, args });
  } catch (err) {
    const fallbackExec = findCachedChromiumExecutable();
    if (fallbackExec) {
      return chromium.launch({ headless: true, executablePath: fallbackExec, args });
    }
    throw new Error(
      `Failed to launch headless Chromium (${'$'}{err.message}). Run \`npx playwright install chromium\` or set LUTA_CHROME_EXECUTABLE.`
    );
  }
}

async function waitForSettle(page, timeoutMs) {
  await page.waitForSelector('[data-luta-node]', { timeout: timeoutMs });
  await page.evaluate(async () => {
    if (document.fonts && document.fonts.ready) {
      await document.fonts.ready;
    }
    const root = document.querySelector('#root') || document.querySelector('[data-luta-viewport="true"]') || document.body;
    const snapshotSig = () => {
      const nodes = root.querySelectorAll('[data-luta-node]');
      let sig = `${'$'}{nodes.length}|`;
      for (let i = 0; i < nodes.length; i++) {
        const rect = nodes[i].getBoundingClientRect();
        sig += `${'$'}{rect.x.toFixed(2)},${'$'}{rect.y.toFixed(2)},${'$'}{rect.width.toFixed(2)},${'$'}{rect.height.toFixed(2)};`;
      }
      return sig;
    };
    const deadline = performance.now() + 2500;
    let lastSig = snapshotSig();
    let stableFrames = 0;
    while (performance.now() < deadline && stableFrames < 10) {
      await new Promise((r) => requestAnimationFrame(r));
      const nextSig = snapshotSig();
      if (nextSig === lastSig) {
        stableFrames++;
      } else {
        stableFrames = 0;
        lastSig = nextSig;
      }
    }
  });
}

async function extractDomSnapshot(page) {
  return page.evaluate(() => {
    const root = document.querySelector('#root') || document.querySelector('[data-luta-viewport="true"]') || document.body;
    const styleProps = [
      'backgroundColor',
      'borderRadius',
      'boxShadow',
      'color',
      'opacity',
      'transform',
      'display',
      'overflow',
      'clipPath',
      'fontSize',
      'fontWeight',
      'fontFamily',
    ];
    const ariaProps = ['aria-checked', 'aria-selected', 'aria-disabled', 'aria-label'];
    const normalize = (prop, val) => {
      if (val == null) return '';
      let s = String(val).trim();
      if (prop === 'clipPath' || prop === 'transform' || prop === 'backgroundImage') {
        s = s.replace(/https?:\/\/(?:127\.0\.0\.1|localhost):\d+\//g, '/');
        s = s.replace(/url\((["']?)\/?#luta-(clip|grad|filter|mask)-\d+\1\)/g, 'url($1#luta-$2-N$1)');
      } else if (prop === 'fontFamily') {
        s = s.replace(/(["']?)luta-font-[A-Za-z0-9_-]+\1/g, '$1luta-font-N$1');
      }
      return s;
    };
    const round3 = (v) => Math.round(v * 1000) / 1000;
    const serialize = (el) => {
      const rect = el.getBoundingClientRect();
      const cs = getComputedStyle(el);
      const styles = {};
      for (const p of styleProps) {
        styles[p] = normalize(p, cs[p]);
      }
      const aria = {};
      for (const a of ariaProps) {
        const v = el.getAttribute(a);
        if (v !== null) aria[a] = v;
      }
      let directText = '';
      for (const child of el.childNodes) {
        if (child.nodeType === 3) {
          directText += child.nodeValue || '';
        }
      }
      directText = directText.replace(/\s+/g, ' ').trim();

      const children = [];
      for (const child of el.children) {
        const tag = child.tagName;
        if (tag === 'SCRIPT') continue;
        if (tag === 'STYLE' && child.hasAttribute('data-luta-base-reset')) continue;
        children.push(serialize(child));
      }

      return {
        tag: el.tagName,
        testId: el.getAttribute('data-testid'),
        role: el.getAttribute('role'),
        aria,
        text: directText,
        rect: {
          x: round3(rect.x),
          y: round3(rect.y),
          width: round3(rect.width),
          height: round3(rect.height),
        },
        styles,
        children,
      };
    };

    const canvasCount = root.querySelectorAll('canvas').length;
    return {
      canvasCount,
      tree: serialize(root),
    };
  });
}

function describeNode(node, index) {
  let label = node ? node.tag : 'MISSING';
  if (node?.testId) {
    label += `[data-testid="${'$'}{node.testId}"]`;
  } else if (index !== null && index !== undefined) {
    label += `[${'$'}{index}]`;
  }
  return label;
}

export function compareSnapshots(jsTree, wasmTree, rectTolerancePx) {
  const mismatches = [];
  let nodeCount = 0;

  function walk(jsNode, wasmNode, pathLabel) {
    nodeCount++;
    if (!jsNode || !wasmNode) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'presence',
        expected: wasmNode ? wasmNode.tag : 'absent',
        actual: jsNode ? jsNode.tag : 'absent',
      });
      return;
    }

    if (jsNode.tag !== wasmNode.tag) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'tag',
        expected: wasmNode.tag,
        actual: jsNode.tag,
      });
    }
    if ((jsNode.testId || null) !== (wasmNode.testId || null)) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'data-testid',
        expected: wasmNode.testId || '',
        actual: jsNode.testId || '',
      });
    }
    if ((jsNode.role || null) !== (wasmNode.role || null)) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'role',
        expected: wasmNode.role || '',
        actual: jsNode.role || '',
      });
    }
    if ((jsNode.text || '') !== (wasmNode.text || '')) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'text',
        expected: wasmNode.text || '',
        actual: jsNode.text || '',
      });
    }

    const allAria = new Set([
      ...Object.keys(jsNode.aria || {}),
      ...Object.keys(wasmNode.aria || {}),
    ]);
    for (const attr of allAria) {
      const aVal = (jsNode.aria || {})[attr] ?? '';
      const wVal = (wasmNode.aria || {})[attr] ?? '';
      if (aVal !== wVal) {
        mismatches.push({
          category: 'tree',
          path: pathLabel,
          property: attr,
          expected: wVal,
          actual: aVal,
        });
      }
    }

    for (const dim of ['x', 'y', 'width', 'height']) {
      const delta = Math.abs((jsNode.rect?.[dim] ?? 0) - (wasmNode.rect?.[dim] ?? 0));
      if (delta > rectTolerancePx) {
        mismatches.push({
          category: 'rect',
          path: pathLabel,
          property: `rect.${'$'}{dim}`,
          expected: String(wasmNode.rect?.[dim] ?? 0),
          actual: `${'$'}{jsNode.rect?.[dim] ?? 0} (delta=${'$'}{delta.toFixed(3)}px > ${'$'}{rectTolerancePx}px)`,
        });
      }
    }

    const allStyles = new Set([
      ...Object.keys(jsNode.styles || {}),
      ...Object.keys(wasmNode.styles || {}),
    ]);
    for (const prop of allStyles) {
      const jVal = normalizeComputedStyle(prop, (jsNode.styles || {})[prop]);
      const wVal = normalizeComputedStyle(prop, (wasmNode.styles || {})[prop]);
      if (jVal !== wVal) {
        mismatches.push({
          category: 'style',
          path: pathLabel,
          property: prop,
          expected: wVal,
          actual: jVal,
        });
      }
    }

    const jsChildren = jsNode.children || [];
    const wasmChildren = wasmNode.children || [];
    if (jsChildren.length !== wasmChildren.length) {
      mismatches.push({
        category: 'tree',
        path: pathLabel,
        property: 'children.length',
        expected: String(wasmChildren.length),
        actual: String(jsChildren.length),
      });
    }
    const maxLen = Math.max(jsChildren.length, wasmChildren.length);
    for (let i = 0; i < maxLen; i++) {
      const childW = wasmChildren[i];
      const childJ = jsChildren[i];
      const childLabel = describeNode(childW || childJ, i);
      walk(childJ, childW, `${'$'}{pathLabel} > ${'$'}{childLabel}`);
    }
  }

  walk(jsTree, wasmTree, describeNode(wasmTree || jsTree, null));
  return { nodeCount, mismatches };
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function buildHtmlReport(summary) {
  const rows = summary.mismatches.map((m) => `
    <tr>
      <td><span class="badge badge-${'$'}{escapeHtml(m.category)}">${'$'}{escapeHtml(m.category)}</span></td>
      <td><code>${'$'}{escapeHtml(m.path)}</code></td>
      <td><code>${'$'}{escapeHtml(m.property)}</code></td>
      <td><code>${'$'}{escapeHtml(m.expected)}</code></td>
      <td><code>${'$'}{escapeHtml(m.actual)}</code></td>
    </tr>
  `).join('\n');

  const statusClass = summary.passed ? 'pass' : 'fail';
  const statusText = summary.passed ? 'PASSED (0 mismatches)' : `FAILED (${'$'}{summary.mismatches.length} mismatch(es))`;

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <title>Luta Web Parity Report — ${'$'}{escapeHtml(summary.projectName)}</title>
  <style>
    body { font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; margin: 24px; background: #f8fafc; color: #0f172a; }
    .banner { padding: 16px 20px; border-radius: 10px; margin-bottom: 20px; border: 1px solid; }
    .banner.pass { background: #ecfdf5; border-color: #a7f3d0; color: #065f46; }
    .banner.fail { background: #fef2f2; border-color: #fecaca; color: #991b1b; }
    .metrics { display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 20px; }
    .metric { background: #fff; border: 1px solid #e2e8f0; border-radius: 8px; padding: 10px 14px; min-width: 140px; }
    .metric .label { font-size: 12px; color: #64748b; }
    .metric .val { font-size: 18px; font-weight: 700; margin-top: 2px; }
    table { width: 100%; border-collapse: collapse; background: #fff; border: 1px solid #e2e8f0; border-radius: 8px; overflow: hidden; margin-bottom: 24px; }
    th, td { text-align: left; padding: 10px 12px; border-bottom: 1px solid #e2e8f0; font-size: 13px; vertical-align: top; }
    th { background: #f1f5f9; font-weight: 600; }
    code { background: #f1f5f9; padding: 2px 5px; border-radius: 4px; font-size: 12px; word-break: break-word; }
    .badge { padding: 2px 8px; border-radius: 999px; font-size: 11px; font-weight: 600; text-transform: uppercase; }
    .badge-tree { background: #e0e7ff; color: #3730a3; }
    .badge-rect { background: #fef3c7; color: #92400e; }
    .badge-style { background: #fce7f3; color: #9d174d; }
    .badge-pixel { background: #fee2e2; color: #991b1b; }
    .badge-runtime { background: #fecaca; color: #7f1d1d; }
    .shots { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }
    .shot { background: #fff; border: 1px solid #e2e8f0; border-radius: 8px; padding: 12px; }
    .shot h3 { margin: 0 0 8px 0; font-size: 14px; }
    .shot img { width: 100%; border: 1px solid #e2e8f0; border-radius: 4px; }
  </style>
</head>
<body>
  <div class="banner ${'$'}{statusClass}">
    <strong>Luta Web Parity Report (${'$'}{escapeHtml(summary.projectName)}): ${'$'}{escapeHtml(statusText)}</strong>
  </div>
  <div class="metrics">
    <div class="metric"><div class="label">Nodes Verified</div><div class="val">${'$'}{summary.nodeCount}</div></div>
    <div class="metric"><div class="label">Tree Mismatches</div><div class="val">${'$'}{summary.counts.tree}</div></div>
    <div class="metric"><div class="label">Rect Mismatches (&gt; ${'$'}{summary.rectTolerancePx}px)</div><div class="val">${'$'}{summary.counts.rect}</div></div>
    <div class="metric"><div class="label">Style Mismatches</div><div class="val">${'$'}{summary.counts.style}</div></div>
    <div class="metric"><div class="label">Runtime Errors</div><div class="val">${'$'}{summary.counts.runtime}</div></div>
    <div class="metric"><div class="label">Pixel Diff</div><div class="val">${'$'}{summary.pixelDiff.diffPercent}% (${'$'}{summary.pixelDiff.diffPixels}/${'$'}{summary.pixelDiff.totalPixels})</div></div>
  </div>
  ${'$'}{summary.mismatches.length > 0 ? `
  <h2>Mismatches</h2>
  <table>
    <thead>
      <tr><th>Category</th><th>DOM Path</th><th>Property</th><th>Expected (Wasm)</th><th>Actual (JS)</th></tr>
    </thead>
    <tbody>${'$'}{rows}</tbody>
  </table>` : ''}
  <h2>Screenshots</h2>
  <div class="shots">
    <div class="shot"><h3>Kotlin/Wasm (Expected)</h3><img src="wasmJs.png" alt="Wasm screenshot"></div>
    <div class="shot"><h3>Kotlin/JS (Actual)</h3><img src="js.png" alt="JS screenshot"></div>
    <div class="shot"><h3>Pixel Diff</h3><img src="diff.png" alt="Diff screenshot"></div>
  </div>
</body>
</html>`;
}

export function isSkikoRuntimeUrl(url) {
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

async function inspectTarget(browser, targetUrl, config, label) {
  const context = await browser.newContext({
    viewport: {
      width: config.viewport.width,
      height: config.viewport.height,
    },
    deviceScaleFactor: config.viewport.deviceScaleFactor,
    reducedMotion: 'reduce',
  });
  const page = await context.newPage();
  const pageErrors = [];
  const consoleErrors = [];
  const skikoRequests = [];

  page.on('pageerror', (err) => pageErrors.push(err.message || String(err)));
  page.on('console', (msg) => {
    if (msg.type() === 'error') {
      consoleErrors.push(msg.text());
    }
  });
  page.on('request', (req) => {
    if (isSkikoRuntimeUrl(req.url())) {
      skikoRequests.push(req.url());
    }
  });

  try {
    await page.goto(targetUrl, { waitUntil: 'domcontentloaded', timeout: config.timeoutMs });
    await waitForSettle(page, config.timeoutMs);
    const dom = await extractDomSnapshot(page);
    const screenshot = await page.screenshot({ type: 'png', animations: 'disabled' });
    return {
      label,
      pageErrors,
      consoleErrors,
      skikoRequests,
      canvasCount: dom.canvasCount,
      tree: dom.tree,
      screenshot,
    };
  } finally {
    await context.close();
  }
}

async function main() {
  const configPath = process.argv[2];
  if (!configPath) {
    throw new Error('Usage: node run-parity.mjs <parity-config.json>');
  }
  const config = JSON.parse(fs.readFileSync(configPath, 'utf8'));
  fs.mkdirSync(config.reportDir, { recursive: true });

  const pw = loadPlaywright(config.playwrightSearchPaths);
  let jsServer = null;
  let wasmServer = null;
  let browser = null;

  try {
    [jsServer, wasmServer] = await Promise.all([
      startStaticServer(config.js, config.excludedResourceNames || []),
      startStaticServer(config.wasmJs, config.excludedResourceNames || []),
    ]);

    browser = await launchChromium(pw.chromium);
    const [jsResult, wasmResult] = await Promise.all([
      inspectTarget(browser, jsServer.url, config, 'js'),
      inspectTarget(browser, wasmServer.url, config, 'wasmJs'),
    ]);

    const jsPngPath = path.join(config.reportDir, 'js.png');
    const wasmPngPath = path.join(config.reportDir, 'wasmJs.png');
    const diffPngPath = path.join(config.reportDir, 'diff.png');
    fs.writeFileSync(jsPngPath, jsResult.screenshot);
    fs.writeFileSync(wasmPngPath, wasmResult.screenshot);

    const comparison = compareSnapshots(jsResult.tree, wasmResult.tree, config.rectTolerancePx);
    const mismatches = [...comparison.mismatches];

    const recordRuntime = (targetResult) => {
      for (const err of targetResult.pageErrors) {
        mismatches.push({
          category: 'runtime',
          path: targetResult.label,
          property: 'pageerror',
          expected: '0 errors',
          actual: err,
        });
      }
      for (const err of targetResult.consoleErrors) {
        mismatches.push({
          category: 'runtime',
          path: targetResult.label,
          property: 'console.error',
          expected: '0 console errors',
          actual: err,
        });
      }
      for (const reqUrl of targetResult.skikoRequests) {
        mismatches.push({
          category: 'runtime',
          path: targetResult.label,
          property: 'skikoRequest',
          expected: '0 skiko requests',
          actual: reqUrl,
        });
      }
      if (targetResult.canvasCount > 0) {
        mismatches.push({
          category: 'runtime',
          path: targetResult.label,
          property: 'canvasCount',
          expected: '0',
          actual: String(targetResult.canvasCount),
        });
      }
    };
    recordRuntime(jsResult);
    recordRuntime(wasmResult);

    const pixelDiff = diffPngBuffers(jsResult.screenshot, wasmResult.screenshot);
    fs.writeFileSync(diffPngPath, pixelDiff.diffPngBuffer);
    if (pixelDiff.dimensionMismatch || pixelDiff.diffPercent > config.maxPixelDiffPercent) {
      mismatches.push({
        category: 'pixel',
        path: 'viewport',
        property: pixelDiff.dimensionMismatch ? 'dimensions' : 'pixelDiffPercent',
        expected: pixelDiff.dimensionMismatch
          ? `${'$'}{pixelDiff.wasmDimensions.width}x${'$'}{pixelDiff.wasmDimensions.height}`
          : `<= ${'$'}{config.maxPixelDiffPercent}%`,
        actual: pixelDiff.dimensionMismatch
          ? `${'$'}{pixelDiff.jsDimensions.width}x${'$'}{pixelDiff.jsDimensions.height}`
          : `${'$'}{pixelDiff.diffPercent}% (${'$'}{pixelDiff.diffPixels}/${'$'}{pixelDiff.totalPixels} px)`,
      });
    }

    const counts = {
      tree: mismatches.filter((m) => m.category === 'tree').length,
      rect: mismatches.filter((m) => m.category === 'rect').length,
      style: mismatches.filter((m) => m.category === 'style').length,
      runtime: mismatches.filter((m) => m.category === 'runtime').length,
      pixel: mismatches.filter((m) => m.category === 'pixel').length,
    };

    const summary = {
      projectName: config.projectName,
      passed: mismatches.length === 0,
      nodeCount: comparison.nodeCount,
      rectTolerancePx: config.rectTolerancePx,
      maxPixelDiffPercent: config.maxPixelDiffPercent,
      counts,
      pixelDiff: {
        width: pixelDiff.width,
        height: pixelDiff.height,
        totalPixels: pixelDiff.totalPixels,
        diffPixels: pixelDiff.diffPixels,
        diffPercent: pixelDiff.diffPercent,
      },
      mismatches,
    };

    const summaryPath = path.join(config.reportDir, 'summary.json');
    const htmlPath = path.join(config.reportDir, 'index.html');
    fs.writeFileSync(summaryPath, JSON.stringify(summary, null, 2));
    fs.writeFileSync(htmlPath, buildHtmlReport(summary));

    if (!summary.passed) {
      console.error(
        `[luta-parity] FAIL (${'$'}{config.projectName}): ${'$'}{mismatches.length} mismatch(es) ` +
        `[tree=${'$'}{counts.tree}, rect=${'$'}{counts.rect}, style=${'$'}{counts.style}, runtime=${'$'}{counts.runtime}, pixel=${'$'}{counts.pixel}] ` +
        `pixelDiff=${'$'}{pixelDiff.diffPercent}%`
      );
      for (const m of mismatches.slice(0, 15)) {
        console.error(`  - [${'$'}{m.category}] ${'$'}{m.path} :: ${'$'}{m.property} -> expected=${'$'}{m.expected} actual=${'$'}{m.actual}`);
      }
      console.error(`[luta-parity] Report: ${'$'}{htmlPath}`);
      process.exitCode = 1;
    } else {
      console.log(
        `[luta-parity] PASS (${'$'}{config.projectName}): ${'$'}{comparison.nodeCount} DOM nodes verified, ` +
        `0 mismatches, ${'$'}{pixelDiff.diffPercent}% pixel diff (${'$'}{pixelDiff.diffPixels}/${'$'}{pixelDiff.totalPixels} px).`
      );
      console.log(`[luta-parity] Report: ${'$'}{htmlPath}`);
    }
  } finally {
    if (browser) {
      await browser.close().catch(() => {});
    }
    for (const s of [jsServer?.server, wasmServer?.server]) {
      if (s) {
        try { s.closeAllConnections?.(); } catch (_) {}
        await new Promise((resolve) => s.close(() => resolve()));
      }
    }
  }
}

const isEntrypoint = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isEntrypoint) {
  main().catch((err) => {
    console.error('[luta-parity] Fatal error:', err);
    process.exit(1);
  });
}
""".trimIndent() + "\n"
}
