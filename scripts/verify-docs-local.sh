#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LUTA_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${LUTA_ROOT}"

echo "============================================================="
echo " LUTA DOCUMENTATION & LIVE DEMO BUILDER"
echo "============================================================="

# 1. Build MkDocs Site with strict validation
echo "==> 1/2: Building MkDocs Material documentation..."
mkdocs build --strict --clean
touch site/.nojekyll
mkdir -p site/demo

# 2. Build Zero-Skiko Wasm Demo
echo "==> 2/2: Building Live Zero-Skiko Wasm Demo (:samples:demo)..."
"${LUTA_ROOT}/gradlew" :samples:demo:wasmJsBrowserDistribution --no-configuration-cache

SKIKO_MATCHES=$(find samples/demo/build/dist -name "*skiko*" || true)
if [ -n "${SKIKO_MATCHES}" ]; then
  echo "ERROR: Skiko leaked into demo distribution: ${SKIKO_MATCHES}"
  exit 1
fi

WASM_FILE=$(find samples/demo/build/dist/wasmJs/productionExecutable -name "*.wasm" | head -n 1)
RAW_BYTES=$(wc -c < "${WASM_FILE}" | tr -d ' ')
GZIP_BYTES=$(gzip -c "${WASM_FILE}" | wc -c | tr -d ' ')
echo "Verified 0 KB skiko.wasm in demo. Payload: $(basename "${WASM_FILE}") raw=${RAW_BYTES}B gzip=${GZIP_BYTES}B"

cp -r samples/demo/build/dist/wasmJs/productionExecutable/* site/demo/

echo "============================================================="
echo " Documentation build complete!"
echo " - Landing & Docs : site/index.html"
echo " - Wasm Demo      : site/demo/index.html"
echo "============================================================="

if [[ "${1:-}" == "--serve" ]]; then
  PORT="${2:-8000}"
  echo "Serving documentation locally at http://localhost:${PORT}/ (Press Ctrl+C to stop)..."
  echo " - Docs     : http://localhost:${PORT}/"
  echo " - Wasm Demo: http://localhost:${PORT}/demo/"
  python3 -m http.server "${PORT}" --directory site
fi
