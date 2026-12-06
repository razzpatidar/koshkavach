---
name: assurance-fault-injection
description: Verify defined behavior under dependency failure without harming production. Trigger for ID-AL1/2 code with external dependencies, availability requirements, payment handling, distributed state or recovery paths.
---

# assurance-fault-injection

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Build a failure matrix from requirements and architecture: dependency unavailable, timeout, partial response, duplicate, stale/out-of-order event, disk full, corrupted file, crash, and restart.
2. For each failure, specify injection point, preconditions, expected invariant, observable outcome, cleanup and evidence required. Validate fail-closed behavior for auth/TPM and no duplicate financial/reward mutation.
3. Use fakes, controlled network proxies, fault-aware test containers or disposable nodes only. Obtain explicit approval before disruptive testing on shared environments.
4. Run each configured scenario and capture command, exit code, logs, state before/after, and recovery outcome. Avoid hidden retries that mask failures.
5. Add regression tests and link to `REQ-*`/`DERIVED-*` IDs. Optional CI hook: `checks.fault` command array; it is NOT CONFIGURED until assigned an actual test target.
6. Produce `docs/assurance/project/failure-matrix.md`; report scenarios not run and why. Block critical releases if a required invariant fails.
