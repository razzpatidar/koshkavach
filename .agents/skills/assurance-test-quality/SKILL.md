---
name: assurance-test-quality
description: Challenge whether tests substantively prove requirements instead of merely executing successfully. Trigger for ID-AL1/2 changes, tests-only changes, coverage regressions, or requirement verification.
---

# assurance-test-quality

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Map each changed `REQ-*`/`SEC-*`/`DATA-*`/`OPS-*` to assertions and error/edge cases. Read test source, mocks, fixtures, and run output, not only trace IDs or pass counts.
2. Identify no-assertion tests, unconditional success, weak mocks, self-fulfilling fixtures, ignored failures, disabled/skipped tests, false positives, or tests that only repeat implementation logic.
3. Inspect coverage for critical branches and meaningful outcomes. A percentage or requirement-ID comment is not semantic verification.
4. Where a safe, configured mutation tool exists, run targeted mutation testing (e.g. PIT/Gradle for Java, cargo-mutants for Rust, mutmut for Python); examine survivors and equivalent mutations. Never promise a universal minimum score absent project criteria.
5. Add property/negative/duplicate/retry/interruption tests where meaningful. Distinguish automatically verifiable behavior from manual review and record why unautomated checks remain.
6. Configure optional `checks.test_quality` and/or `checks.mutation` command arrays if appropriate; do not add pretend PASS commands. Produce a concise test-quality report with survivors, gaps, changed tests and remaining risks.

Block release when a critical shall statement has no credible test or documented, approved exception; report unverified assertions rather than marking `verified` based on file existence.
