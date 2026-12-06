# Insidious Development Assurance Workflow

Canonical policy: [ID-SAS-001 v0.1 Draft](ID-SAS-001.md). This framework implements a subset of mechanically checkable requirements and prompts humans for the rest. **The standard remains authoritative.** Internal assurance is not regulatory certification.

## Before implementation

1. Inspect project architecture, Git status, test/build tooling and `assurance/config.json`.
2. Assign **per-module** `ID-AL1`, `ID-AL2`, `ID-AL3`, `ID-AL4`. Choose the higher level when uncertain. A low-risk frontend does not downgrade an authoritative checkout service.
3. Define stable, testable `REQ-*`, `DERIVED-*`, `SEC-*`, `DATA-*`, and `OPS-*` identifiers in `assurance/requirements.json`. Give each requirement a human owner and one accountable module. Never invent acceptance criteria without labeling them as derived/assumptions.
4. Record trust boundaries, authoritative state, concurrency, idempotency, failure, backup/recovery, logging and audit requirements.
5. For critical work, write intended test scenarios before implementation. Avoid unnecessary rewrites and avoid speculative refactoring during incident fixes.

## During implementation

- Transport/controller/listener/UI remains thin; service/domain layer handles authoritative decisions.
- Make transaction and compensation boundaries explicit. For authorization, fail closed. Resist stale cache/Redis authorization and replay. Never rely on frontend state for price, roles, identity or stock.
- Use bounded concurrency, clear error propagation, retry controls, and audit logs without secrets.
- Apply the relevant Java, Kotlin, C/C++, Rust and Go profiles in `docs/assurance/languages/` and `assurance-language-review` for critical changes. For native code examine lifetimes, RAII/ownership, UB, integer overflow, threads, sanitizer output, cryptography and partial writes. For Kotlin, Rust and Go review cancellation, errors, concurrency and interop as applicable.
- For Java/Spring, check `@Transactional` at service boundaries, unique constraints for idempotency, server-side authorization, migrations and lock behavior.
- For Bukkit/Paper/Proxy, enforce main/region thread and async separation, replay-safe grants/rewards, trusted clocks and safe disconnect behavior.
- Write tests that mention their requirement ID. Cover duplicates, malformed input, outages, races, transitions, stale messages and boundary cases.
- Update `assurance/traceability.json`. Each critical requirement needs code paths, test files and an evidence path or `run:<step>` reference.

## Before merging (`pr` gate)

1. Human reviewer inspects functional changes and security/data/transaction impact; do not treat an agent's review as independent approval.
2. Configure command arrays in `assurance/config.json`; commands are subprocess argv, never shell strings. No command is guessed. `[]` means NOT CONFIGURED, not PASS. See `LANGUAGE-SETUP.md` for starter configs, multi-tool wrappers and branch coverage requirements.
3. Run `python3 tools/assurance.py run`; copy its final `RUN=...` path.
4. Run `python3 tools/assurance.py check --stage pr --run <RUN_PATH>`.
5. Resolve blockers. Check CI logs and assertions; test process exit 0 alone does not prove a meaningful test ran.
6. Keep a protected branch/required CI status and human review outside the mutable repository. Local/agent checks are advisory to external enforcement.

## Release (`release` gate)

1. Complete `docs/assurance/project/*` docs for each ID-AL1/2 module, including actual changed-requirements and release-notes content, replacing `Status: Draft` with `Status: Reviewed` only after actual review.
2. Get `python3 tools/assurance.py fingerprint` after final review and add its `reviewed_scope_sha256` to each human, dated, referenced attestation in `assurance/approvals.json` (code-review, release-approval; for ID-AL1 also security-review and coverage-review; transaction-review for mutating modules; for ID-AL2 security-review when data/auth is involved).
3. Record operational rollback, restore drill, migration/compatibility impact, artifact provenance, coverage interpretation and known issues.
4. Commit the source, test and documentation inputs before running verification. Run build and verification at the exact commit being released. Stale run/config data is rejected. If CI mutates the working tree, recommit and rerun.
5. Run `python3 tools/assurance.py release --artifact path/to/binary --version X --run <RUN_PATH>`. This **creates** a release bundle and returns nonzero when BLOCKED; it does not deploy.
6. Independently approve any exception; record `WAIVER-YYYY-NNNN`, risk, owner, expiry, follow-up and scoped gate code. A waiver is not an automated security bypass; essential configuration and passing build/run provenance cannot be waived here.
7. Retain generated release directory in your artifact store; do not publish or deploy until an authorized human confirms `READY` and validates evidence content.

## Incident / emergency path

- Contain incident first: protect data and customers, fail safely, preserve logs and snapshots.
- Log `PR-YYYY-NNNN` (see templates) and affected requirements.
- Emergency fixes may abbreviate checks only if operational impact warrants it. Follow with root-cause review, regression test, trace updates and release evidence; do not silently call a hotfix assured.

## Evidence caveats / added harness mechanics

- JSON metadata and file references are intentionally machine-readable **harness extensions** to the Markdown-based standard.
- The harness checks existence, linkage, recorded command outcomes, human attestation fields and artifact SHA-256. It cannot certify security, enforce semantic test quality, verify whether a reviewer is truly independent, prevent falsified local metadata, or prove correct coverage thresholds.
- `branch_coverage_min` is a project-defined goal; the command configured as `coverage` is responsible for enforcing it (e.g. JaCoCo). The standard **does not** impose one whole-repository threshold.
- `CHECKOUT` and `STORE_UI` example profiles are samples only and must not be used as evidence of an actual project.
- The source document names the levels **ID-AL1..ID-AL4**. This harness preserves those identifiers exactly.

## Specialist skills and release provenance (harness extension)

Use the risk-based selection matrix in `docs/assurance/SKILL-CATALOG.md`. Do not require all fourteen specialists on cosmetic changes, and do not pretend a prompt-only skill can enforce a CI gate.

For ID-AL1/2, configure `build_artifacts` in `assurance/config.json` with exact output paths. A fresh `assurance.py run` now records output SHA-256 immediately after the build command and verifies it remained unchanged during subsequent checks; `release --artifact` blocks a file that differs or was not recorded. A previous run manifest (schema 1) is invalid. A separate trusted CI environment and human reviewers remain required for release authorization.

`assurance.py check --stage release --run <RUN>` verifies pre-release evidence and approvals **but does not validate a release binary unless `assurance.py release --artifact ...` is executed**. The release bundler performs that final artifact binding and can produce a diagnostic BLOCKED directory.
