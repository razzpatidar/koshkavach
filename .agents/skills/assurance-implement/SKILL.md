---
name: assurance-implement
description: Implement requirements-based changes under ID-SAS-001 and keep traceability and regression tests current.
---

# assurance-implement

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`.

1. Before editing, read `assurance/config.json`, requirement and trace data, and project conventions. Preserve clean boundaries and unrelated code.
2. Write or update unique requirements and derived requirements; use `shall` criteria.
3. Implement in service/domain code, not unsafe runtime glue; preserve backward compatibility and account for failures and concurrency.
4. Add tests referencing requirement IDs (`// traces: REQ-...`) including negative/boundary/retry cases.
5. Update structured trace entries; verify every code path and test file exists.
6. Run configured verification via `python3 tools/assurance.py run` and relevant direct tests.
7. Do not invent verified evidence or human attestations. Report blockers and fixes.
Use applicable specialized skills from `docs/assurance/SKILL-CATALOG.md` to derive regression tests and inspect fault, race and contract behavior; do not invent evidence.

Output: files changed, trace IDs, results, remaining risks.
