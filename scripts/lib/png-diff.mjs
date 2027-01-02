/**
 * Pure-JS PNG decoder, encoder, anti-alias tolerant pixel differ, and 3-panel
 * [DOM | CANVAS | Pixel Diff Heatmap] stitcher with zero native npm dependencies.
 */
import zlib from 'node:zlib';

const PNG_SIG = Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]);

const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let n = 0; n < 256; n++) {
    let c = n;
    for (let k = 0; k < 8; k++) {
      c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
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
  if (buffer.length < 8 || !buffer.subarray(0, 8).equals(PNG_SIG)) {
    throw new Error('Invalid PNG signature');
  }
  let offset = 8;
  let width = 0;
  let height = 0;
  let bitDepth = 0;
  let colorType = 0;
  const idatChunks = [];

  while (offset + 8 <= buffer.length) {
    const length = buffer.readUInt32BE(offset);
    const type = buffer.toString('ascii', offset + 4, offset + 8);
    const dataStart = offset + 8;
    const dataEnd = dataStart + length;
    if (dataEnd + 4 > buffer.length) {
      throw new Error(`Truncated PNG chunk: ${type}`);
    }
    const chunkData = buffer.subarray(dataStart, dataEnd);
    if (type === 'IHDR') {
      width = chunkData.readUInt32BE(0);
      height = chunkData.readUInt32BE(4);
      bitDepth = chunkData[8];
      colorType = chunkData[9];
      const compression = chunkData[10];
      const filterMethod = chunkData[11];
      const interlace = chunkData[12];
      if (
        bitDepth !== 8 ||
        (colorType !== 2 && colorType !== 6) ||
        compression !== 0 ||
        filterMethod !== 0 ||
        interlace !== 0
      ) {
        throw new Error(
          `Unsupported PNG format (w=${width}, h=${height}, bitDepth=${bitDepth}, colorType=${colorType}, interlace=${interlace})`
        );
      }
    } else if (type === 'IDAT') {
      idatChunks.push(chunkData);
    } else if (type === 'IEND') {
      break;
    }
    offset = dataEnd + 4;
  }

  if (width <= 0 || height <= 0 || idatChunks.length === 0) {
    throw new Error('Malformed PNG: missing IHDR or IDAT');
  }

  const inflated = zlib.inflateSync(Buffer.concat(idatChunks));
  const bpp = colorType === 6 ? 4 : 3;
  const stride = width * bpp;
  const expectedLen = height * (1 + stride);
  if (inflated.length !== expectedLen) {
    throw new Error(`Unexpected inflated PNG length: ${inflated.length} != ${expectedLen}`);
  }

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
      const c = x >= bpp && y > 0 ? recon[prevRow + x - bpp] : 0;
      let val = raw;
      if (filterType === 1) val = (raw + a) & 0xff;
      else if (filterType === 2) val = (raw + b) & 0xff;
      else if (filterType === 3) val = (raw + ((a + b) >> 1)) & 0xff;
      else if (filterType === 4) val = (raw + paethPredictor(a, b, c)) & 0xff;
      else if (filterType !== 0) {
        throw new Error(`Unsupported PNG scanline filter: ${filterType}`);
      }
      recon[reconRow + x] = val;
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
  const ihdr = Buffer.allocUnsafe(13);
  ihdr.writeUInt32BE(width, 0);
  ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8;
  ihdr[9] = 6;
  ihdr[10] = 0;
  ihdr[11] = 0;
  ihdr[12] = 0;

  const stride = width * 4;
  const raw = Buffer.allocUnsafe(height * (1 + stride));
  for (let y = 0; y < height; y++) {
    const dstStart = y * (1 + stride);
    const srcStart = y * stride;
    raw[dstStart] = 0;
    Buffer.from(rgba.buffer, rgba.byteOffset + srcStart, stride).copy(raw, dstStart + 1);
  }
  const idat = zlib.deflateSync(raw, { level: 6 });
  return Buffer.concat([PNG_SIG, pngChunk('IHDR', ihdr), pngChunk('IDAT', idat), pngChunk('IEND', Buffer.alloc(0))]);
}

/**
 * Checks whether an RGBA image is effectively blank (uniform single color / near-zero variance).
 */
export function analyzeImageContent(img) {
  const { width, height, data } = img;
  if (width <= 0 || height <= 0) {
    return { isBlank: true, uniqueBuckets: 0, nonBackgroundRatio: 0 };
  }
  // Sample top-left pixel as reference background; step by 2 for speed on HiDPI screenshots.
  const bgR = data[0];
  const bgG = data[1];
  const bgB = data[2];
  const buckets = new Set();
  let sampled = 0;
  let nonBg = 0;
  const stepX = width > 800 ? 2 : 1;
  const stepY = height > 800 ? 2 : 1;

  for (let y = 0; y < height; y += stepY) {
    const rowOff = y * width * 4;
    for (let x = 0; x < width; x += stepX) {
      const idx = rowOff + x * 4;
      const r = data[idx];
      const g = data[idx + 1];
      const b = data[idx + 2];
      sampled++;
      const bucket = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
      if (buckets.size < 64) buckets.add(bucket);
      if (Math.abs(r - bgR) > 12 || Math.abs(g - bgG) > 12 || Math.abs(b - bgB) > 12) {
        nonBg++;
      }
    }
  }
  const nonBackgroundRatio = sampled > 0 ? nonBg / sampled : 0;
  const isBlank = buckets.size <= 1 || (nonBg < 24 && nonBackgroundRatio < 0.002);
  return {
    isBlank,
    uniqueBuckets: buckets.size,
    nonBackgroundPixels: nonBg,
    nonBackgroundRatio: Number(nonBackgroundRatio.toFixed(5)),
  };
}

/**
 * Computes anti-alias tolerant pixel diff between DOM and CANVAS screenshots and builds
 * a stitched [DOM | CANVAS | Pixel Diff Heatmap] PNG buffer.
 */
export function diffAndStitchPngs(domPngBuf, canvasPngBuf, opts = {}) {
  const channelTolerance = typeof opts.channelTolerance === 'number' ? opts.channelTolerance : 24;
  const dividerPx = 2;

  const domImg = decodePng(domPngBuf);
  const canvasImg = decodePng(canvasPngBuf);
  const domContent = analyzeImageContent(domImg);
  const canvasContent = analyzeImageContent(canvasImg);

  const width = Math.max(domImg.width, canvasImg.width);
  const height = Math.max(domImg.height, canvasImg.height);
  const dimensionMismatch = domImg.width !== canvasImg.width || domImg.height !== canvasImg.height;

  const totalPixels = width * height;
  const heatmapRgba = new Uint8Array(totalPixels * 4);
  let diffPixels = 0;
  let aaOnlyPixels = 0;
  let sumMaxDelta = 0;

  for (let y = 0; y < height; y++) {
    for (let x = 0; x < width; x++) {
      const outIdx = (y * width + x) * 4;
      const inDom = x < domImg.width && y < domImg.height;
      const inCanvas = x < canvasImg.width && y < canvasImg.height;

      if (!inDom || !inCanvas) {
        diffPixels++;
        sumMaxDelta += 255;
        heatmapRgba[outIdx] = 255;
        heatmapRgba[outIdx + 1] = 0;
        heatmapRgba[outIdx + 2] = 68;
        heatmapRgba[outIdx + 3] = 255;
        continue;
      }

      const dIdx = (y * domImg.width + x) * 4;
      const cIdx = (y * canvasImg.width + x) * 4;
      const dr = Math.abs(domImg.data[dIdx] - canvasImg.data[cIdx]);
      const dg = Math.abs(domImg.data[dIdx + 1] - canvasImg.data[cIdx + 1]);
      const db = Math.abs(domImg.data[dIdx + 2] - canvasImg.data[cIdx + 2]);
      const da = Math.abs(domImg.data[dIdx + 3] - canvasImg.data[cIdx + 3]);
      const maxDelta = Math.max(dr, dg, db, da);
      sumMaxDelta += maxDelta;

      if (maxDelta > channelTolerance) {
        diffPixels++;
        // Heat ramp: orange-red for moderate deltas, bright magenta-red for strong structural deltas.
        const intensity = Math.min(1, (maxDelta - channelTolerance) / (255 - channelTolerance));
        heatmapRgba[outIdx] = 255;
        heatmapRgba[outIdx + 1] = Math.round(92 * (1 - intensity));
        heatmapRgba[outIdx + 2] = Math.round(68 * intensity);
        heatmapRgba[outIdx + 3] = 255;
      } else if (maxDelta > 0) {
        aaOnlyPixels++;
        // Subtle amber tint on dimmed canvas luma for ignored AA deltas.
        const luma = Math.round(
          0.299 * canvasImg.data[cIdx] + 0.587 * canvasImg.data[cIdx + 1] + 0.114 * canvasImg.data[cIdx + 2]
        );
        const base = Math.round(255 - (255 - luma) * 0.28);
        heatmapRgba[outIdx] = Math.min(255, base + 12);
        heatmapRgba[outIdx + 1] = Math.max(0, base - 4);
        heatmapRgba[outIdx + 2] = Math.max(0, base - 24);
        heatmapRgba[outIdx + 3] = 255;
      } else {
        const luma = Math.round(
          0.299 * canvasImg.data[cIdx] + 0.587 * canvasImg.data[cIdx + 1] + 0.114 * canvasImg.data[cIdx + 2]
        );
        const dimmed = Math.round(255 - (255 - luma) * 0.25);
        heatmapRgba[outIdx] = dimmed;
        heatmapRgba[outIdx + 1] = dimmed;
        heatmapRgba[outIdx + 2] = dimmed;
        heatmapRgba[outIdx + 3] = 255;
      }
    }
  }

  // Stitch [DOM | divider | CANVAS | divider | Heatmap]
  const stitchedW = width * 3 + dividerPx * 2;
  const stitchedRgba = new Uint8Array(stitchedW * height * 4);
  const panel2X = width + dividerPx;
  const panel3X = width * 2 + dividerPx * 2;

  for (let y = 0; y < height; y++) {
    const rowBase = y * stitchedW * 4;
    // Fill dividers (#334155)
    for (let d = 0; d < dividerPx; d++) {
      const div1 = rowBase + (width + d) * 4;
      stitchedRgba[div1] = 51;
      stitchedRgba[div1 + 1] = 65;
      stitchedRgba[div1 + 2] = 85;
      stitchedRgba[div1 + 3] = 255;
      const div2 = rowBase + (width * 2 + dividerPx + d) * 4;
      stitchedRgba[div2] = 51;
      stitchedRgba[div2 + 1] = 65;
      stitchedRgba[div2 + 2] = 85;
      stitchedRgba[div2 + 3] = 255;
    }

    // Panel 1: DOM
    if (y < domImg.height) {
      const srcRow = y * domImg.width * 4;
      stitchedRgba.set(domImg.data.subarray(srcRow, srcRow + domImg.width * 4), rowBase);
    }
    // Panel 2: CANVAS
    if (y < canvasImg.height) {
      const srcRow = y * canvasImg.width * 4;
      stitchedRgba.set(canvasImg.data.subarray(srcRow, srcRow + canvasImg.width * 4), rowBase + panel2X * 4);
    }
    // Panel 3: Heatmap
    const hmRow = y * width * 4;
    stitchedRgba.set(heatmapRgba.subarray(hmRow, hmRow + width * 4), rowBase + panel3X * 4);
  }

  const pixelDiffPct = totalPixels > 0 ? Number(((diffPixels * 100) / totalPixels).toFixed(3)) : 0;
  const aaOnlyPct = totalPixels > 0 ? Number(((aaOnlyPixels * 100) / totalPixels).toFixed(3)) : 0;
  const similarityPct = Number(Math.max(0, 100 - pixelDiffPct).toFixed(2));
  const meanChannelDelta = totalPixels > 0 ? Number((sumMaxDelta / totalPixels).toFixed(2)) : 0;

  return {
    width,
    height,
    dimensionMismatch,
    domDimensions: { width: domImg.width, height: domImg.height },
    canvasDimensions: { width: canvasImg.width, height: canvasImg.height },
    domContent,
    canvasContent,
    channelTolerance,
    totalPixels,
    diffPixels,
    aaOnlyPixels,
    pixelDiffPct,
    aaOnlyPct,
    similarityPct,
    meanChannelDelta,
    stitchedPngBuffer: encodePngRgba(stitchedW, height, stitchedRgba),
  };
}
