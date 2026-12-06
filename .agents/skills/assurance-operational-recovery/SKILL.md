---
name: assurance-operational-recovery
description: Verify that a deployed system can be rolled back or restored without corrupting state. Trigger for ID-AL1/2 releases, migrations, changes to backups, infra services or encrypted local tools.
---

# assurance-operational-recovery

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Inventory runtime dependencies, configs, credentials, storage, backup frequency, expected RPO/RTO and health checks. Define operator permissions.
2. Check deployment/rollback steps for compatibility with data schema and old/new processes; ensure a rollback cannot silently destroy newly written data.
3. Conduct restore drills against disposable environments with realistic encrypted/unencrypted backup inputs; compare checksums and business invariants after restore.
4. Test interrupted deployment, expired credentials, missing dependency, disk exhaustion, corrupted backup and partial migration recovery where applicable.
5. Produce runbook with trigger conditions, monitoring/alerts, exact commands, decision authority, validation and escalation steps. Never run destructive operations on production without explicit authorization.
6. Update `docs/assurance/project/operational-recovery.md` and release checklist; failed restoration of critical state blocks release.
