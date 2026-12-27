#!/usr/bin/env python3
"""
Deterministic packager for Luta's 3 modified Compose UI web modules
(ui, ui-graphics, ui-skiko) across js and wasm-js targets.

Keeps core/buildSrc 100% untouched by transforming artifacts published by
core/gradlew into a validated Maven repository layout under
`io.github.aryapreetam.luta:<version>` (9 artifacts: 3 web-only root KMP
modules + 6 leaf target klib modules).

Supports:
  - --install-local : copies packaged artifacts into ~/.m2/repository for local testing
  - --sign          : signs every artifact with GPG (.asc)
  - --bundle <zip>  : builds a Maven Central Portal upload bundle zip
  - --upload        : uploads the bundle to Sonatype Central Portal API v1 and polls until published
"""

import argparse
import base64
import hashlib
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

LUTA_MODULES = ("ui", "ui-graphics", "ui-skiko")
LEAF_SUFFIXES = ("js", "wasm-js")
LUTA_ARTIFACT_NAMES = {
    mod for mod in LUTA_MODULES
} | {
    f"{mod}-{suffix}" for mod in LUTA_MODULES for suffix in LEAF_SUFFIXES
}

MAVEN_NS = "http://maven.apache.org/POM/4.0.0"
ET.register_namespace("", MAVEN_NS)


def file_hashes(path: Path) -> dict:
    data = path.read_bytes()
    return {
        "size": len(data),
        "md5": hashlib.md5(data).hexdigest(),
        "sha1": hashlib.sha1(data).hexdigest(),
        "sha256": hashlib.sha256(data).hexdigest(),
        "sha512": hashlib.sha512(data).hexdigest(),
    }


def write_checksums(path: Path) -> None:
    hashes = file_hashes(path)
    for algo in ("md5", "sha1", "sha256", "sha512"):
        path.with_name(f"{path.name}.{algo}").write_text(hashes[algo], encoding="utf-8")


def create_empty_javadoc_jar(path: Path) -> None:
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n")


def q(tag: str) -> str:
    return f"{{{MAVEN_NS}}}{tag}"


def set_or_create(parent: ET.Element, tag: str, text: str) -> ET.Element:
    elem = parent.find(q(tag))
    if elem is None:
        elem = ET.SubElement(parent, q(tag))
    elem.text = text
    return elem


def apply_luta_pom_metadata(root: ET.Element, group: str, artifact: str, version: str, description: str) -> None:
    set_or_create(root, "groupId", group)
    set_or_create(root, "artifactId", artifact)
    set_or_create(root, "version", version)
    set_or_create(root, "name", f"Luta Compose {artifact}")
    set_or_create(root, "description", description)
    set_or_create(root, "url", "https://github.com/aryapreetam/luta")

    for old_tag in ("licenses", "developers", "scm"):
        old = root.find(q(old_tag))
        if old is not None:
            root.remove(old)

    licenses = ET.SubElement(root, q("licenses"))
    lic = ET.SubElement(licenses, q("license"))
    ET.SubElement(lic, q("name")).text = "The Apache Software License, Version 2.0"
    ET.SubElement(lic, q("url")).text = "https://www.apache.org/licenses/LICENSE-2.0.txt"
    ET.SubElement(lic, q("distribution")).text = "repo"

    developers = ET.SubElement(root, q("developers"))
    dev = ET.SubElement(developers, q("developer"))
    ET.SubElement(dev, q("id")).text = "aryapreetam"
    ET.SubElement(dev, q("name")).text = "Preetam Bhosle"

    scm = ET.SubElement(root, q("scm"))
    ET.SubElement(scm, q("url")).text = "https://github.com/aryapreetam/luta"
    ET.SubElement(scm, q("connection")).text = "scm:git:https://github.com/aryapreetam/luta.git"
    ET.SubElement(scm, q("developerConnection")).text = "scm:git:ssh://git@github.com/aryapreetam/luta.git"


def inject_gradle_metadata_marker(xml_body: str) -> str:
    marker = (
        "  <!-- This module was also published with a richer model, Gradle metadata,  -->\n"
        "  <!-- which should be used instead. Do not delete the following line which  -->\n"
        "  <!-- is to indicate to Gradle or any Gradle module metadata file consumer  -->\n"
        "  <!-- that they should prefer consuming it instead. -->\n"
        "  <!-- do_not_remove: published-with-gradle-metadata -->\n"
    )
    needle = "  <modelVersion>"
    if needle not in xml_body:
        raise RuntimeError("Generated POM missing <modelVersion> element")
    return '<?xml version="1.0" encoding="UTF-8"?>\n' + xml_body.replace(needle, marker + needle, 1) + "\n"


def rewrite_pom_dependencies_container(
    deps_elem: ET.Element | None,
    group: str,
    version: str,
    source_version: str,
    compose_version: str,
) -> None:
    if deps_elem is None:
        return
    to_remove = []
    for dep in list(deps_elem.findall(q("dependency"))):
        dep_group = dep.findtext(q("groupId")) or ""
        dep_artifact = dep.findtext(q("artifactId")) or ""
        dep_version = dep.findtext(q("version")) or ""

        if dep_group == "org.jetbrains.skiko":
            to_remove.append(dep)
            continue

        if dep_group == "org.jetbrains.compose.ui" and dep_artifact in LUTA_ARTIFACT_NAMES:
            set_or_create(dep, "groupId", group)
            set_or_create(dep, "version", version)
        elif dep_version == source_version or dep_version.endswith("-SNAPSHOT"):
            set_or_create(dep, "version", compose_version)

    for dep in to_remove:
        deps_elem.remove(dep)


def rewrite_leaf_pom(
    src_pom: Path,
    dst_pom: Path,
    group: str,
    artifact: str,
    version: str,
    source_version: str,
    compose_version: str,
) -> None:
    tree = ET.parse(src_pom)
    root = tree.getroot()
    existing_desc = root.findtext(q("description")) or f"Luta zero-Skiko DOM engine module ({artifact})."
    apply_luta_pom_metadata(root, group, artifact, version, existing_desc)

    rewrite_pom_dependencies_container(
        root.find(q("dependencies")), group, version, source_version, compose_version
    )
    dep_mgmt = root.find(q("dependencyManagement"))
    if dep_mgmt is not None:
        rewrite_pom_dependencies_container(
            dep_mgmt.find(q("dependencies")), group, version, source_version, compose_version
        )

    ET.indent(tree, space="  ")
    dst_pom.write_text(inject_gradle_metadata_marker(ET.tostring(root, encoding="unicode")), encoding="utf-8")


def rewrite_module_dep_list(
    items: list[dict],
    group: str,
    version: str,
    source_version: str,
    compose_version: str,
) -> list[dict]:
    new_items = []
    for dep in items:
        dep_group = dep.get("group", "")
        dep_mod = dep.get("module", "")
        if dep_group == "org.jetbrains.skiko":
            continue

        ver_obj = dep.get("version")
        if dep_group == "org.jetbrains.compose.ui" and dep_mod in LUTA_ARTIFACT_NAMES:
            dep["group"] = group
            if isinstance(ver_obj, dict):
                for key in ("requires", "strictly", "prefers"):
                    if key in ver_obj:
                        ver_obj[key] = version
            else:
                dep["version"] = {"requires": version}
        elif isinstance(ver_obj, dict):
            for key in ("requires", "strictly", "prefers"):
                if ver_obj.get(key) == source_version or str(ver_obj.get(key, "")).endswith("-SNAPSHOT"):
                    ver_obj[key] = compose_version
        new_items.append(dep)
    return new_items


def rewrite_leaf_module(
    src_module: Path,
    dst_module: Path,
    dst_dir: Path,
    group: str,
    root_module_name: str,
    artifact: str,
    version: str,
    source_version: str,
    compose_version: str,
) -> None:
    meta = json.loads(src_module.read_text(encoding="utf-8"))

    meta["component"] = {
        "url": f"../../{root_module_name}/{version}/{root_module_name}-{version}.module",
        "group": group,
        "module": root_module_name,
        "version": version,
        "attributes": {
            "org.gradle.status": "release",
        },
    }

    for variant in meta.get("variants", []):
        if "dependencies" in variant:
            variant["dependencies"] = rewrite_module_dep_list(
                variant["dependencies"], group, version, source_version, compose_version
            )
        if "dependencyConstraints" in variant:
            variant["dependencyConstraints"] = rewrite_module_dep_list(
                variant["dependencyConstraints"], group, version, source_version, compose_version
            )

        for fentry in variant.get("files", []):
            old_name = fentry["name"]
            if old_name.endswith("-sources.jar"):
                new_name = f"{artifact}-{version}-sources.jar"
            elif old_name.endswith(".klib"):
                new_name = f"{artifact}-{version}.klib"
            else:
                new_name = old_name.replace(source_version, version)

            target_file = dst_dir / new_name
            if not target_file.exists():
                raise FileNotFoundError(f"Expected packaged file missing: {target_file}")
            hashes = file_hashes(target_file)
            fentry["name"] = new_name
            fentry["url"] = new_name
            fentry["size"] = hashes["size"]
            fentry["sha512"] = hashes["sha512"]
            fentry["sha256"] = hashes["sha256"]
            fentry["sha1"] = hashes["sha1"]
            fentry["md5"] = hashes["md5"]

    dst_module.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")


def write_root_pom(dst_pom: Path, group: str, module_name: str, version: str) -> None:
    root = ET.Element(
        q("project"),
        {
            "{http://www.w3.org/2001/XMLSchema-instance}schemaLocation": (
                "http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd"
            )
        },
    )
    ET.SubElement(root, q("modelVersion")).text = "4.0.0"
    ET.SubElement(root, q("packaging")).text = "pom"
    apply_luta_pom_metadata(
        root,
        group,
        module_name,
        version,
        f"Luta zero-Skiko DOM web engine umbrella module for Compose {module_name} (js and wasmJs).",
    )
    tree = ET.ElementTree(root)
    ET.indent(tree, space="  ")
    dst_pom.write_text(inject_gradle_metadata_marker(ET.tostring(root, encoding="unicode")), encoding="utf-8")


def write_root_module(dst_module: Path, group: str, module_name: str, version: str) -> None:
    def available_at(suffix: str) -> dict:
        leaf = f"{module_name}-{suffix}"
        return {
            "url": f"../../{leaf}/{version}/{leaf}-{version}.module",
            "group": group,
            "module": leaf,
            "version": version,
        }

    meta = {
        "formatVersion": "1.1",
        "component": {
            "group": group,
            "module": module_name,
            "version": version,
            "attributes": {
                "org.gradle.status": "release",
            },
        },
        "createdBy": {
            "gradle": {
                "version": "9.5.0",
            }
        },
        "variants": [
            {
                "name": "jsApiElements-published",
                "attributes": {
                    "org.gradle.category": "library",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-api",
                    "org.jetbrains.kotlin.js.compiler": "ir",
                    "org.jetbrains.kotlin.platform.type": "js",
                },
                "available-at": available_at("js"),
            },
            {
                "name": "jsRuntimeElements-published",
                "attributes": {
                    "org.gradle.category": "library",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-runtime",
                    "org.jetbrains.kotlin.js.compiler": "ir",
                    "org.jetbrains.kotlin.platform.type": "js",
                },
                "available-at": available_at("js"),
            },
            {
                "name": "jsSourcesElements-published",
                "attributes": {
                    "org.gradle.category": "documentation",
                    "org.gradle.dependency.bundling": "external",
                    "org.gradle.docstype": "sources",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-runtime",
                    "org.jetbrains.kotlin.js.compiler": "ir",
                    "org.jetbrains.kotlin.platform.type": "js",
                },
                "available-at": available_at("js"),
            },
            {
                "name": "wasmJsApiElements-published",
                "attributes": {
                    "org.gradle.category": "library",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-api",
                    "org.jetbrains.kotlin.platform.type": "wasm",
                    "org.jetbrains.kotlin.wasm.target": "js",
                },
                "available-at": available_at("wasm-js"),
            },
            {
                "name": "wasmJsRuntimeElements-published",
                "attributes": {
                    "org.gradle.category": "library",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-runtime",
                    "org.jetbrains.kotlin.platform.type": "wasm",
                    "org.jetbrains.kotlin.wasm.target": "js",
                },
                "available-at": available_at("wasm-js"),
            },
            {
                "name": "wasmJsSourcesElements-published",
                "attributes": {
                    "org.gradle.category": "documentation",
                    "org.gradle.dependency.bundling": "external",
                    "org.gradle.docstype": "sources",
                    "org.gradle.jvm.environment": "non-jvm",
                    "org.gradle.usage": "kotlin-runtime",
                    "org.jetbrains.kotlin.platform.type": "wasm",
                    "org.jetbrains.kotlin.wasm.target": "js",
                },
                "available-at": available_at("wasm-js"),
            },
        ],
    }
    dst_module.write_text(json.dumps(meta, indent=2) + "\n", encoding="utf-8")


def resolve_signing_key(key_id: str | None) -> str | None:
    candidate = key_id.strip() if key_id else ""
    if not candidate:
        return None
    check = subprocess.run(
        ["gpg", "--batch", "--no-tty", "--list-secret-keys", candidate],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    if check.returncode == 0:
        return candidate
    print(f"[luta-core] Note: SIGNING_KEY_ID '{candidate}' not matched directly by GPG; using default imported secret key.")
    return None


def sign_file(path: Path, passphrase: str | None, key_id: str | None) -> None:
    cmd = ["gpg", "--batch", "--yes", "--no-tty", "--armor", "--detach-sign"]
    if key_id:
        cmd += ["--local-user", key_id]
    if passphrase:
        cmd += ["--pinentry-mode", "loopback", "--passphrase", passphrase]
    cmd += ["-o", f"{path}.asc", str(path)]
    subprocess.run(cmd, check=True)


def validate_staging_repo(
    staging_dir: Path,
    group: str,
    version: str,
    source_version: str | None = None,
) -> None:
    group_rel = Path(*group.split("."))
    errors: list[str] = []

    expected_artifacts = list(LUTA_MODULES) + [
        f"{mod}-{suffix}" for mod in LUTA_MODULES for suffix in LEAF_SUFFIXES
    ]

    for artifact in expected_artifacts:
        art_dir = staging_dir / group_rel / artifact / version
        if not art_dir.is_dir():
            errors.append(f"Missing artifact directory: {art_dir}")
            continue
        pom_file = art_dir / f"{artifact}-{version}.pom"
        mod_file = art_dir / f"{artifact}-{version}.module"
        for f in (pom_file, mod_file):
            if not f.exists():
                errors.append(f"Missing required metadata file: {f}")
                continue
            text = f.read_text(encoding="utf-8")
            if source_version and source_version in text:
                errors.append(f"Source version '{source_version}' leaked into {f}")
            if "SNAPSHOT" in text and not version.endswith("-SNAPSHOT"):
                errors.append(f"SNAPSHOT reference leaked into {f}")
            if "org.jetbrains.skiko" in text:
                errors.append(f"Skiko dependency leaked into {f}")
        if pom_file.exists():
            pom_text = pom_file.read_text(encoding="utf-8")
            proj_idx = pom_text.find("<project")
            marker_idx = pom_text.find("<!-- do_not_remove: published-with-gradle-metadata -->")
            mv_idx = pom_text.find("<modelVersion>")
            if not (0 <= proj_idx < marker_idx < mv_idx):
                errors.append(f"Gradle metadata marker misplaced in {pom_file}")

        if mod_file.exists():
            meta = json.loads(mod_file.read_text(encoding="utf-8"))
            comp_url = meta.get("component", {}).get("url")
            if comp_url:
                resolved = (art_dir / comp_url).resolve()
                if not resolved.exists():
                    errors.append(f"Broken component.url in {mod_file}: {comp_url}")
            for variant in meta.get("variants", []):
                avail = variant.get("available-at", {}).get("url")
                if avail:
                    resolved = (art_dir / avail).resolve()
                    if not resolved.exists():
                        errors.append(f"Broken available-at url in {mod_file}: {avail}")
                for fentry in variant.get("files", []):
                    fp = art_dir / fentry["url"]
                    if not fp.exists():
                        errors.append(f"Missing variant file {fp}")
                    else:
                        actual = file_hashes(fp)["sha256"]
                        if actual != fentry["sha256"]:
                            errors.append(f"SHA-256 mismatch for {fp}")

    if errors:
        raise RuntimeError("Staging repo validation failed:\n  - " + "\n  - ".join(errors))


def upload_bundle_to_central(bundle_zip: Path, deployment_name: str, username: str, password: str) -> None:
    token = base64.b64encode(f"{username}:{password}".encode("utf-8")).decode("ascii")
    boundary = f"----LutaBoundary{int(time.time() * 1000)}"
    bundle_bytes = bundle_zip.read_bytes()

    body = (
        f"--{boundary}\r\n"
        f'Content-Disposition: form-data; name="bundle"; filename="{bundle_zip.name}"\r\n'
        f"Content-Type: application/zip\r\n\r\n"
    ).encode("utf-8") + bundle_bytes + f"\r\n--{boundary}--\r\n".encode("utf-8")

    upload_url = (
        "https://central.sonatype.com/api/v1/publisher/upload"
        f"?publishingType=AUTOMATIC&name={urllib.parse.quote(deployment_name)}"
    )
    req = urllib.request.Request(
        upload_url,
        data=body,
        method="POST",
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": f"multipart/form-data; boundary={boundary}",
        },
    )

    try:
        with urllib.request.urlopen(req, timeout=180) as resp:
            deployment_id = resp.read().decode("utf-8").strip()
            print(f"[luta-core] Uploaded bundle to Maven Central Portal. Deployment ID: {deployment_id}")
    except urllib.error.HTTPError as e:
        err_body = e.read().decode("utf-8", errors="replace")
        raise RuntimeError(f"Maven Central upload failed ({e.code}): {err_body}") from e

    status_url = f"https://central.sonatype.com/api/v1/publisher/status?id={deployment_id}"
    for attempt in range(1, 61):
        time.sleep(10)
        sreq = urllib.request.Request(
            status_url,
            data=b"",
            method="POST",
            headers={"Authorization": f"Bearer {token}"},
        )
        with urllib.request.urlopen(sreq, timeout=60) as resp:
            payload = json.loads(resp.read().decode("utf-8"))
        state = payload.get("deploymentState", "UNKNOWN")
        errors = {k: v for k, v in (payload.get("errors") or {}).items() if v}
        print(f"[luta-core] Poll #{attempt}: deploymentState={state}")
        if state in ("PUBLISHED", "VALIDATED") or (state == "PUBLISHING" and not errors):
            print(f"[luta-core] Deployment {deployment_id} reached {state} with 0 validation errors.")
            return
        if state == "FAILED" or errors:
            raise RuntimeError(f"Maven Central deployment FAILED:\n{json.dumps(payload, indent=2)}")

    raise TimeoutError(f"Timed out waiting for Maven Central deployment {deployment_id}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Package Luta's 3 modified Compose UI web modules.")
    parser.add_argument("--source-repo", type=Path, help="Local Maven repo containing core/ publications")
    parser.add_argument("--source-version", default="1.13.0-luta-SNAPSHOT", help="Source version emitted by core/gradlew")
    parser.add_argument("--compose-version", default="1.13.0", help="Upstream Compose Multiplatform version for untouched deps")
    parser.add_argument("--group", default="io.github.aryapreetam.luta", help="Target Maven groupId")
    parser.add_argument("--version", required=True, help="Target release version (e.g. 0.0.1)")
    parser.add_argument("--output-dir", type=Path, help="Staging Maven repository output directory")
    parser.add_argument("--install-local", action="store_true", help="Copy packaged artifacts into ~/.m2/repository")
    parser.add_argument("--sign", action="store_true", help="Sign artifacts with GPG (.asc)")
    parser.add_argument("--bundle", type=Path, default=None, help="Output Maven Central Portal bundle .zip path")
    parser.add_argument("--upload", action="store_true", help="Upload bundle to Maven Central Portal (requires --bundle)")
    parser.add_argument("--upload-only", type=Path, default=None, help="Upload an already-built bundle .zip without repackaging")
    args = parser.parse_args()

    if args.upload_only:
        username = os.environ.get("MAVEN_CENTRAL_USERNAME") or os.environ.get("ORG_GRADLE_PROJECT_mavenCentralUsername")
        password = os.environ.get("MAVEN_CENTRAL_PASSWORD") or os.environ.get("ORG_GRADLE_PROJECT_mavenCentralPassword")
        if not username or not password:
            raise RuntimeError("MAVEN_CENTRAL_USERNAME and MAVEN_CENTRAL_PASSWORD must be set for --upload-only")
        upload_bundle_to_central(args.upload_only.resolve(), f"luta-core-{args.version}", username, password)
        return 0

    if not args.source_repo or not args.output_dir:
        parser.error("--source-repo and --output-dir are required unless --upload-only is specified")

    staging_dir: Path = args.output_dir.resolve()
    if staging_dir.exists():
        shutil.rmtree(staging_dir)
    staging_dir.mkdir(parents=True)

    src_group_dir = args.source_repo.resolve() / "org" / "jetbrains" / "compose" / "ui"
    dst_group_dir = staging_dir / Path(*args.group.split("."))

    signable_files: list[Path] = []

    # 1. Package the 6 leaf web artifacts (ui, ui-graphics, ui-skiko x {js, wasm-js})
    for mod in LUTA_MODULES:
        for suffix in LEAF_SUFFIXES:
            artifact = f"{mod}-{suffix}"
            src_dir = src_group_dir / artifact / args.source_version
            if not src_dir.is_dir():
                raise FileNotFoundError(f"Source artifact directory not found: {src_dir}")

            dst_dir = dst_group_dir / artifact / args.version
            dst_dir.mkdir(parents=True, exist_ok=True)

            src_klib = src_dir / f"{artifact}-{args.source_version}.klib"
            src_sources = src_dir / f"{artifact}-{args.source_version}-sources.jar"
            src_pom = src_dir / f"{artifact}-{args.source_version}.pom"
            src_module = src_dir / f"{artifact}-{args.source_version}.module"

            dst_klib = dst_dir / f"{artifact}-{args.version}.klib"
            dst_sources = dst_dir / f"{artifact}-{args.version}-sources.jar"
            dst_javadoc = dst_dir / f"{artifact}-{args.version}-javadoc.jar"
            dst_pom = dst_dir / f"{artifact}-{args.version}.pom"
            dst_module = dst_dir / f"{artifact}-{args.version}.module"

            shutil.copy2(src_klib, dst_klib)
            shutil.copy2(src_sources, dst_sources)
            create_empty_javadoc_jar(dst_javadoc)

            rewrite_leaf_pom(
                src_pom=src_pom,
                dst_pom=dst_pom,
                group=args.group,
                artifact=artifact,
                version=args.version,
                source_version=args.source_version,
                compose_version=args.compose_version,
            )
            rewrite_leaf_module(
                src_module=src_module,
                dst_module=dst_module,
                dst_dir=dst_dir,
                group=args.group,
                root_module_name=mod,
                artifact=artifact,
                version=args.version,
                source_version=args.source_version,
                compose_version=args.compose_version,
            )

            for f in (dst_klib, dst_sources, dst_javadoc, dst_pom, dst_module):
                write_checksums(f)
                signable_files.append(f)

    # 2. Generate the 3 lightweight Web-only root KMP umbrella modules (ui, ui-graphics, ui-skiko)
    for mod in LUTA_MODULES:
        dst_dir = dst_group_dir / mod / args.version
        dst_dir.mkdir(parents=True, exist_ok=True)

        dst_pom = dst_dir / f"{mod}-{args.version}.pom"
        dst_module = dst_dir / f"{mod}-{args.version}.module"

        write_root_pom(dst_pom, args.group, mod, args.version)
        write_root_module(dst_module, args.group, mod, args.version)

        for f in (dst_pom, dst_module):
            write_checksums(f)
            signable_files.append(f)

    # 3. Validate all 9 packaged artifacts before signing/installing/uploading
    validate_staging_repo(staging_dir, args.group, args.version, source_version=args.source_version)
    print(f"[luta-core] Validated 9 artifacts under {args.group}:*:{args.version} in {staging_dir}")

    # 4. Optional GPG signing
    if args.sign:
        passphrase = os.environ.get("SIGNING_PASSWORD") or os.environ.get("ORG_GRADLE_PROJECT_signingInMemoryKeyPassword")
        raw_key_id = os.environ.get("SIGNING_KEY_ID") or os.environ.get("ORG_GRADLE_PROJECT_signingInMemoryKeyId")
        resolved_key_id = resolve_signing_key(raw_key_id)
        for f in signable_files:
            sign_file(f, passphrase=passphrase, key_id=resolved_key_id)
        print(f"[luta-core] GPG-signed {len(signable_files)} files.")

    # 5. Optional install into ~/.m2/repository
    if args.install_local:
        m2_root = Path.home() / ".m2" / "repository"
        shutil.copytree(staging_dir, m2_root, dirs_exist_ok=True)
        print(f"[luta-core] Installed 9 artifacts into {m2_root}")

    # 6. Optional Maven Central Portal bundle zip
    if args.bundle:
        bundle_path: Path = args.bundle.resolve()
        bundle_path.parent.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(bundle_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
            for file_path in sorted(staging_dir.rglob("*")):
                if file_path.is_file():
                    zf.write(file_path, arcname=file_path.relative_to(staging_dir).as_posix())
        print(f"[luta-core] Built Maven Central Portal bundle: {bundle_path} ({bundle_path.stat().st_size} bytes)")

        if args.upload:
            username = os.environ.get("MAVEN_CENTRAL_USERNAME") or os.environ.get("ORG_GRADLE_PROJECT_mavenCentralUsername")
            password = os.environ.get("MAVEN_CENTRAL_PASSWORD") or os.environ.get("ORG_GRADLE_PROJECT_mavenCentralPassword")
            if not username or not password:
                raise RuntimeError("MAVEN_CENTRAL_USERNAME and MAVEN_CENTRAL_PASSWORD must be set for --upload")
            upload_bundle_to_central(bundle_path, f"luta-core-{args.version}", username, password)

    return 0


if __name__ == "__main__":
    import urllib.parse

    sys.exit(main())
