#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

read_gradle_prop() {
  local key="$1"
  grep "^${key}=" "$REPO_ROOT/gradle.properties" | head -n 1 | cut -d'=' -f2 | tr -d '\r'
}

read_toml_version() {
  local key="$1"
  grep -E "^${key}[[:space:]]*=" "$REPO_ROOT/gradle/libs.versions.toml" | head -n 1 | cut -d'"' -f2 | tr -d '\r'
}

LIB_GROUP="$(read_gradle_prop libGroup)"
COMPOSE_VERSION="$(read_toml_version compose)"
TARGET_VERSION="$(read_gradle_prop libVersion || true)"
TARGET_VERSION="${TARGET_VERSION:-0.1.0-SNAPSHOT}"
SKIP_CORE=0
SKIP_PLUGIN=0

usage() {
  cat <<EOF
Usage: $(basename "$0") [options]

Publishes local core/ web engine artifacts (9 Maven artifacts under ~/.m2/repository)
and local luta-plugin to mavenLocal() for zero-edit downstream app regression testing.

Options:
  --version <ver>          Target Maven version (default: from gradle.properties -> ${TARGET_VERSION})
  --compose-version <ver>  Upstream Compose version (default: from gradle/libs.versions.toml -> ${COMPOSE_VERSION})
  --skip-core              Skip building/packaging core/ artifacts
  --skip-plugin            Skip publishing luta-plugin to mavenLocal()
  -h, --help               Show this help text
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --version)
      TARGET_VERSION="${2:?Missing value for --version}"
      shift 2
      ;;
    --compose-version)
      COMPOSE_VERSION="${2:?Missing value for --compose-version}"
      shift 2
      ;;
    --skip-core)
      SKIP_CORE=1
      shift
      ;;
    --skip-plugin)
      SKIP_PLUGIN=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 1
      ;;
  esac
done

SOURCE_SNAPSHOT="${COMPOSE_VERSION}-luta-SNAPSHOT"

if [[ "$SKIP_CORE" -eq 0 ]]; then
  WORK_DIR="$REPO_ROOT/build/luta-local-publish"
  CORE_TEMP_M2="$WORK_DIR/raw-m2"
  STAGING_DIR="$WORK_DIR/staging"
  rm -rf "$CORE_TEMP_M2" "$STAGING_DIR"
  mkdir -p "$CORE_TEMP_M2" "$STAGING_DIR"

  echo "[luta-publish] Building core/ web modules ($SOURCE_SNAPSHOT) into $CORE_TEMP_M2..."
  (
    cd "$REPO_ROOT/core"
    if [[ -z "${ANDROIDX_JDK21:-}" && -d "/Users/preetam/Library/Java/JavaVirtualMachines/jbr-21.0.5/Contents/Home" ]]; then
      export ANDROIDX_JDK21="/Users/preetam/Library/Java/JavaVirtualMachines/jbr-21.0.5/Contents/Home"
      export JAVA_HOME="$ANDROIDX_JDK21"
    fi
    env -u PROJECT_PREFIX ./gradlew \
      :compose:ui:ui:publishJsPublicationToMavenLocal \
      :compose:ui:ui:publishWasmJsPublicationToMavenLocal \
      :compose:ui:ui-graphics:publishJsPublicationToMavenLocal \
      :compose:ui:ui-graphics:publishWasmJsPublicationToMavenLocal \
      :compose:ui:ui-skiko:publishJsPublicationToMavenLocal \
      :compose:ui:ui-skiko:publishWasmJsPublicationToMavenLocal \
      -Pcompose.platforms=web \
      --no-configure-on-demand \
      --max-workers=2 \
      --no-configuration-cache \
      -Dmaven.repo.local="$CORE_TEMP_M2" \
      "-Dorg.gradle.jvmargs=-Xmx6g -XX:+UseParallelGC -Dkotlin.daemon.jvm.options=-Xmx3g,-XX:MaxMetaspaceSize=1g -Dlint.nullness.ignore-deprecated=true -Dfile.encoding=UTF-8" \
      "-Pjetbrains.publication.version.COMPOSE=${SOURCE_SNAPSHOT}"
  )

  echo "[luta-publish] Packaging 9 Luta web artifacts as ${LIB_GROUP}:*:${TARGET_VERSION} -> ~/.m2/repository..."
  python3 "$REPO_ROOT/scripts/package-core-web.py" \
    --source-repo "$CORE_TEMP_M2" \
    --source-version "$SOURCE_SNAPSHOT" \
    --compose-version "$COMPOSE_VERSION" \
    --group "$LIB_GROUP" \
    --version "$TARGET_VERSION" \
    --output-dir "$STAGING_DIR" \
    --install-local
fi

if [[ "$SKIP_PLUGIN" -eq 0 ]]; then
  echo "[luta-publish] Publishing luta-plugin to ~/.m2/repository..."
  (
    cd "$REPO_ROOT"
    ./gradlew -p luta-plugin publishToMavenLocal --no-configuration-cache
  )
fi

echo "[luta-publish] Done (${LIB_GROUP}:*:${TARGET_VERSION})."
