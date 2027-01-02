#!/usr/bin/env node
/**
 * Release Readiness, Changelog Hygiene & Documentation Consistency Gate.
 *
 * Enforces structural safeguards so release mistakes are caught mechanically in CI
 * and locally before tagging:
 *  - CHANGELOG.md top entry brevity (<= 8 bullets on patch releases) and zero internal
 *    class names, file paths, script names, or line-count chatter.
 *  - Zero banned overclaim phrases ("Browser Completeness", "100% Parity") in active docs/blogs.
 *  - Zero internal class/line-count leaks in current-line release blog posts.
 *  - Plugin/core version consistency across README.md, docs/, settings.gradle.kts, and CHANGELOG.md
 *    when libVersion is a non-SNAPSHOT release.
 *  - Zero-Upstream-Pollution check on core/ submodule (0 files outside webMain/).
 *  - Optional --pre-tag checks: clean git tree, core/ HEAD pushed to origin, and green main CI run.
 *
 * Usage:
 *   node scripts/check-release-readiness.mjs --ci [--self-test]
 *   node scripts/check-release-readiness.mjs --pre-tag [--allow-dirty]
 */
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const SCRIPT_DIR = path.dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = path.resolve(SCRIPT_DIR, '..');

const BANNED_INTERNAL_PATTERNS = [
  {
    label: 'internal engine/plugin class name',
    regex: /\b(Dom(?:ComposeOwner|OwnedLayer|InputEventBridge|FrameScheduler|ModalOverlayStack|SemanticsBridge|FontFamilyResolver|FocusController|Paragraph|TextInputService|GraphicsLayer|PointerBridge|LayoutClassifier|AutofillManager|DevDiagnostics|UriHandler)|WebWindowInsetsManager|WebBackNavigationEventInput|RootScrollObserver|ViteConfigGenerator|ParityScriptGenerator|WasmBinaryValidator|AssetManifestGenerator|EntryModuleResolver)\b/g,
  },
  {
    label: 'internal source/script filename',
    regex: /\b[\w-]+\.(?:kt|mjs|py)\b/g,
  },
  {
    label: 'internal script path',
    regex: /\bscripts\/[\w.-]+\b/g,
  },
  {
    label: 'file line-count chatter',
    regex: /\b\d[\d,]*\s*(?:->|→|to)\s*\d[\d,]*\s+lines\b/gi,
  },
];

const BANNED_OVERCLAIM_PATTERNS = [
  { label: 'overclaim phrase ("Browser Completeness")', regex: /\bBrowser\s+(?:Runtime\s+)?Completeness\b/gi },
  { label: 'overclaim phrase ("100% Parity")', regex: /\b100%\s+Parity\b/gi },
];

const VERSION_SYNC_FILES = [
  'README.md',
  'docs/index.md',
  'docs/getting-started/installation.md',
  'docs/getting-started/quickstart.md',
  'docs/configuration/gradle-plugin.md',
  'docs/llms.txt',
];

function parseArgs(argv) {
  const opts = {
    ci: false,
    preTag: false,
    allowDirty: false,
    selfTest: false,
  };
  for (const arg of argv) {
    if (arg === '--ci') opts.ci = true;
    else if (arg === '--pre-tag' || arg === '--release') opts.preTag = true;
    else if (arg === '--allow-dirty') opts.allowDirty = true;
    else if (arg === '--self-test') opts.selfTest = true;
    else if (arg === '-h' || arg === '--help') {
      console.log(`Usage: node scripts/check-release-readiness.mjs [--ci] [--pre-tag] [--allow-dirty] [--self-test]`);
      process.exit(0);
    } else {
      throw new Error(`Unknown option: ${arg}`);
    }
  }
  if (!opts.ci && !opts.preTag && !opts.selfTest) {
    opts.ci = true;
  }
  return opts;
}

function readLibVersion(repoRoot) {
  const propsPath = path.join(repoRoot, 'gradle.properties');
  const content = fs.readFileSync(propsPath, 'utf8');
  const match = content.match(/^libVersion=(.+)$/m);
  if (!match) throw new Error('Missing libVersion in gradle.properties');
  return match[1].trim();
}

export function extractTopChangelogSection(changelogText) {
  const headingRegex = /^## \[([^\]]+)\]\s*-\s*(.+)$/gm;
  const matches = [...changelogText.matchAll(headingRegex)];
  if (matches.length === 0) {
    return null;
  }
  const first = matches[0];
  const start = first.index;
  const end = matches.length > 1 ? matches[1].index : changelogText.length;
  return {
    version: first[1].trim(),
    date: first[2].trim(),
    body: changelogText.slice(start + first[0].length, end),
    raw: changelogText.slice(start, end),
  };
}

export function lintChangelogTopEntry(changelogText, libVersion) {
  const errors = [];
  const top = extractTopChangelogSection(changelogText);
  if (!top) {
    return ['CHANGELOG.md: missing top `## [x.y.z] - ...` release heading.'];
  }

  const isSnapshot = libVersion.endsWith('-SNAPSHOT');
  const baseVersion = libVersion.replace(/-SNAPSHOT$/, '');

  if (!isSnapshot) {
    if (top.version !== libVersion) {
      errors.push(`CHANGELOG.md: top entry is [${top.version}], expected [${libVersion}] to match gradle.properties.`);
    }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(top.date)) {
      errors.push(`CHANGELOG.md: top entry [${top.version}] date is '${top.date}', expected YYYY-MM-DD for non-SNAPSHOT release.`);
    }
  } else if (top.version !== baseVersion && top.version !== libVersion) {
    // Allow snapshot builds before the next changelog section is drafted (previous shipped version still on top).
  }

  // Only apply strict 0.1.1+ brevity & no-jargon rules when top entry is >= 0.1.1 (or matches baseVersion).
  const semverMatch = top.version.match(/^(\d+)\.(\d+)\.(\d+)$/);
  if (semverMatch) {
    const [, maj, min, patch] = semverMatch.map(Number);
    const isPatchRelease = patch > 0;
    const bullets = top.body
      .split(/\r?\n/)
      .filter((line) => /^\s*-\s+\S/.test(line));

    if (isPatchRelease && bullets.length > 8) {
      errors.push(
        `CHANGELOG.md [${top.version}]: patch release has ${bullets.length} bullets (max allowed: 8). Keep patch notes concise and user-facing.`
      );
    }

    if (maj > 0 || min > 1 || (min === 1 && patch >= 1)) {
      for (const rule of BANNED_INTERNAL_PATTERNS) {
        const hits = [...top.body.matchAll(rule.regex)].map((m) => m[0]);
        if (hits.length > 0) {
          const unique = [...new Set(hits)].slice(0, 6).join(', ');
          errors.push(`CHANGELOG.md [${top.version}]: forbidden ${rule.label} found (${unique}).`);
        }
      }
      for (const rule of BANNED_OVERCLAIM_PATTERNS) {
        const hits = [...top.body.matchAll(rule.regex)].map((m) => m[0]);
        if (hits.length > 0) {
          errors.push(`CHANGELOG.md [${top.version}]: forbidden ${rule.label} found (${hits[0]}).`);
        }
      }
    }
  }

  return errors;
}

export function lintBlogAndDocsContent(filesMap, libVersion) {
  const errors = [];
  const isSnapshot = libVersion.endsWith('-SNAPSHOT');

  for (const [relPath, text] of Object.entries(filesMap)) {
    // 1. Overclaim ban across all active docs & blogs (except historical CHANGELOG older entries)
    for (const rule of BANNED_OVERCLAIM_PATTERNS) {
      const hits = [...text.matchAll(rule.regex)].map((m) => m[0]);
      if (hits.length > 0) {
        errors.push(`${relPath}: forbidden ${rule.label} found (${hits[0]}).`);
      }
    }

    // 2. No internal implementation class/line-count leaks in current-line release blog posts
    if (relPath.startsWith('docs/blog/posts/') && relPath !== 'docs/blog/posts/introducing-luta.md') {
      for (const rule of BANNED_INTERNAL_PATTERNS) {
        const hits = [...text.matchAll(rule.regex)].map((m) => m[0]);
        if (hits.length > 0) {
          const unique = [...new Set(hits)].slice(0, 6).join(', ');
          errors.push(`${relPath}: forbidden ${rule.label} in blog post (${unique}).`);
        }
      }
    }

    // 3. Stale plugin/core version coordinates in setup docs when non-SNAPSHOT
    if (!isSnapshot && VERSION_SYNC_FILES.includes(relPath)) {
      const pluginMatches = [...text.matchAll(/id\("io\.github\.aryapreetam\.luta"\)\s+version\s+"([^"]+)"/g)];
      for (const m of pluginMatches) {
        if (m[1] !== libVersion) {
          errors.push(`${relPath}: plugin version "${m[1]}" does not match gradle.properties libVersion="${libVersion}".`);
        }
      }
      const coordMatches = [...text.matchAll(/io\.github\.aryapreetam\.luta:(?:luta-gradle-plugin|ui|ui-graphics|ui-skiko|\*):(\d+\.\d+\.\d+)/g)];
      for (const m of coordMatches) {
        if (m[1] !== libVersion) {
          errors.push(`${relPath}: coordinate version "${m[1]}" does not match gradle.properties libVersion="${libVersion}".`);
        }
      }
      const coreVerFlag = [...text.matchAll(/-Pluta\.coreVersion=(\d+\.\d+\.\d+)/g)];
      for (const m of coreVerFlag) {
        if (m[1] !== libVersion) {
          errors.push(`${relPath}: -Pluta.coreVersion=${m[1]} does not match libVersion=${libVersion}.`);
        }
      }
    }

    // 4. settings.gradle.kts should not hardcode a stale patch version like "Luta 0.1.0"
    if (relPath === 'settings.gradle.kts' && !isSnapshot) {
      const staleSettings = [...text.matchAll(/Luta\s+(\d+\.\d+\.\d+)\b/g)];
      for (const m of staleSettings) {
        if (m[1] !== libVersion) {
          errors.push(`${relPath}: hardcoded version 'Luta ${m[1]}' should be 'Luta ${libVersion.replace(/\.\d+$/, '.x')}' or '${libVersion}'.`);
        }
      }
    }
  }

  return errors;
}

function collectActiveDocFiles(repoRoot) {
  const files = {};
  const addIfExists = (rel) => {
    const abs = path.join(repoRoot, rel);
    if (fs.existsSync(abs) && fs.statSync(abs).isFile()) {
      files[rel] = fs.readFileSync(abs, 'utf8');
    }
  };
  addIfExists('README.md');
  addIfExists('settings.gradle.kts');

  const walk = (relDir) => {
    const absDir = path.join(repoRoot, relDir);
    if (!fs.existsSync(absDir)) return;
    for (const entry of fs.readdirSync(absDir, { withFileTypes: true })) {
      const rel = path.join(relDir, entry.name);
      if (entry.isDirectory()) walk(rel);
      else if (entry.isFile() && /\.(md|txt)$/i.test(entry.name)) {
        files[rel] = fs.readFileSync(path.join(repoRoot, rel), 'utf8');
      }
    }
  };
  walk('docs');
  return files;
}

function git(args, cwd = REPO_ROOT) {
  return execFileSync('git', args, { cwd, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }).trim();
}

function checkCoreSubmoduleInvariant(repoRoot) {
  const coreDir = path.join(repoRoot, 'core');
  if (!fs.existsSync(path.join(coreDir, '.git'))) return [];
  const status = execFileSync('git', ['status', '--porcelain'], {
    cwd: coreDir,
    encoding: 'utf8',
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  if (!status.trim()) return [];
  const violations = status
    .split(/\r?\n/)
    .filter((line) => line.length >= 4)
    .map((line) => line.slice(3).trim().replace(/^.* -> /, ''))
    .filter((f) => f && !/^compose\/ui\/(ui|ui-graphics|ui-skiko)\/src\/webMain\//.test(f));
  if (violations.length > 0) {
    return [`core/ submodule has modified files outside webMain/: ${violations.join(', ')}`];
  }
  return [];
}

const REQUIRED_STATUS_CHECKS = [
  'Plugin Unit & Functional Tests',
  'Web Parity, Input Matrix E2E & Zero-Skiko Gate',
];

export function evaluateCommitCheckRuns(checkRuns) {
  const missingOrFailed = [];
  for (const requiredName of REQUIRED_STATUS_CHECKS) {
    const matching = (checkRuns || []).filter((r) => r.name === requiredName);
    const passed = matching.some((r) => r.status === 'completed' && r.conclusion === 'success');
    if (!passed) {
      const latest = matching[matching.length - 1];
      const state = latest ? `${latest.status}/${latest.conclusion}` : 'missing';
      missingOrFailed.push(`${requiredName} (${state})`);
    }
  }
  return missingOrFailed;
}

function runPreTagChecks(repoRoot, libVersion, allowDirty) {
  const errors = [];
  if (libVersion.endsWith('-SNAPSHOT')) {
    errors.push(`gradle.properties libVersion='${libVersion}' is a SNAPSHOT; bump to a release version before tagging.`);
  }

  const coreDir = path.join(repoRoot, 'core');
  if (fs.existsSync(path.join(coreDir, '.git'))) {
    const coreStatus = git(['status', '--porcelain'], coreDir);
    if (coreStatus && !allowDirty) {
      errors.push(`core/ submodule has uncommitted changes:\n${coreStatus}`);
    }
    const coreHead = git(['rev-parse', 'HEAD'], coreDir);
    const remoteBranches = git(['branch', '-r', '--contains', coreHead], coreDir);
    if (!remoteBranches.split(/\r?\n/).some((b) => b.trim().startsWith('origin/'))) {
      errors.push(
        `core/ HEAD (${coreHead.slice(0, 9)}) is NOT pushed to origin/*. Push core/ before pushing main or tagging v${libVersion} (release.yml uses submodules: true).`
      );
    }
  }

  const rootStatus = git(['status', '--porcelain'], repoRoot);
  if (rootStatus && !allowDirty) {
    errors.push(`Root repository has uncommitted changes:\n${rootStatus}`);
  }

  const currentBranch = git(['rev-parse', '--abbrev-ref', 'HEAD'], repoRoot);
  if (currentBranch !== 'main') {
    errors.push(`Current branch is '${currentBranch}'; cut release tags from 'main' after PR CI passes.`);
  }

  // Verify green required commit check-runs on HEAD via gh api (works with PR-only CI)
  try {
    const headSha = git(['rev-parse', 'HEAD'], repoRoot);
    const raw = execFileSync(
      'gh',
      ['api', `repos/:owner/:repo/commits/${headSha}/check-runs`, '--jq', '.check_runs'],
      { cwd: repoRoot, encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'] }
    );
    const checkRuns = JSON.parse(raw);
    const failedChecks = evaluateCommitCheckRuns(checkRuns);
    if (failedChecks.length > 0) {
      errors.push(
        `Commit ${headSha.slice(0, 7)} is missing green required GitHub check-runs: ${failedChecks.join(', ')}. Wait for PR CI checks to pass before tagging v${libVersion}.`
      );
    }
  } catch (err) {
    errors.push(`Unable to verify green GitHub commit check-runs via 'gh api': ${err.message || err}`);
  }

  return errors;
}

function runSelfTests() {
  // 1. Rejects > 8 bullets on patch release
  const nineBullets = `## [0.1.2] - 2027-01-05\n\n### Fixed\n${Array.from({ length: 9 }, (_, i) => `- Fix item ${i + 1}.`).join('\n')}\n`;
  assert.ok(
    lintChangelogTopEntry(nineBullets, '0.1.2').some((e) => e.includes('9 bullets')),
    'Self-test failed: expected >8 bullets rejection'
  );

  // 2. Rejects internal class names and filenames in CHANGELOG.md
  const leakyChangelog = `## [0.1.2] - 2027-01-05\n\n### Fixed\n- Fixed DomFrameScheduler in DomComposeOwner.web.kt verified by scripts/verify-web-e2e.mjs.\n`;
  const leakyErrors = lintChangelogTopEntry(leakyChangelog, '0.1.2');
  assert.ok(leakyErrors.length >= 2, `Self-test failed: expected internal leak rejections, got ${JSON.stringify(leakyErrors)}`);

  // 3. Rejects Unreleased date when libVersion is non-SNAPSHOT
  const unreleased = `## [0.1.2] - Unreleased\n\n### Fixed\n- Fixed scroll.\n`;
  assert.ok(
    lintChangelogTopEntry(unreleased, '0.1.2').some((e) => e.includes('YYYY-MM-DD')),
    'Self-test failed: expected Unreleased date rejection'
  );

  // 4. Rejects overclaims and internal line-count chatter in blogs + stale versions in docs
  const badDocs = lintBlogAndDocsContent(
    {
      'docs/blog/posts/luta-0-1-2-test.md':
        '# Luta 0.1.2 and Browser Completeness\nDomComposeOwner dropped from 2,501 to 1,687 lines.\n',
      'README.md': 'id("io.github.aryapreetam.luta") version "0.1.1"\n',
      'settings.gradle.kts': 'error("Luta 0.1.0 web core targets CMP 1.13.0")\n',
    },
    '0.1.2'
  );
  assert.ok(badDocs.some((e) => e.includes('Browser Completeness')), 'Self-test failed: expected Browser Completeness rejection');
  assert.ok(badDocs.some((e) => e.includes('line-count')), 'Self-test failed: expected line-count rejection');
  assert.ok(badDocs.some((e) => e.includes('DomComposeOwner')), 'Self-test failed: expected internal class rejection');
  assert.ok(badDocs.some((e) => e.includes('README.md')), 'Self-test failed: expected stale plugin version rejection');
  assert.ok(badDocs.some((e) => e.includes('settings.gradle.kts')), 'Self-test failed: expected stale settings.gradle.kts rejection');

  // 5. Commit check-runs matcher accepts both green checks and rejects partial/missing checks
  assert.deepEqual(
    evaluateCommitCheckRuns([
      { name: 'Plugin Unit & Functional Tests', status: 'completed', conclusion: 'success' },
      { name: 'Web Parity, Input Matrix E2E & Zero-Skiko Gate', status: 'completed', conclusion: 'success' },
    ]),
    [],
    'Self-test failed: expected both green check-runs to pass'
  );
  const partialChecks = evaluateCommitCheckRuns([
    { name: 'Plugin Unit & Functional Tests', status: 'completed', conclusion: 'success' },
    { name: 'Web Parity, Input Matrix E2E & Zero-Skiko Gate', status: 'completed', conclusion: 'failure' },
  ]);
  assert.equal(partialChecks.length, 1, 'Self-test failed: expected failing check-run to be flagged');

  console.log('[release-readiness] Self-tests PASS (6 guards verified).');
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.selfTest) {
    runSelfTests();
    if (!opts.ci && !opts.preTag) return;
  }

  const libVersion = readLibVersion(REPO_ROOT);
  const changelogText = fs.readFileSync(path.join(REPO_ROOT, 'CHANGELOG.md'), 'utf8');
  const docFiles = collectActiveDocFiles(REPO_ROOT);

  const errors = [
    ...lintChangelogTopEntry(changelogText, libVersion),
    ...lintBlogAndDocsContent(docFiles, libVersion),
    ...checkCoreSubmoduleInvariant(REPO_ROOT),
  ];

  if (opts.preTag) {
    errors.push(...runPreTagChecks(REPO_ROOT, libVersion, opts.allowDirty));
  }

  if (errors.length > 0) {
    console.error(`[release-readiness] FAILED (${errors.length} issue(s)) for libVersion=${libVersion}:`);
    for (const err of errors) {
      console.error(` - ${err}`);
    }
    process.exit(1);
  }

  console.log(
    `[release-readiness] PASS (${opts.preTag ? 'pre-tag' : 'ci'} mode, libVersion=${libVersion}, ${Object.keys(docFiles).length} doc/config files checked).`
  );

  if (opts.preTag) {
    console.log(`\nPost-publish checklist for v${libVersion}:`);
    console.log(`  1. Wait for Maven Central & Gradle Plugin Portal HTTP 200 for ${libVersion}.`);
    console.log(`  2. Bump Luta plugin to "${libVersion}" in downstream repos: now-in-cmp, luta-starter, compose-material-3-gallery.`);
    console.log(`  3. Refresh benchmark tables if core/ or luta-plugin changed: node scripts/run-release-benchmarks.mjs`);
  }
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  main();
}
