---
name: assurance-database-integrity
description: Assess persistence correctness, schema evolution and data recovery. Trigger for migrations, schema changes, multi-repository workflows, inventory, finance, permissions, SQLCipher or data exports.
---

# assurance-database-integrity

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Identify authoritative tables/files, constraints, retention requirements, isolation level, transaction boundaries and data ownership.
2. Review uniqueness and FK constraints, safe defaults, optimistic/pessimistic locking, idempotency keys, write skew, deadlock retries, and multi-database/event consistency. Avoid assuming `@Transactional` covers external services.
3. Inspect migrations for forward compatibility, concurrent instances, large-table lock behavior, backfills, nullability, irreversible loss and reapplication. Require a tested rollback or forward-recovery strategy (not an invented down-migration).
4. Test partial commit, duplicate commands, retry, corrupted/malformed input and interrupted migration using disposable database/test containers. For SQLCipher, check atomic writes and encrypted backup/restore behavior.
5. Capture before/after invariants, reconciliation queries, migration logs and data-repair procedures; update `docs/assurance/project/migration-summary.md` when appropriate.
6. Block critical release on unexplained state divergence, unverified irreversible migration, or possible partial financial mutation.
