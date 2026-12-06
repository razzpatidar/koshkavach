---
name: assurance-release
description: Assemble auditable release evidence and determine readiness without deploying.
---

# assurance-release

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`.

1. Ensure owner has configured requirements, checks, coverage threshold and real evidence.
2. Run `python3 tools/assurance.py run`; capture `RUN=` path.
3. Verify `check --stage release --run <RUN>` and read actual results, not only exit status.
4. Require real human review attestation and approved recovery plan; AI cannot sign.
5. Generate `python3 tools/assurance.py release --artifact <existing path> --version <version> --run <RUN>` only after a real build.
6. Inspect generated `gate-report.json`, SHA256 and missing docs; if BLOCKED, clearly mark it blocked and do NOT deploy.
Read `docs/assurance/SKILL-CATALOG.md`; require declared `build_artifacts` and verify that the release file matches the output hashed by the actual build step of the supplied run. Any mismatch blocks release.

Output: exact provenance, evidence location, pass/fail, human actions outstanding.
