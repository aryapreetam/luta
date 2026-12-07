#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LUTA_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${LUTA_ROOT}"

SERVE=false
ECOSYSTEM=false
PORT=8000

while [[ $# -gt 0 ]]; do
  case "$1" in
    --serve)
      SERVE=true
      if [[ "${2:-}" =~ ^[0-9]+$ ]]; then
        PORT="$2"
        shift
      fi
      shift
      ;;
    --ecosystem)
      ECOSYSTEM=true
      shift
      ;;
    *)
      echo "Unknown option: $1"
      echo "Usage: $0 [--ecosystem] [--serve [port]]"
      exit 1
      ;;
  esac
done

echo "============================================================="
echo " LUTA DOCUMENTATION & LIVE APPS BUILDER"
echo "============================================================="

# 1. Build MkDocs Site with strict validation
echo "==> 1/3: Building MkDocs Material documentation..."
mkdocs build --strict --clean
touch site/.nojekyll
mkdir -p site/starter site/starter-canvas site/demo site/demo-canvas

# 2. Build Starter & Playground Canvas baselines BEFORE Vite DOM builds so productionExecutable matches Canvas only
echo "==> 2/3: Building Starter & Playground Canvas baselines (-Pluta.engine=CANVAS)..."
"${LUTA_ROOT}/gradlew" :samples:starter:wasmJsBrowserDistribution :samples:playground:wasmJsBrowserDistribution -Pluta.engine=CANVAS --no-configuration-cache
cp -r samples/starter/build/dist/wasmJs/productionExecutable/* site/starter-canvas/
cp -r samples/playground/build/dist/wasmJs/productionExecutable/* site/demo-canvas/

# 3. Build Zero-Skiko Wasm Starter & Playground via Vite 8 + Rolldown
echo "==> 3/3: Building Live Zero-Skiko Starter & Playground (Vite DOM)..."
"${LUTA_ROOT}/gradlew" :samples:starter:wasmJsViteDistribution :samples:playground:wasmJsViteDistribution --no-configuration-cache

SKIKO_MATCHES=$(find samples/starter/build/dist/wasmJs/vite samples/playground/build/dist/wasmJs/vite -name "*skiko*" || true)
if [ -n "${SKIKO_MATCHES}" ]; then
  echo "ERROR: Skiko leaked into Vite DOM distribution: ${SKIKO_MATCHES}"
  exit 1
fi

cp -r samples/starter/build/dist/wasmJs/vite/* site/starter/
cp -r samples/playground/build/dist/wasmJs/vite/* site/demo/

echo "Verified 0 KB skiko.wasm across DOM outputs."

SERVE_DIR="site"
DOC_URL="http://localhost:${PORT}/"

if [[ "${ECOSYSTEM}" == "true" ]]; then
  echo "==> Assembling unified local preview under build/preview-site/..."
  PREVIEW_ROOT="${LUTA_ROOT}/build/preview-site"
  mkdir -p "${PREVIEW_ROOT}/luta"
  rm -rf "${PREVIEW_ROOT}/luta"
  mkdir -p "${PREVIEW_ROOT}/luta"
  cp -r site/* "${PREVIEW_ROOT}/luta/"
  touch "${PREVIEW_ROOT}/.nojekyll"

  # Rewrite absolute GitHub Pages URLs strictly inside staged HTML/search artifacts for local preview.
  python3 - <<'PY' "${PREVIEW_ROOT}/luta"
import pathlib, sys
root = pathlib.Path(sys.argv[1])
for path in root.rglob("*"):
    if path.is_file() and path.suffix in {".html", ".json"}:
        text = path.read_text(encoding="utf-8", errors="ignore")
        updated = text.replace("https://aryapreetam.github.io/", "/")
        if updated != text:
            path.write_text(updated, encoding="utf-8")
PY

  stage_dom_dir() {
    local label="$1"
    local src="$2"
    local dst="$3"
    if [[ -d "${src}" ]]; then
      if find "${src}" -name "*skiko*" | grep -q .; then
        echo "    ERROR: ${label} contains Skiko files at ${src}"
        exit 1
      fi
      mkdir -p "${dst}"
      rm -rf "${dst}/assets"
      cp -r "${src}"/* "${dst}/"
      echo "    Staged ${label} -> ${dst#${LUTA_ROOT}/}"
    else
      echo "    Skipped ${label} (not found at ${src})"
    fi
  }

  stage_canvas_dir() {
    local label="$1"
    local src="$2"
    local dst="$3"
    if [[ -d "${src}" ]] && find "${src}" -maxdepth 2 -name "*.wasm" -size +7M | grep -q .; then
      rm -rf "${dst}"
      mkdir -p "${dst}"
      rm -rf "${dst}/assets"
      cp -r "${src}"/* "${dst}/"
      echo "    Staged ${label} -> ${dst#${LUTA_ROOT}/}"
    elif [[ -d "${dst}" ]] && find "${dst}" -maxdepth 2 -name "*.wasm" -size +7M | grep -q .; then
      echo "    Kept existing Canvas ${label} -> ${dst#${LUTA_ROOT}/}"
    else
      echo "    Skipped ${label} (Canvas bundle >7MB .wasm not found at ${src})"
    fi
  }

  stage_dom_dir "compose-material-3-gallery (DOM)" "../compose-material-3-gallery/composeApp/build/dist/wasmJs/vite" "${PREVIEW_ROOT}/compose-material-3-gallery"
  stage_canvas_dir "compose-material-3-gallery (Canvas)" "../compose-material-3-gallery/composeApp/build/dist/wasmJs/productionExecutable" "${PREVIEW_ROOT}/compose-material-3-gallery/canvas"
  stage_dom_dir "now-in-cmp (DOM)" "../now-in-cmp/app/webApp/build/dist/wasmJs/vite" "${PREVIEW_ROOT}/now-in-cmp"
  stage_canvas_dir "now-in-cmp (Canvas)" "../now-in-cmp/app/webApp/build/dist/wasmJs/productionExecutable" "${PREVIEW_ROOT}/now-in-cmp/canvas"
  stage_dom_dir "parikshan showcase (DOM)" "../parikshan/samples/multiplatform-showcase/composeApp/build/dist/wasmJs/vite" "${PREVIEW_ROOT}/parikshan/demo-dom"
  stage_canvas_dir "parikshan showcase (Canvas)" "../parikshan/samples/multiplatform-showcase/composeApp/build/dist/wasmJs/productionExecutable" "${PREVIEW_ROOT}/parikshan/demo"

  SERVE_DIR="${PREVIEW_ROOT}"
  DOC_URL="http://localhost:${PORT}/luta/"
fi

echo "============================================================="
echo " Build complete!"
echo " - Serving directory : ${SERVE_DIR}"
echo " - Landing & Docs    : ${DOC_URL}"
echo " - Playground DOM    : ${DOC_URL}demo/"
echo " - Playground Canvas : ${DOC_URL}demo-canvas/"
echo " - Starter DOM       : ${DOC_URL}starter/"
echo " - Starter Canvas    : ${DOC_URL}starter-canvas/"
echo "============================================================="

if [[ "${SERVE}" == "true" ]]; then
  echo "Serving locally at ${DOC_URL} (Press Ctrl+C to stop)..."
  python3 -m http.server "${PORT}" --directory "${SERVE_DIR}"
fi
