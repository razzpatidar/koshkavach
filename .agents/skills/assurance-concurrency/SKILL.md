---
name: assurance-concurrency
description: Review correctness under interleavings, retries, races and distributed operations. Trigger for async tasks, Redis/event consumers, shared mutable state, grants, orders, rewards or transactional updates.
---

# assurance-concurrency

Follow `docs/assurance/ID-SAS-001.md`, `docs/assurance/WORKFLOW.md`, and `docs/assurance/PROFILES.md`. These procedures extend the standard but do not replace deterministic checks or human approval.

1. Identify state owners and invariants (e.g. reward delivered at most once, no privilege grant on cache loss, stock never drops below allowed bounds).
2. Build an interleaving table for at least two concurrent actors and for retries/replay/out-of-order events. Include time-of-check-to-time-of-use hazards.
3. Examine database isolation, unique constraints, compare-and-swap/version checks, lock granularity, fencing tokens, optimistic locking, message acknowledgments and idempotency keys. A JVM lock does not coordinate multiple nodes.
4. Verify bounded queues, backpressure, cancellation, lock ordering, deadlock avoidance and side-effect ordering. Avoid blocking Bukkit/Paper main threads and unsafe async Bukkit operations; use appropriate Folia region/entity schedulers.
5. Create repeatable concurrency tests with barriers/fakes or isolated integration tests. Cover disconnect, stale update, server restart, and duplicate event delivery.
6. Map tests to requirement IDs and document which races are eliminated versus mitigated. An unverified 'exactly once' claim is a release blocker in critical paths.
