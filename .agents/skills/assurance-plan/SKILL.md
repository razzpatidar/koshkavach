---
name: assurance-plan
description: Classify a change, identify ID-SAS-001 requirements, derived requirements, risks, tests and rollback before coding.
---

# assurance-plan

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`.

1. Read canonical standard and scoped module code; determine authoritative state and impacted modules.
2. Assign risk level to each changed component with rationale; never infer low level from a frontend entry point alone.
3. Identify actual existing `REQ-*` IDs; propose new requirement IDs and shall-language without pretending to have owner approval.
4. Perform failure/threat analysis: duplicate/replayed input, stale cache, concurrency, identity, overflow, corruption, migrations and outages.
5. Propose implementation and test trace matrix plus build commands. For ID-AL1/2 prepare `docs/assurance/templates/CHANGE-REQUEST.md`.
6. Stop if requested behavior is insufficiently specified for a safe irreversible decision; otherwise use conservative, reversible implementation.
Activate specialist skills from `docs/assurance/SKILL-CATALOG.md` for impacted trust boundaries, concurrency, database changes and operational recovery; record applicability.

Output: affected modules and levels, requirement plan, threats, code plan, tests, rollback, unresolved assumptions.
