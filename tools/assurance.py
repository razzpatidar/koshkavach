#!/usr/bin/env python3
"""ID-SAS-001 evidence checker and release bundler. Python 3.10+; stdlib only.

This is a metadata/evidence gate, not a proof of system correctness or a secure
sandbox. Put the gate in protected CI and require independent human review.
"""
from __future__ import annotations

import argparse
from datetime import datetime, timezone, date
import fnmatch
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
ASSURANCE = ROOT / 'assurance'
STEPS = ('build', 'format', 'static', 'unit', 'integration', 'coverage',
         'dependency', 'test_quality', 'mutation', 'fault')
# Include inputs that can change executable behavior or the assurance gate itself.
# Do not fingerprint output directories or credentials. This is a review-scope
# fingerprint, not a substitute for protected CI or signed provenance.
BUILD_INPUT_NAMES = {
    'pom.xml', 'build.gradle', 'build.gradle.kts', 'settings.gradle',
    'settings.gradle.kts', 'gradle.properties', 'libs.versions.toml',
    'gradlew', 'gradlew.bat', 'mvnw', 'mvnw.cmd', 'Makefile', 'GNUmakefile',
    'CMakeLists.txt', 'CMakePresets.json', 'CMakeUserPresets.json',
    'vcpkg.json', 'vcpkg-configuration.json', 'conanfile.py', 'conanfile.txt',
    'Cargo.toml', 'Cargo.lock', 'go.mod', 'go.sum', 'go.work', 'go.work.sum',
    'package.json', 'package-lock.json', 'pnpm-lock.yaml', 'pnpm-workspace.yaml',
    'yarn.lock', 'bun.lock', 'bun.lockb', 'pyproject.toml', 'uv.lock',
    'poetry.lock', 'Pipfile', 'Pipfile.lock', 'tox.ini', 'pytest.ini',
    '.pre-commit-config.yaml', '.gitmodules', 'Jenkinsfile',
    'rust-toolchain', 'rust-toolchain.toml', 'rustfmt.toml', '.rustfmt.toml',
    'clippy.toml', '.clippy.toml', 'deny.toml', 'audit.toml', 'build.rs',
    '.clang-format', '_clang-format', '.clang-tidy', '.clangd',
    'meson.build', 'meson_options.txt', 'meson.options',
    '.golangci.yml', '.golangci.yaml', '.golangci.toml', '.golangci.json',
    'staticcheck.conf', '.editorconfig', 'gradle.lockfile',
    'detekt.yml', 'detekt.yaml', 'detekt-baseline.xml', 'checkstyle.xml',
    'spotbugs-exclude.xml', 'spotbugs-include.xml', 'lombok.config',
    'verification-metadata.xml', 'verification-keyring.keys', 'verification-keyring.gpg',
    'CMakeSettings.json', 'CTestConfig.cmake', 'vcpkg-lock.json', 'conan.lock',
    'buf.yaml', 'buf.gen.yaml', 'buf.lock', 'modules.txt',
}
BUILD_INPUT_PATTERNS = ('Dockerfile*', '*Dockerfile', 'compose*.yml',
                        'compose*.yaml', 'docker-compose*.yml',
                        'docker-compose*.yaml', 'requirements*.txt',
                        '*.csproj', '*.sln', '*.props', '*.targets', '*.cmake',
                        '*.gradle', '*.gradle.kts', '*.lockfile', '*.proto',
                        '*.slnx', '*.vcxproj', '*.vcxproj.filters')
GATE_INPUT_ROOTS = ('ci/', '.github/workflows/', '.gitea/workflows/',
                    '.mvn/', 'gradle/', 'buildSrc/', 'build-logic/', '.cargo/',
                    'cmake/', 'config/detekt/', 'config/checkstyle/',
                    'config/spotbugs/', '.claude/skills/',
                    '.claude/rules/', '.agents/skills/', '.codex/')
GATE_INPUT_FILES = {
    'AGENTS.md', 'CLAUDE.md', 'tools/assurance.py',
    'tools/pretool_policy.py', 'docs/assurance/ID-SAS-001.md',
    'docs/assurance/WORKFLOW.md', 'docs/assurance/PROFILES.md',
    'docs/assurance/SCHEMA.md', 'docs/assurance/SKILL-CATALOG.md',
    'docs/assurance/LANGUAGE-SETUP.md',
    'assurance/waivers.json',
}
REQUIRED_DOCS = {
    'ID-AL1': ('assurance-profile.md', 'requirements.md', 'derived-requirements.md',
               'threat-model.md', 'traceability.md', 'verification-plan.md',
               'release-checklist.md', 'operational-recovery.md', 'release-notes.md', 'changed-requirements.md', 'security-review.md'),
    'ID-AL2': ('assurance-profile.md', 'requirements.md', 'traceability.md',
               'verification-notes.md', 'release-checklist.md', 'release-notes.md', 'changed-requirements.md'),
}
VALID_LEVELS = {f'ID-AL{i}' for i in range(1, 5)}
REQ_ID = re.compile(r'^(REQ|DERIVED|SEC|DATA|OPS)-[A-Z][A-Z0-9]*-\d{3,}$')
WAIVER_ID = re.compile(r'^WAIVER-\d{4}-\d{4,}$')


def now():
    return datetime.now(timezone.utc).isoformat(timespec='seconds')


def load(relative, default=None):
    p = ROOT / relative
    if not p.is_file():
        if default is not None:
            return default
        raise ValueError(f'Missing {relative}')
    try:
        return json.loads(p.read_text(encoding='utf-8'))
    except json.JSONDecodeError as exc:
        raise ValueError(f'Invalid JSON in {relative}: {exc}') from exc


def safe_path(relative):
    if not isinstance(relative, str) or not relative or '\\' in relative or '\0' in relative:
        return None
    p = Path(relative)
    if p.is_absolute() or '..' in p.parts:
        return None
    candidate = (ROOT / p).resolve()
    try:
        candidate.relative_to(ROOT.resolve())
    except ValueError:
        return None
    return candidate


def git(*args):
    try:
        out = subprocess.run(['git', *args], cwd=ROOT, stdout=subprocess.PIPE,
                             stderr=subprocess.DEVNULL, text=True, timeout=10)
        return out.stdout.strip() if out.returncode == 0 else 'unknown'
    except (FileNotFoundError, subprocess.TimeoutExpired):
        return 'unknown'


def digest(p):
    h = hashlib.sha256()
    with p.open('rb') as inp:
        for chunk in iter(lambda: inp.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()


SOURCE_EXTENSIONS = {'.java', '.kt', '.kts', '.cpp', '.cc', '.c', '.h', '.hpp',
                     '.cxx', '.hh', '.hxx', '.ipp', '.inl', '.tpp', '.ixx', '.cppm',
                     '.c++', '.h++', '.mpp', '.cu', '.cuh',
                     '.py', '.go', '.js', '.jsx', '.ts', '.tsx', '.rs', '.cs', '.sql'}


def module_paths(modules):
    """Return source file ownership. Unmatched program files are a gate finding."""
    excluded = ('tools/', 'tests/', 'test/', 'docs/', 'assurance/', 'ci/',
                '.claude/', '.codex/', '.agents/', 'artifacts/', 'release/',
                'build/', 'target/', 'dist/', '.git/')
    # Prefer tracked files to avoid treating temp build trees as project sources.
    candidates = project_files()
    result = {}
    for rel in candidates:
        if not rel or rel.startswith(excluded) or Path(rel).suffix.lower() not in SOURCE_EXTENSIONS:
            continue
        p = safe_path(rel)
        if not p or not p.is_file():
            continue
        owner = [m for m in modules if any(fnmatch.fnmatch(rel, pat) for pat in m.get('paths', []))]
        result[rel] = owner
    return result


def project_files():
    """Tracked and non-ignored untracked files, excluding generated directories."""
    listed = git('ls-files', '--cached', '--others', '--exclude-standard')
    if listed != 'unknown':
        return [s for s in listed.splitlines() if s]
    excluded_dirs = {'.git', 'build', 'target', 'dist', 'release', 'artifacts',
                     '__pycache__', 'node_modules', '.gradle', '.venv', 'venv'}
    paths = []
    for base, dirs, names in os.walk(ROOT):
        dirs[:] = [d for d in dirs if d not in excluded_dirs]
        paths.extend((Path(base) / name).relative_to(ROOT).as_posix()
                     for name in names)
    return paths


def is_build_or_gate_input(relative):
    p = Path(relative)
    if (relative in GATE_INPUT_FILES or relative.startswith(GATE_INPUT_ROOTS)
            or relative.startswith('docs/assurance/languages/')):
        return True
    # Workspaces may carry their own toolchain/config directory at any depth.
    parts = p.parts
    if any(part in {'.cargo', '.mvn', 'gradle', 'buildSrc', 'build-logic', 'cmake'}
           for part in parts[:-1]):
        return True
    if p.name in BUILD_INPUT_NAMES or any(fnmatch.fnmatch(p.name, pat)
                                           for pat in BUILD_INPUT_PATTERNS):
        return True
    return False


def scope_files(modules):
    selected = {'assurance/config.json', 'assurance/requirements.json',
                'assurance/traceability.json'} | GATE_INPUT_FILES
    docs = ROOT / 'docs/assurance/project'
    if docs.is_dir():
        selected.update(p.relative_to(ROOT).as_posix() for p in docs.rglob('*.md'))
    for rel, owners in module_paths(modules).items():
        if owners:
            selected.add(rel)
    for rel in project_files():
        if is_build_or_gate_input(rel):
            selected.add(rel)
        # Include explicitly owned non-source inputs (resources, scripts, fixtures)
        # and test-tree files even if no individual trace row references them.
        if (rel.startswith(('tests/', 'test/')) or
                any(fnmatch.fnmatch(rel, pat) for m in modules for pat in m.get('paths', []))):
            # Approval state remains intentionally outside the reviewed scope.
            if rel != 'assurance/approvals.json' and not rel.startswith(('artifacts/', 'release/')):
                selected.add(rel)
    trace = load('assurance/traceability.json', {'traceability': []})
    for row in trace.get('traceability', []):
        if isinstance(row, dict):
            selected.update(x for kind in ('tests', 'implementation')
                            for x in row.get(kind, []) if isinstance(x, str))
    return selected


def scope_digest(modules):
    """Fingerprint source, build, CI and verification inputs; exclude approvals."""
    h = hashlib.sha256()
    for rel in sorted(scope_files(modules)):
        p = safe_path(rel)
        h.update(rel.encode('utf-8') + b'\0')
        # Include missing references in the fingerprint, not just present files.
        h.update((digest(p) if p and p.is_file() else 'MISSING').encode('ascii') + b'\n')
    return h.hexdigest()


def level_number(value):
    return int(value[-1])


def issues():
    return {'generated_at': now(), 'standard': 'ID-SAS-001 v0.1 Draft',
            'errors': [], 'warnings': [], 'waived': [], 'status': 'BLOCKED'}


def add(report, code, where, detail, warning=False):
    report['warnings' if warning else 'errors'].append(
        {'code': code, 'where': where, 'detail': detail})


def validate_config(report, config):
    if config.get('schema') != 1:
        add(report, 'CONFIG', 'assurance/config.json', 'Unsupported or missing schema: expected 1')
    if not config.get('project') or config['project'] == 'UNCONFIGURED':
        add(report, 'CONFIG', 'assurance/config.json', 'Set a real project name')
    artifacts = config.get('build_artifacts', [])
    if not isinstance(artifacts, list):
        add(report, 'CONFIG', 'build_artifacts', 'Must be an array of exact project-relative output file paths')
    else:
        if len(set(str(a) for a in artifacts)) != len(artifacts):
            add(report, 'CONFIG', 'build_artifacts', 'Duplicate artifact path')
        for rel in artifacts:
            if not isinstance(rel, str) or any(char in rel for char in '*?[]') or not safe_path(rel):
                add(report, 'CONFIG', 'build_artifacts', f'Invalid artifact output path: {rel!r}')
    mods = config.get('modules')
    if not isinstance(mods, list) or not mods:
        add(report, 'CONFIG', 'assurance/config.json', 'Declare one or more real assurance modules')
        return []
    names = set()
    for m in mods:
        if not isinstance(m, dict):
            add(report, 'CONFIG', 'modules', 'Module must be an object')
            continue
        name = m.get('id')
        if not isinstance(name, str) or not re.fullmatch(r'[A-Z][A-Z0-9_-]*', name):
            add(report, 'CONFIG', 'modules', f'Invalid module id: {name}')
            continue
        if name in names:
            add(report, 'CONFIG', name, 'Duplicate module id')
        names.add(name)
        if m.get('level') not in VALID_LEVELS:
            add(report, 'CONFIG', name, 'Invalid assurance level')
        if not isinstance(m.get('paths'), list) or not m.get('paths'):
            add(report, 'CONFIG', name, 'Provide module source paths/globs')
        else:
            for pat in m['paths']:
                if not isinstance(pat, str) or '..' in Path(pat).parts or pat.startswith('/'):
                    add(report, 'CONFIG', name, f'Unsafe source pattern: {pat}')
        for flag in ('integration_required', 'security_sensitive', 'mutation_sensitive'):
            if not isinstance(m.get(flag), bool):
                add(report, 'CONFIG', name, f'{flag} must be true/false; explicitly assess applicability')
        coverage = m.get('branch_coverage_min')
        if coverage is not None and (type(coverage) not in (int, float) or coverage < 0 or coverage > 100):
            add(report, 'CONFIG', name, 'branch_coverage_min must be null or 0..100')
    return [m for m in mods if isinstance(m, dict) and m.get('level') in VALID_LEVELS]


def configured_artifacts(config):
    """Exact artifact paths; no wildcard discovery or external paths."""
    raw = config.get('build_artifacts', [])
    if not isinstance(raw, list):
        return []
    return [rel for rel in raw if isinstance(rel, str) and safe_path(rel)
            and not any(c in rel for c in '*?[]')]


def verify_recorded_artifacts(report, run, config, stage):
    expected = configured_artifacts(config)
    if not expected:
        if stage == 'release':
            add(report, 'BUILD_ARTIFACT_UNDECLARED', 'build_artifacts',
                'Declare exact release artifacts in assurance/config.json before the verified build')
        elif stage == 'pr':
            add(report, 'BUILD_ARTIFACT_UNDECLARED', 'build_artifacts',
                'Release artifact provenance will be required at release', warning=True)
        return
    recorded = run.get('artifacts', [])
    if not isinstance(recorded, list):
        add(report, 'BUILD_ARTIFACT_UNVERIFIED', 'run.json', 'Missing build output manifest')
        return
    recorded_by_path = {a.get('path'): a for a in recorded if isinstance(a, dict)
                        and isinstance(a.get('path'), str)}
    for rel in expected:
        data = recorded_by_path.get(rel)
        p = safe_path(rel)
        if not data or data.get('status') != 'BUILT' or not isinstance(data.get('sha256'), str):
            add(report, 'BUILD_ARTIFACT_UNVERIFIED', rel,
                'No successful artifact record from this verified build')
        elif not p or not p.is_file() or digest(p) != data['sha256']:
            add(report, 'BUILD_ARTIFACT_CHANGED', rel,
                'Build output is missing or no longer matches its recorded SHA-256')


def verify_release_artifact(report, artifact, run, config):
    """Require release file to equal a verified build output from the same run."""
    if not artifact.is_file():
        add(report, 'ARTIFACT_MISSING', str(artifact), 'Release artifact does not exist')
        return
    if artifact not in {safe_path(rel) for rel in configured_artifacts(config)}:
        add(report, 'ARTIFACT_NOT_DECLARED', str(artifact),
            'Release file must exactly match a configured build_artifacts path')
        return
    recorded = run.get('artifacts', []) if isinstance(run, dict) else []
    matches = [a for a in recorded if isinstance(a, dict) and
               safe_path(a.get('path')) == artifact and a.get('status') == 'BUILT']
    if not matches or matches[0].get('sha256') != digest(artifact):
        add(report, 'ARTIFACT_NOT_VERIFIED', str(artifact),
            'Release SHA-256 does not match an artifact produced by the supplied verification run')


def check_metadata(report, config, modules, stage, run):
    for rel, owners in module_paths(modules).items():
        if not owners:
            add(report, 'UNCLASSIFIED_SOURCE', rel,
                'Program source file is not assigned to any assurance module',
                warning=(stage == 'dev'))
        elif len(owners) > 1:
            add(report, 'OVERLAPPING_MODULES', rel,
                'Source file belongs to several modules; apply strictest level', warning=True)
    reqdata = load('assurance/requirements.json', {'requirements': []})
    tracedata = load('assurance/traceability.json', {'traceability': []})
    approvals = load('assurance/approvals.json', {'approvals': []})
    reqs, traces = reqdata.get('requirements', []), tracedata.get('traceability', [])
    if not isinstance(reqs, list) or not isinstance(traces, list):
        add(report, 'DATA_FORMAT', 'assurance/', 'Requirements and traceability must be arrays')
        return
    critical = [m for m in modules if level_number(m['level']) <= 2]
    if stage == 'release' and critical:
        for field in ('release_owner', 'runtime_version', 'dependency_lock_hash',
                      'migration_version', 'configuration_version'):
            value = config.get(field)
            if not isinstance(value, str) or len(value.strip()) < 3 or value.startswith('NOT_') or value == 'UNCONFIGURED':
                add(report, 'PROVENANCE_MISSING', field,
                    'Document actual value or justified N/A (not an unreviewed placeholder)')
    for m in modules:
        if m['level'] == 'ID-AL1' and not m.get('integration_required'):
            add(report, 'INTEGRATION_REQUIRED', m.get('id', '?'),
                'ID-AL1 integration verification is mandatory under §5 unless explicitly waived')
    current_scope_sha = scope_digest(modules) if stage == 'release' else None
    mod_by_id = {m.get('id'): m for m in modules}
    req_by_id, trace_by_id = {}, {}
    for r in reqs:
        if not isinstance(r, dict):
            add(report, 'REQ_FORMAT', 'requirements.json', 'Requirement must be an object')
            continue
        rid = r.get('id')
        if not isinstance(rid, str) or not REQ_ID.fullmatch(rid):
            add(report, 'REQ_FORMAT', str(rid), 'Invalid stable requirement ID')
            continue
        if rid in req_by_id:
            add(report, 'REQ_DUPLICATE', rid, 'Requirement ID reused')
        req_by_id[rid] = r
        if r.get('module') not in mod_by_id:
            add(report, 'REQ_MODULE', rid, 'Requirement references undefined module')
        if not isinstance(r.get('shall'), str) or len(r['shall'].strip()) < 15:
            add(report, 'REQ_QUALITY', rid, 'Write a specific, testable shall statement')
        if not isinstance(r.get('owner'), str) or not r.get('owner', '').strip():
            add(report, 'REQ_QUALITY', rid, 'Requirement owner is missing')
    for t in traces:
        if not isinstance(t, dict):
            add(report, 'TRACE_FORMAT', 'traceability.json', 'Trace must be an object')
            continue
        rid = t.get('requirement')
        if rid in trace_by_id:
            add(report, 'TRACE_DUPLICATE', str(rid), 'Multiple trace rows for requirement')
        trace_by_id[rid] = t
        if rid not in req_by_id:
            add(report, 'TRACE_ORPHAN', str(rid), 'Trace references undefined requirement')
    for m in modules:
        name = m.get('id')
        level = m['level']
        is_critical = level_number(level) <= 2
        mreq = [r for r in reqs if isinstance(r, dict) and r.get('module') == name]
        if not mreq and is_critical:
            add(report, 'MISSING_REQUIREMENTS', name, 'ID-AL1/2 module has no requirements')
        for r in mreq:
            rid = r.get('id')
            t = trace_by_id.get(rid)
            if not t:
                if is_critical:
                    add(report, 'TRACE_MISSING', str(rid), 'Critical requirement lacks traceability')
                continue
            if t.get('status') not in ('planned', 'implemented', 'verified'):
                add(report, 'TRACE_STATUS', str(rid), 'Use planned, implemented, or verified')
            if is_critical and stage in ('pr', 'release') and t.get('status') != 'verified':
                add(report, 'TRACE_UNVERIFIED', str(rid), 'Critical requirement must be verified')
            for kind in ('implementation', 'tests', 'evidence'):
                entries = t.get(kind, [])
                if not isinstance(entries, list):
                    add(report, 'TRACE_FORMAT', str(rid), f'{kind} must be an array')
                    continue
                if is_critical and stage in ('pr', 'release') and not entries:
                    add(report, 'TRACE_GAP', str(rid), f'Missing {kind} mapping')
                for item in entries:
                    if kind == 'evidence' and isinstance(item, str) and item.startswith('run:'):
                        step = item[4:]
                        if step not in STEPS:
                            add(report, 'TRACE_EVIDENCE', str(rid), f'Unknown CI step {step}')
                        elif stage in ('pr', 'release') and (not run or run.get('results', {}).get(step, {}).get('status') != 'PASS'):
                            add(report, 'TRACE_EVIDENCE', str(rid), f'No passing recorded run for {step}')
                        continue
                    p = safe_path(item)
                    if not p or (stage in ('pr', 'release') and not p.is_file()):
                        add(report, 'TRACE_PATH', str(rid), f'Missing/unsafe {kind}: {item}')
                        continue
                    if kind == 'tests' and stage in ('pr', 'release') and rid not in p.read_text(encoding='utf-8', errors='replace'):
                        add(report, 'TEST_LINK', str(rid), f'Test file {item} must mention requirement ID')
            impls = t.get('implementation', [])
            if is_critical and stage in ('pr', 'release') and isinstance(impls, list):
                if not any(any(fnmatch.fnmatch(i, pat) for pat in m.get('paths', [])) for i in impls if isinstance(i, str)):
                    add(report, 'TRACE_IMPL', str(rid), 'No implementation mapped to module path')
        if stage == 'release' and is_critical:
            needed_docs = list(REQUIRED_DOCS[level])
            if m.get('mutation_sensitive'):
                needed_docs.append('migration-summary.md')
            if m.get('security_sensitive') and 'security-review.md' not in needed_docs:
                needed_docs.append('security-review.md')
            for doc in needed_docs:
                p = ROOT / 'docs/assurance/project' / doc
                if not p.is_file():
                    add(report, 'DOC_MISSING', name, f'Missing docs/assurance/project/{doc}')
                elif 'Status: Draft' in p.read_text(encoding='utf-8'):
                    add(report, 'DOC_DRAFT', name, f'{doc} is still a draft')
            necessary = ['code-review', 'release-approval']
            if level == 'ID-AL1':
                necessary += ['security-review', 'coverage-review']
            elif m.get('security_sensitive'):
                necessary.append('security-review')
            if m.get('mutation_sensitive'):
                necessary.append('transaction-review')
            for kind in necessary:
                valid = [a for a in approvals.get('approvals', []) if isinstance(a, dict) and
                         a.get('module') == name and a.get('type') == kind and
                         isinstance(a.get('reviewer'), str) and len(a['reviewer'].strip()) >= 3 and
                         a.get('reviewer', '').lower() not in ('claude', 'codex', 'ai') and
                         isinstance(a.get('reference'), str) and len(a['reference'].strip()) >= 3 and
                         isinstance(a.get('approved_at'), str) and a.get('human') is True and
                         a.get('reviewed_scope_sha256') == current_scope_sha]
                if not valid:
                    add(report, 'APPROVAL_MISSING', name, f'Missing documented human {kind} attestation')


def validate_run(report, run, config, modules, stage):
    if stage not in ('pr', 'release'):
        return
    if any(level_number(m['level']) <= 2 for m in modules):
        if git('rev-parse', 'HEAD') == 'unknown':
            add(report, 'BUILD_PROVENANCE', 'git', 'Critical verification must reference a real Git commit')
        elif git('status', '--porcelain', '--untracked-files=no') not in ('', 'unknown'):
            add(report, 'RUN_STALE', 'git', 'Tracked changes are not committed; test and review a committed source tree')
        untracked = git('ls-files', '--others', '--exclude-standard')
        if untracked != 'unknown' and set(untracked.splitlines()) & scope_files(modules):
            add(report, 'RUN_STALE', 'git', 'Untracked source, build or assurance inputs must be committed')
    if run is None:
        add(report, 'RUN_MISSING', 'verification', 'Supply --run path/to/run.json from assurance.py run')
        return
    if run.get('schema') != 2:
        add(report, 'RUN_FORMAT', 'run.json', 'Run manifest schema 2 required; regenerate with current harness')
    expected_config = digest(ASSURANCE / 'config.json')
    if run.get('scope_sha256') != scope_digest(modules):
        add(report, 'RUN_STALE', 'verification', 'Code/requirement/test/doc scope changed since run')
    if run.get('scope_sha256_after') != run.get('scope_sha256'):
        add(report, 'RUN_STALE', 'verification', 'Verification modified reviewed inputs during execution')
    if run.get('config_sha256') != expected_config:
        add(report, 'RUN_STALE', 'verification', 'Run used a different assurance/config.json')
    sha = git('rev-parse', 'HEAD')
    if sha != 'unknown' and run.get('git_commit') != sha:
        add(report, 'RUN_STALE', 'verification', 'Run is from a different Git commit')
    needed = {'build', 'format', 'unit'} if any(level_number(m['level']) <= 2 for m in modules) else set()
    if any(m['level'] == 'ID-AL1' for m in modules):
        needed |= {'static', 'coverage'}
    if any(m.get('integration_required') and level_number(m['level']) <= 2 for m in modules):
        needed.add('integration')
    for s in sorted(needed):
        if run.get('results', {}).get(s, {}).get('status') != 'PASS':
            add(report, 'RUN_FAILED', s, 'No PASS from configured command')
    if any(level_number(m['level']) <= 2 for m in modules):
        if run.get('results', {}).get('dependency', {}).get('status') == 'NOT_CONFIGURED':
            add(report, 'RECOMMENDED_CHECK', 'dependency',
                'Dependency vulnerability analysis not configured; document applicability', warning=True)
    for s, result in run.get('results', {}).items():
        if s not in STEPS or not isinstance(result, dict):
            add(report, 'RUN_FORMAT', str(s), 'Unexpected step or invalid step record')
            continue
        if result.get('status') == 'FAIL':
            add(report, 'RUN_FAILED', s, 'Configured command failed')
        if result.get('status') in ('PASS', 'FAIL'):
            log = result.get('log')
            p = safe_path(log)
            if not p or not log.startswith('artifacts/assurance-runs/') or not p.is_file() or digest(p) != result.get('log_sha256'):
                add(report, 'RUN_LOG_INTEGRITY', s, 'Recorded command log missing or hash mismatch')
    critical = [m for m in modules if level_number(m['level']) <= 2]
    if critical:
        verify_recorded_artifacts(report, run, config, stage)
    if any(m['level'] == 'ID-AL1' for m in critical) and run.get('results', {}).get('test_quality', {}).get('status') == 'NOT_CONFIGURED':
        add(report, 'RECOMMENDED_CHECK', 'test_quality',
            'Configure test-quality verification or document manual assertion/mutation review', warning=True)


def apply_waivers(report):
    raw = load('assurance/waivers.json', {'waivers': []})
    known = set()
    usable = set()
    for w in raw.get('waivers', []):
        if not isinstance(w, dict):
            add(report, 'WAIVER_INVALID', 'waivers.json', 'Waiver must be an object')
            continue
        wid = w.get('id')
        if not isinstance(wid, str) or not WAIVER_ID.fullmatch(wid) or wid in known:
            add(report, 'WAIVER_INVALID', str(wid), 'Invalid or duplicate waiver ID')
            continue
        known.add(wid)
        try:
            valid_date = date.fromisoformat(w.get('expires', '')) >= date.today()
        except (TypeError, ValueError):
            valid_date = False
        if not all(isinstance(w.get(k), str) and len(w[k].strip()) >= 5 for k in ('reason', 'risk', 'approved_by', 'follow_up', 'scope')) or not valid_date:
            add(report, 'WAIVER_INVALID', wid, 'Missing justification, approval, follow-up, scope or unexpired date')
            continue
        if w['approved_by'].lower().strip() in ('claude', 'codex', 'ai'):
            add(report, 'WAIVER_INVALID', wid, 'AI cannot approve waivers')
            continue
        usable.add(w['scope'])
    cannot_waive = {'CONFIG', 'DATA_FORMAT', 'REQ_DUPLICATE', 'REQ_FORMAT', 'MISSING_REQUIREMENTS', 'RUN_STALE', 'RUN_MISSING', 'RUN_FAILED'}
    remaining = []
    for e in report['errors']:
        key = f"{e['code']}:{e['where']}"
        if e['code'] not in cannot_waive and key in usable:
            report['waived'].append(e)
        else:
            remaining.append(e)
    report['errors'] = remaining


def evaluate(stage, run_path=None):
    report = issues()
    config = load('assurance/config.json')
    modules = validate_config(report, config)
    run = None
    if run_path:
        p = safe_path(run_path)
        if not p or not p.is_file():
            add(report, 'RUN_MISSING', 'verification', 'Run JSON not found or outside project')
        else:
            try:
                run = json.loads(p.read_text(encoding='utf-8'))
            except json.JSONDecodeError:
                add(report, 'RUN_MISSING', 'verification', 'Invalid verification run JSON')
    check_metadata(report, config, modules, stage, run)
    validate_run(report, run, config, modules, stage)
    apply_waivers(report)
    if stage == 'release':
        if git('rev-parse', 'HEAD') == 'unknown':
            add(report, 'BUILD_PROVENANCE', 'git', 'Critical release must have a Git commit')
    report['status'] = 'READY' if not report['errors'] else 'BLOCKED'
    report['stage'] = stage
    report['project'] = config.get('project')
    report['modules'] = [{k: m.get(k) for k in ('id', 'level')} for m in modules]
    return report


def run_checks():
    config = load('assurance/config.json')
    commands = config.get('checks', {})
    stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
    base = ROOT / 'artifacts/assurance-runs' / stamp
    n = 1
    while base.exists():
        base = ROOT / 'artifacts/assurance-runs' / f'{stamp}-{n}'
        n += 1
    base.mkdir(parents=True)
    mods = [m for m in config.get('modules', []) if isinstance(m, dict) and m.get('level') in VALID_LEVELS]
    outputs = configured_artifacts(config)
    before = {}
    for rel in outputs:
        p = safe_path(rel)
        if p and p.is_file():
            before[rel] = {'mtime_ns': p.stat().st_mtime_ns, 'sha256': digest(p)}
    manifest = {'schema': 2, 'started_at': now(), 'git_commit': git('rev-parse', 'HEAD'),
                'config_sha256': digest(ASSURANCE / 'config.json'),
                'scope_sha256': scope_digest(mods), 'results': {}, 'artifacts': []}
    for step in STEPS:
        argv = commands.get(step, [])
        if not isinstance(argv, list) or not argv or not all(isinstance(x, str) and x for x in argv):
            manifest['results'][step] = {'status': 'NOT_CONFIGURED', 'argv': argv}
            continue
        try:
            proc = subprocess.run(argv, cwd=ROOT, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                  text=True, errors='replace', timeout=int(config.get('timeout_seconds', 1800)))
            output, status, exitcode = proc.stdout, 'PASS' if proc.returncode == 0 else 'FAIL', proc.returncode
        except (FileNotFoundError, subprocess.TimeoutExpired, PermissionError) as ex:
            output, status, exitcode = repr(ex), 'FAIL', -1
        log = base / f'{step}.log'
        log.write_text(output or '(no output)\n', encoding='utf-8')
        manifest['results'][step] = {'status': status, 'exit_code': exitcode,
                                     'argv': argv, 'log': log.relative_to(ROOT).as_posix(),
                                     'log_sha256': digest(log)}
        print(f'{step}: {status}', flush=True)
        if step == 'build' and status == 'PASS':
            for rel in outputs:
                p = safe_path(rel)
                if not p or not p.is_file():
                    entry = {'path': rel, 'status': 'MISSING'}
                else:
                    current = {'mtime_ns': p.stat().st_mtime_ns, 'sha256': digest(p)}
                    rebuilt = current != before.get(rel)
                    entry = {'path': rel, 'status': 'BUILT' if rebuilt else 'NOT_REFRESHED',
                             'sha256': current['sha256'], 'size_bytes': p.stat().st_size}
                manifest['artifacts'].append(entry)
                print(f"build_artifact {rel}: {entry['status']}", flush=True)
    manifest['finished_at'] = now()
    manifest['scope_sha256_after'] = scope_digest(mods)
    result = base / 'run.json'
    result.write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    print('RUN=' + result.relative_to(ROOT).as_posix())
    critical = [m for m in mods if level_number(m['level']) <= 2]
    required = {'build', 'format', 'unit'} if critical else set()
    if any(m['level'] == 'ID-AL1' for m in critical):
        required |= {'static', 'coverage'}
    if any(m.get('integration_required') for m in critical):
        required.add('integration')
    unverified = sorted(s for s in required if manifest['results'][s]['status'] != 'PASS')
    if unverified:
        print('REQUIRED_CHECKS_NOT_PASSING=' + ','.join(unverified))
    unbuilt = [a['path'] for a in manifest['artifacts'] if a['status'] != 'BUILT']
    changed = [a['path'] for a in manifest['artifacts'] if a['status'] == 'BUILT' and
               (not safe_path(a['path']).is_file() or digest(safe_path(a['path'])) != a['sha256'])]
    if unbuilt or changed:
        print('ARTIFACT_PROVENANCE_NOT_VERIFIED=' + ','.join(unbuilt + changed))
    scope_changed = manifest['scope_sha256_after'] != manifest['scope_sha256']
    if scope_changed:
        print('RUN_STALE=source/build/assurance inputs changed during verification')
    return 1 if (unverified or unbuilt or changed or scope_changed or
                 any(s['status'] == 'FAIL' for s in manifest['results'].values())) else 0


def render_rows(items, keys):
    if not items:
        return '_No entries recorded._\n'
    head = '| ' + ' | '.join(keys) + ' |\n| ' + ' | '.join('---' for _ in keys) + ' |\n'
    return head + ''.join('| ' + ' | '.join(str(i.get(k, '')).replace('|', '\\|').replace('\n', ' ') for k in keys) + ' |\n' for i in items)


def make_release(args):
    report = evaluate('release', args.run)
    artifact = Path(args.artifact).resolve()
    config = load('assurance/config.json')
    run = None
    if args.run:
        path = safe_path(args.run)
        if path and path.is_file():
            try:
                run = json.loads(path.read_text(encoding='utf-8'))
            except json.JSONDecodeError:
                pass
    verify_release_artifact(report, artifact, run, config)
    report['status'] = 'READY' if not report['errors'] else 'BLOCKED'
    stamp = datetime.now(timezone.utc).strftime('%Y-%m-%d')
    safe_project = re.sub(r'[^a-zA-Z0-9_-]+', '-', config.get('project', 'unknown'))
    safe_version = re.sub(r'[^a-zA-Z0-9_.-]+', '-', args.version)
    release_dir = ROOT / 'release' / f'{stamp}-{safe_project}-{safe_version}'
    if release_dir.exists():
        print('Release path exists; will not overwrite: ' + str(release_dir), file=sys.stderr)
        return 1
    release_dir.mkdir(parents=True)
    reqs = load('assurance/requirements.json')['requirements']
    traces = load('assurance/traceability.json')['traceability']
    artifact_hash = digest(artifact) if artifact.is_file() else 'NOT_AVAILABLE'
    build_info = '\n'.join([
        f"Project: {config.get('project')}", f'Version: {args.version}',
        f"Git commit: {git('rev-parse', 'HEAD')}", f'Build timestamp: {now()}',
        f"Build environment: {os.name} / {sys.platform}",
        f"Runtime version: {config.get('runtime_version', 'NOT_RECORDED')}",
        f"Dependency lock/hash: {config.get('dependency_lock_hash', 'NOT_RECORDED')}",
        f"Database migration version: {config.get('migration_version', 'NOT_APPLICABLE_OR_NOT_RECORDED')}",
        f"Configuration version: {config.get('configuration_version', 'NOT_RECORDED')}",
        f"Artifact SHA-256: {artifact_hash}",
        f"Release owner: {config.get('release_owner', 'NOT_RECORDED')}\n"
    ])
    (release_dir / 'build-info.txt').write_text(build_info, encoding='utf-8')
    (release_dir / 'artifact-sha256.txt').write_text(f'{artifact_hash}  {artifact.name}\n', encoding='utf-8')
    for name in ('release-notes.md', 'changed-requirements.md'):
        src = ROOT / 'docs/assurance/project' / name
        if src.is_file():
            shutil.copyfile(src, release_dir / name)
        else:
            (release_dir / name).write_text('Status: NOT PROVIDED\n', encoding='utf-8')
    (release_dir / 'traceability.md').write_text('# Traceability snapshot\n\n' + render_rows(traces, ['requirement', 'status', 'implementation', 'tests', 'evidence']), encoding='utf-8')
    (release_dir / 'test-summary.md').write_text('# Verification\n\n' + (json.dumps(run, indent=2) if run else 'NO RUN PROVIDED') + '\n', encoding='utf-8')
    project_docs = ROOT / 'docs/assurance/project'
    for target, source in [('security-review.md', 'security-review.md'),
                           ('migration-summary.md', 'migration-summary.md'),
                           ('rollback-plan.md', 'operational-recovery.md')]:
        src = project_docs / source
        if src.is_file():
            shutil.copyfile(src, release_dir / target)
        else:
            (release_dir / target).write_text(f'Status: NOT PROVIDED - {source}\n', encoding='utf-8')
    (release_dir / 'gate-report.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    manifest = {'status': report['status'], 'standard': 'ID-SAS-001 v0.1 Draft',
                'created_at': now(), 'artifact_original_path': str(artifact), 'artifact_sha256': artifact_hash,
                'build_commit': git('rev-parse', 'HEAD'),
                'verified_run': args.run, 'verified_run_sha256': digest(safe_path(args.run)) if safe_path(args.run) and safe_path(args.run).is_file() else None,
                'note': 'Human attestation and protected CI policy required; not certification'}
    (release_dir / 'manifest.json').write_text(json.dumps(manifest, indent=2) + '\n', encoding='utf-8')
    print('RELEASE=' + str(release_dir.relative_to(ROOT)))
    return emit(report)


def emit(report):
    for warning in report['warnings']:
        print(f"WARN {warning['code']} [{warning['where']}]: {warning['detail']}")
    for waived in report['waived']:
        print(f"WAIVED {waived['code']} [{waived['where']}]: {waived['detail']}")
    for error in report['errors']:
        print(f"ERROR {error['code']} [{error['where']}]: {error['detail']}")
    print(f"GATE={report['status']} STAGE={report.get('stage', '?')} ERRORS={len(report['errors'])} WAIVED={len(report['waived'])}")
    return 0 if report['status'] == 'READY' else 1


def main():
    ap = argparse.ArgumentParser(description='ID-SAS-001 assurance evidence harness')
    sub = ap.add_subparsers(dest='action', required=True)
    sub.add_parser('doctor', help='Show initial configuration errors')
    sub.add_parser('fingerprint', help='Hash reviewed source, test and assurance metadata scope')
    cp = sub.add_parser('check', help='Check metadata/evidence and return a CI-friendly exit code')
    cp.add_argument('--stage', choices=['dev', 'pr', 'release'], default='dev')
    cp.add_argument('--run', help='Project-relative path to assurance-runs/.../run.json')
    cp.add_argument('--json-output', help='Write machine-readable gate report within project')
    sub.add_parser('run', help='Execute configured quality commands and record their outputs')
    rp = sub.add_parser('release', help='Build a release evidence directory (does not deploy)')
    rp.add_argument('--artifact', required=True)
    rp.add_argument('--version', required=True)
    rp.add_argument('--run', required=True)
    args = ap.parse_args()
    try:
        if args.action == 'fingerprint':
            cfg = load('assurance/config.json')
            mods = [m for m in cfg.get('modules', []) if isinstance(m, dict) and m.get('level') in VALID_LEVELS]
            print('REVIEWED_SCOPE_SHA256=' + scope_digest(mods))
            return 0
        if args.action == 'run':
            return run_checks()
        if args.action == 'release':
            return make_release(args)
        report = evaluate('dev' if args.action == 'doctor' else args.stage,
                          getattr(args, 'run', None))
        if getattr(args, 'json_output', None):
            p = safe_path(args.json_output)
            if not p:
                raise ValueError('json-output must stay within project')
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
        return emit(report)
    except (ValueError, OSError, KeyError, TypeError) as exc:
        print(f'ERROR HARNESS: {exc}', file=sys.stderr)
        return 2


if __name__ == '__main__':
    sys.exit(main())
