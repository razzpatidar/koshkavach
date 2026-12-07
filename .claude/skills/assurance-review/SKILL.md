---
name: assurance-review
description: Risk-based security, correctness and traceability review of changes, with findings by severity.
---

# assurance-review

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`.

1. Compare diff and current requirements; assign scope and ID-AL impact.
2. Look for authorization bypass, non-atomic mutation, duplicate effects, cache authority, replay/stale update, error-suppression, logging leaks, data migration hazards, integer UB/overflow, thread/region access and rollback gaps.
3. Inspect negative tests and recorded logs; do not use a model self-assessment as a human approval.
4. Run `python3 tools/assurance.py check --stage dev` (or PR gate with recorded run), record output exactly.
5. Produce concrete findings: severity, `path:line`, requirement ID, exploit/failure condition and suggested change. Distinguish hard defects from unverified risks.
Use manual reviewer checklist `docs/assurance/templates/REVIEW-CHECKLIST.md`.

Call specialized procedures relevant to the change (especially test-quality, evidence-integrity, concurrency, threats and database-integrity for ID-AL1/2) and record which were evaluated.
