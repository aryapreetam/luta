#!/usr/bin/env python3
"""
Audits Luta's DOM engine implementations (DomComposeOwner, DomOwnedLayer, DomFocusController)
against upstream Compose Multiplatform core interfaces (Owner, OwnedLayer, PlatformFocusOwner).

Fails with exit code 1 if any upstream interface member is neither overridden in Luta's webMain
implementation nor explicitly allowlisted in EXPLICITLY_UNSUPPORTED with a rationale.
"""

from pathlib import Path
import re
import sys

REPO_ROOT = Path(__file__).resolve().parent.parent
CORE_UI = REPO_ROOT / "core" / "compose" / "ui" / "ui" / "src"

CONTRACTS = [
    {
        "name": "Owner",
        "interface_file": CORE_UI / "commonMain/kotlin/androidx/compose/ui/node/Owner.kt",
        "interface_header": r"internal\s+interface\s+Owner\b",
        "impl_file": CORE_UI / "webMain/kotlin/androidx/compose/ui/platform/DomComposeOwner.web.kt",
        "allowlist": {
            "graphicsResourceCache": "DOM engine uses browser-managed CSS/SVG resources instead of Skia GraphicsResourceCache (default null).",
            "soundEffect": "Web browsers do not expose Android system UI click sound effects (default NoSoundEffect).",
            "uiMediaScope": "ExperimentalMediaQueryApi; default null until CMP stabilizes web UiMediaScope.",
            "placementScope": "Default PlacementScope(this) from Owner is exact and shared.",
            "incrementSensitiveComponentCount": "Web browsers have no FLAG_SECURE screen-capture redaction API.",
            "decrementSensitiveComponentCount": "Web browsers have no FLAG_SECURE screen-capture redaction API.",
            "outOfFrameExecutor": "Browser DOM rendering is driven by requestAnimationFrame on the main thread (default null).",
            "voteFrameRate": "Web browsers do not expose display refresh-rate voting APIs.",
        },
    },
    {
        "name": "OwnedLayer",
        "interface_file": CORE_UI / "commonMain/kotlin/androidx/compose/ui/node/OwnedLayer.kt",
        "interface_header": r"internal\s+interface\s+OwnedLayer\b",
        "impl_file": CORE_UI / "webMain/kotlin/androidx/compose/ui/platform/DomOwnedLayer.web.kt",
        "allowlist": {},
    },
    {
        "name": "PlatformFocusOwner",
        "interface_file": CORE_UI / "commonMain/kotlin/androidx/compose/ui/focus/PlatformFocusOwner.kt",
        "interface_header": r"internal\s+interface\s+PlatformFocusOwner\b",
        "impl_file": CORE_UI / "webMain/kotlin/androidx/compose/ui/platform/DomFocusController.web.kt",
        "allowlist": {
            "focusTargetAvailable": "Android-specific initial focus hook; browser focus is driven by explicit user/keyboard interaction.",
        },
    },
]

MEMBER_RE = re.compile(
    r"^\s*(?:@[\w.()\"'=,\s]+\s+)*(?:override\s+)?(?:suspend\s+)?(fun|val|var)\s+(?:<[^>]+>\s+)?([A-Za-z0-9_]+)\b"
)


def extract_interface_members(path: Path, header_pattern: str) -> list[tuple[str, str]]:
    text = path.read_text(encoding="utf-8")
    lines = text.splitlines()
    in_iface = False
    brace_depth = 0
    members: list[tuple[str, str]] = []
    seen: set[str] = set()
    header_re = re.compile(header_pattern)

    for raw in lines:
        stripped = raw.strip()
        if not in_iface:
            if header_re.search(raw):
                in_iface = True
                brace_depth += raw.count("{") - raw.count("}")
            continue

        # Only inspect top-level members of the interface (depth == 1), skip companion/nested types
        if brace_depth == 1 and not stripped.startswith("//") and not stripped.startswith("*"):
            if stripped.startswith("companion object") or stripped.startswith("interface ") or stripped.startswith("class "):
                brace_depth += raw.count("{") - raw.count("}")
                continue
            m = MEMBER_RE.match(raw)
            if m:
                kind, name = m.group(1), m.group(2)
                if name not in seen:
                    seen.add(name)
                    members.append((kind, name))

        brace_depth += raw.count("{") - raw.count("}")
        if brace_depth <= 0:
            break

    return members


def has_override(impl_text: str, name: str) -> bool:
    pat = re.compile(
        rf"\boverride\s+(?:suspend\s+)?(?:fun|val|var)\s+(?:<[^>]+>\s+)?{re.escape(name)}\b"
    )
    return bool(pat.search(impl_text))


def main() -> int:
    failures: list[str] = []
    total_checked = 0
    total_overridden = 0
    total_allowlisted = 0

    for spec in CONTRACTS:
        iface_file: Path = spec["interface_file"]
        impl_file: Path = spec["impl_file"]
        allowlist: dict[str, str] = spec["allowlist"]

        if not iface_file.is_file():
            failures.append(f"Missing interface file: {iface_file}")
            continue
        if not impl_file.is_file():
            failures.append(f"Missing implementation file: {impl_file}")
            continue

        members = extract_interface_members(iface_file, spec["interface_header"])
        if not members:
            failures.append(f"Parsed 0 members from {spec['name']} ({iface_file})")
            continue

        impl_text = impl_file.read_text(encoding="utf-8")
        member_names = {name for _, name in members}

        for allow_name in allowlist:
            if allow_name not in member_names:
                failures.append(
                    f"[{spec['name']}] Stale allowlist entry '{allow_name}' no longer exists in {iface_file.name}"
                )

        overridden_count = 0
        allowlisted_count = 0
        for kind, name in members:
            total_checked += 1
            if has_override(impl_text, name):
                overridden_count += 1
                total_overridden += 1
            elif name in allowlist:
                allowlisted_count += 1
                total_allowlisted += 1
            else:
                failures.append(
                    f"[{spec['name']}] Unoverridden upstream member '{kind} {name}' in {impl_file.name} "
                    f"(override it or document rationale in audit-owner-contract.py allowlist)"
                )

        print(
            f"[owner-audit] {spec['name']}: {len(members)} members "
            f"({overridden_count} overridden, {allowlisted_count} allowlisted)"
        )

    if failures:
        print("\n[owner-audit] FAILED:", file=sys.stderr)
        for f in failures:
            print(f" - {f}", file=sys.stderr)
        return 1

    print(
        f"[owner-audit] PASS ({total_checked} members checked: "
        f"{total_overridden} overridden, {total_allowlisted} allowlisted, 0 unguarded gaps)."
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
