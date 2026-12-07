---
name: assurance-incident
description: Handle a critical production defect with containment, problem report, evidence and regression discipline.
---

# assurance-incident

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`.

1. Protect production state and audit trail before attempting a fix; do not execute deployment/destruction without authorized approval.
2. Classify affected module ID-AL, capture timeline, inputs, observable failure and affected requirements.
3. Create `PR-YYYY-NNNN` from `docs/assurance/templates/PROBLEM-REPORT.md`, then identify reproducible root cause.
4. Add regression/robustness tests and update derived requirements and traceability.
5. Apply narrow fix with explicit rollback and validate with the normal assurance pipeline.
6. Schedule/post a human retrospective and keep emergency bypasses visible until evidence is completed.

Use fault-injection, concurrency, database-integrity or operational-recovery skill as applicable to reproduce the root failure safely; preserve evidence and human ownership.
