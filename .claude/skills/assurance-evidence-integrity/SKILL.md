---
name: assurance-evidence-integrity
description: Verify that a recorded assurance run and release artifact correspond to the reviewed implementation, dependency inputs and release candidate. Trigger for any ID-AL1/2 PR, release, build-configuration change or suspicious evidence.
---

# assurance-evidence-integrity

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Read `assurance/config.json`, `run.json`, the release candidate path, `docs/assurance/SCHEMA.md`, and the commit/diff. Identify trust boundaries: agent workspace is not a trusted evidence store.
2. Ensure source, mapped tests, requirement/traceability files, build descriptors, dependency locks, CI workflows and assurance gate scripts are included in the reviewed fingerprint. Compare the run's pre/post scope SHA and current fingerprint.
3. Check each configured command's recorded exit status and log SHA-256; verify the command actually executes the intended tool. Do not equate a placeholder process returning zero with actual test execution.
4. For releases, require an exact `build_artifacts` path. Confirm the build output was refreshed and hashed during `assurance.py run`, remains byte-identical, and is the artifact supplied to `assurance.py release`.
5. Check Git commit identity, dirty/untracked inputs, build runtime, dependency lock, config/migration version, and approval fingerprint. Keep local metadata distinct from protected CI attestation; no locally editable JSON can prove independent authorization.
6. Produce an evidence-integrity review with expected/actual hashes and gaps. Any mismatch or missing provenance is BLOCKED for release; never amend run metadata to force PASS.

Commands: `python3 tools/assurance.py fingerprint`; `python3 tools/assurance.py check --stage pr --run <RUN>`; `python3 tools/assurance.py release --artifact <BUILD_OUTPUT> --version <VER> --run <RUN>`. These are gate inputs, not authorization to deploy.
